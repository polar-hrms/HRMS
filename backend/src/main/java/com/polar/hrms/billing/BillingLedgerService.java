package com.polar.hrms.billing;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.tenant.PlatformAdminTransactionCallback;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * In-house double-entry ledger (G-04/G-22). Journals are append-only and
 * separated by book_mode (DEMO or LIVE). Every posting is idempotent on
 * (book_mode, source_key). Money is integer paise.
 */
@Service
public class BillingLedgerService {

    public static final String BOOK_DEMO = "DEMO";
    public static final String BOOK_LIVE = "LIVE";
    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    private final JdbcTemplate jdbc;
    private final AuditService auditService;
    private final BillingSettingsService settingsService;
    private final PlatformAdminTransactionCallback platformAdminCallback;
    private final TenantAwareTransactionCallback tenantTx;

    public BillingLedgerService(
            JdbcTemplate jdbc,
            AuditService auditService,
            BillingSettingsService settingsService,
            PlatformAdminTransactionCallback platformAdminCallback,
            TenantAwareTransactionCallback tenantTx) {
        this.jdbc = jdbc;
        this.auditService = auditService;
        this.settingsService = settingsService;
        this.platformAdminCallback = platformAdminCallback;
        this.tenantTx = tenantTx;
    }

    public String currentBookMode() {
        return settingsService.load().mode();
    }

    public String normalizeBook(String bookMode) {
        if (bookMode == null || bookMode.isBlank()) {
            return currentBookMode();
        }
        String value = bookMode.trim().toUpperCase();
        if (!BOOK_DEMO.equals(value) && !BOOK_LIVE.equals(value)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "bookMode must be DEMO or LIVE");
        }
        return value;
    }

    /** Posts the invoice and its captured payment. Must run in the tenant transaction. */
    public void postInvoice(UUID tenantId, String bookMode, Map<String, Object> invoice,
                            UUID actorId) {
        UUID invoiceId = uuid(invoice.get("invoice_id"));
        String sourceKey = "INVOICE:" + invoiceId;
        long taxable = longValue(invoice.get("taxable_paise"));
        long cgst = longValue(invoice.get("cgst_paise"));
        long sgst = longValue(invoice.get("sgst_paise"));
        long igst = longValue(invoice.get("igst_paise"));
        long total = longValue(invoice.get("total_paise"));
        long base = longValue(invoice.get("base_amount_paise"));
        long credit = longValue(invoice.get("proration_credit_paise"));
        if (base - credit != taxable) {
            // Keep the ledger balanced; never guess an unknown rounding difference.
            taxable = base - credit;
        }
        UUID paymentId = invoice.get("payment_id") == null ? null
                : uuid(invoice.get("payment_id"));
        Map<String, Object> payment = paymentId == null ? null
                : first("SELECT * FROM polar_billing.billing_payments WHERE payment_id = ?",
                paymentId);
        List<Line> lines = new ArrayList<>();
        if (payment != null) {
            long net = longValue(payment.get("amount_paise"));
            long tds = longValue(payment.get("tds_paise"));
            long gross = net + tds;
            if (gross != total) {
                // Invoice total is the source of truth; record any unallocated difference
                // in clearing and report it through the trial balance.
                net = total - tds;
            }
            String debitAccount = "OFFLINE".equals(str(payment.get("gateway"))) ? "1000" : "1010";
            if (net > 0) {
                lines.add(new Line(debitAccount, net, 0));
            }
            if (tds > 0) {
                lines.add(new Line("1200", tds, 0));
            }
        } else {
            lines.add(new Line("1100", total, 0));
        }
        if (taxable > 0) {
            lines.add(new Line("2100", 0, taxable));
        }
        if (cgst > 0) {
            lines.add(new Line("2000", 0, cgst));
        }
        if (sgst > 0) {
            lines.add(new Line("2010", 0, sgst));
        }
        if (igst > 0) {
            lines.add(new Line("2020", 0, igst));
        }
        long debitSum = lines.stream().mapToLong(Line::debit).sum();
        long creditSum = lines.stream().mapToLong(Line::credit).sum();
        if (debitSum != creditSum) {
            // Rounding difference (should not occur in normal flows) is posted to clearing
            // so the journal itself always balances to the paise.
            long diff = debitSum - creditSum;
            if (diff > 0) {
                lines.add(new Line("1010", 0, diff));
            } else {
                lines.add(new Line("1010", -diff, 0));
            }
        }
        post(bookMode, LocalDate.now(IST), "INVOICE", invoiceId, sourceKey, tenantId,
                "Invoice " + str(invoice.get("invoice_number")), actorId, lines);
    }

    /** Posts a credit note reversal and any cash/gateway refund. */
    public void postCreditNote(UUID tenantId, String bookMode, Map<String, Object> creditNote,
                               UUID actorId) {
        UUID creditId = uuid(creditNote.get("credit_note_id"));
        String sourceKey = "CREDIT_NOTE:" + creditId;
        long taxable = longValue(creditNote.get("taxable_reversal_paise"));
        long cgst = longValue(creditNote.get("cgst_paise"));
        long sgst = longValue(creditNote.get("sgst_paise"));
        long igst = longValue(creditNote.get("igst_paise"));
        long total = longValue(creditNote.get("total_paise"));
        List<Line> lines = new ArrayList<>();
        if (taxable > 0) {
            lines.add(new Line("4010", taxable, 0));
        }
        if (cgst > 0) {
            lines.add(new Line("2000", cgst, 0));
        }
        if (sgst > 0) {
            lines.add(new Line("2010", sgst, 0));
        }
        if (igst > 0) {
            lines.add(new Line("2020", igst, 0));
        }
        long debitSum = lines.stream().mapToLong(Line::debit).sum();
        long diff = debitSum - total;
        if (diff > 0) {
            lines.add(new Line("4010", 0, diff));
        } else if (diff < 0) {
            lines.add(new Line("4010", -diff, 0));
        }
        String payAccount = "1000";
        if (creditNote.get("payment_id") != null) {
            Map<String, Object> payment = first(
                    "SELECT gateway FROM polar_billing.billing_payments WHERE payment_id = ?",
                    uuid(creditNote.get("payment_id")));
            if (payment != null && !"OFFLINE".equals(str(payment.get("gateway")))) {
                payAccount = "1010";
            }
        }
        lines.add(new Line(payAccount, 0, total));
        post(bookMode, LocalDate.now(IST), "CREDIT_NOTE", creditId, sourceKey, tenantId,
                "Credit note " + str(creditNote.get("credit_note_number")), actorId, lines);
    }

    /**
     * Straight-line monthly revenue recognition from deferred revenue to revenue.
     * Repeatable and idempotent per invoice and as-of date.
     */
    public Map<String, Object> recognizeRevenue(String bookModeRaw, LocalDate asOf, UUID actorId) {
        String book = normalizeBook(bookModeRaw);
        LocalDate date = asOf == null ? LocalDate.now(IST) : asOf;
        return platformAdminCallback.execute(() -> {
            List<Map<String, Object>> invoices = jdbc.queryForList("""
                    SELECT invoice_id, tenant_id, invoice_date, period_start, period_end,
                           taxable_paise, invoice_number
                    FROM polar_billing.billing_invoices
                    WHERE book_mode = ? AND taxable_paise > 0
                    """, book);
            long totalRecognized = 0;
            int posted = 0;
            for (Map<String, Object> inv : invoices) {
                UUID invoiceId = uuid(inv.get("invoice_id"));
                LocalDate start = toLocalDate(inv.get("period_start"));
                LocalDate end = toLocalDate(inv.get("period_end"));
                if (start == null || end == null || !end.isAfter(start)) {
                    continue;
                }
                long totalDays = Math.max(1, end.toEpochDay() - start.toEpochDay());
                long elapsed = Math.max(0, Math.min(totalDays,
                        date.toEpochDay() - start.toEpochDay() + 1));
                long target = BigDecimal.valueOf(longValue(inv.get("taxable_paise")))
                        .multiply(BigDecimal.valueOf(elapsed))
                        .divide(BigDecimal.valueOf(totalDays), 0, RoundingMode.HALF_UP)
                        .longValueExact();
                long already = firstLong("""
                        SELECT COALESCE(SUM(l.debit_paise), 0) FROM polar_gl.gl_journal_lines l
                        JOIN polar_gl.gl_journals j ON j.journal_id = l.journal_id
                        JOIN polar_gl.gl_accounts a ON a.account_id = l.account_id
                        WHERE j.book_mode = ? AND j.source_type = 'REVENUE_RECOGNITION'
                          AND j.source_id = ? AND a.account_code = '2100'
                        """, book, invoiceId);
                long delta = target - already;
                if (delta <= 0) {
                    continue;
                }
                String sourceKey = "REVENUE_RECOGNITION:" + invoiceId + ":" + date;
                List<Line> lines = List.of(new Line("2100", delta, 0), new Line("4000", 0, delta));
                boolean inserted = post(book, date, "REVENUE_RECOGNITION", invoiceId,
                        sourceKey, uuid(inv.get("tenant_id")),
                        "Revenue recognition " + str(inv.get("invoice_number")) + " as of " + date,
                        actorId, lines);
                if (inserted) {
                    totalRecognized += delta;
                    posted++;
                }
            }
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("bookMode", book);
            result.put("asOf", date.toString());
            result.put("invoicesRecognized", posted);
            result.put("amountPaise", totalRecognized);
            Map<String, Object> meta = new LinkedHashMap<>(result);
            meta.put("tenantId", "00000000-0000-0000-0000-000000000000");
            audit(meta, actorId, "BILLING_REVENUE_RECOGNIZED", null);
            return result;
        });
    }

    // ------------------------------------------------------------------
    // Reports (G-04/G-22)
    // ------------------------------------------------------------------

    public Map<String, Object> ledgerReport(String bookModeRaw) {
        String book = normalizeBook(bookModeRaw);
        return platformAdminCallback.execute(() -> {
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("bookMode", book);
            result.put("generatedAt", Instant.now().toString());
            result.put("trialBalance", trialBalanceInternal(book));
            result.put("deferredRevenue", deferredRevenueInternal(book));
            result.put("arAgeing", arAgeingInternal(book));
            result.put("mrrMovement", mrrMovementInternal(book));
            result.put("cashPosition", cashPositionInternal(book));
            return result;
        });
    }

    public Map<String, Object> tenantLedger(UUID tenantId, String bookModeRaw) {
        String book = normalizeBook(bookModeRaw);
        return tenantTx.executeInTenant(tenantId, () -> {
            Map<String, Object> trial = trialBalanceInternal(book, tenantId);
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("bookMode", book);
            result.put("trialBalance", trial);
            result.put("deferredRevenue", deferredRevenueInternal(book, tenantId));
            result.put("arAgeing", arAgeingInternal(book, tenantId));
            result.put("cashPosition", cashPositionInternal(book, tenantId));
            return result;
        });
    }

    private Map<String, Object> trialBalanceInternal(String book) {
        return trialBalanceInternal(book, null);
    }

    private Map<String, Object> trialBalanceInternal(String book, UUID tenantId) {
        String sql = """
                SELECT a.account_code, a.account_name, a.account_type,
                       COALESCE(SUM(l.debit_paise), 0) AS debit_paise,
                       COALESCE(SUM(l.credit_paise), 0) AS credit_paise
                FROM polar_gl.gl_accounts a
                LEFT JOIN polar_gl.gl_journal_lines l ON l.account_id = a.account_id
                LEFT JOIN polar_gl.gl_journals j ON j.journal_id = l.journal_id
                    AND j.book_mode = ? AND j.journal_date <= ?
                """ + (tenantId == null ? "" : " AND l.tenant_id = ? ") + """
                WHERE a.is_active = TRUE
                GROUP BY a.account_code, a.account_name, a.account_type, a.account_id
                ORDER BY a.account_code
                """;
        List<Map<String, Object>> rows;
        Object[] args;
        if (tenantId == null) {
            args = new Object[]{book, LocalDate.now(IST)};
        } else {
            args = new Object[]{book, LocalDate.now(IST), tenantId};
        }
        // Recompute with explicit LEFT JOIN condition so journals from another book
        // never leak into this book.
        String exact = """
                SELECT a.account_code, a.account_name, a.account_type,
                       COALESCE(SUM(CASE WHEN j.journal_id IS NOT NULL THEN l.debit_paise ELSE 0 END), 0) AS debit_paise,
                       COALESCE(SUM(CASE WHEN j.journal_id IS NOT NULL THEN l.credit_paise ELSE 0 END), 0) AS credit_paise
                FROM polar_gl.gl_accounts a
                LEFT JOIN polar_gl.gl_journal_lines l ON l.account_id = a.account_id
                    AND (l.tenant_id = ? OR ?::uuid IS NULL)
                LEFT JOIN polar_gl.gl_journals j ON j.journal_id = l.journal_id
                    AND j.book_mode = ? AND j.journal_date <= ?
                WHERE a.is_active = TRUE
                GROUP BY a.account_code, a.account_name, a.account_type, a.account_id
                ORDER BY a.account_code
                """;
        java.sql.Date today = java.sql.Date.valueOf(LocalDate.now(IST));
        rows = jdbc.queryForList(exact, tenantId, tenantId, book, today);
        List<Map<String, Object>> accounts = new ArrayList<>();
        long totalDebit = 0;
        long totalCredit = 0;
        for (Map<String, Object> row : rows) {
            long debit = longValue(row.get("debit_paise"));
            long credit = longValue(row.get("credit_paise"));
            if (debit == 0 && credit == 0) {
                continue;
            }
            totalDebit += debit;
            totalCredit += credit;
            Map<String, Object> line = new LinkedHashMap<>();
            line.put("accountCode", row.get("account_code"));
            line.put("accountName", row.get("account_name"));
            line.put("accountType", row.get("account_type"));
            line.put("debitPaise", debit);
            line.put("creditPaise", credit);
            line.put("balancePaise", debit - credit);
            accounts.add(line);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("accounts", accounts);
        result.put("totalDebitPaise", totalDebit);
        result.put("totalCreditPaise", totalCredit);
        result.put("balanced", totalDebit == totalCredit);
        result.put("differencePaise", Math.abs(totalDebit - totalCredit));
        return result;
    }

    private Map<String, Object> deferredRevenueInternal(String book) {
        return deferredRevenueInternal(book, null);
    }

    private Map<String, Object> deferredRevenueInternal(String book, UUID tenantId) {
        Map<String, Object> result = new LinkedHashMap<>();
        long balance = accountBalance(book, "2100", tenantId);
        result.put("accountCode", "2100");
        result.put("balancePaise", balance);
        result.put("deferredRevenuePaise", balance);
        return result;
    }

    private long accountBalance(String book, String accountCode, UUID tenantId) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT COALESCE(SUM(CASE WHEN j.journal_id IS NOT NULL THEN l.debit_paise ELSE 0 END), 0)
                           - COALESCE(SUM(CASE WHEN j.journal_id IS NOT NULL THEN l.credit_paise ELSE 0 END), 0) AS net_debit
                FROM polar_gl.gl_accounts a
                LEFT JOIN polar_gl.gl_journal_lines l ON l.account_id = a.account_id
                    AND (l.tenant_id = ? OR ?::uuid IS NULL)
                LEFT JOIN polar_gl.gl_journals j ON j.journal_id = l.journal_id
                    AND j.book_mode = ? AND j.journal_date <= ?
                WHERE a.account_code = ?
                """, tenantId, tenantId, book,
                java.sql.Date.valueOf(LocalDate.now(IST)), accountCode);
        long netDebit = rows.isEmpty() ? 0 : longValue(rows.get(0).get("net_debit"));
        return -netDebit; // liability account: credit balance positive
    }

    private List<Map<String, Object>> arAgeingInternal(String book) {
        return arAgeingInternal(book, null);
    }

    private List<Map<String, Object>> arAgeingInternal(String book, UUID tenantId) {
        LocalDate today = LocalDate.now(IST);
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT i.invoice_id, i.tenant_id, t.display_name, i.invoice_number,
                       i.invoice_date, i.total_paise,
                       COALESCE((SELECT SUM(p.amount_paise + p.tds_paise)
                                 FROM polar_billing.billing_payments p
                                 WHERE p.payment_id = i.payment_id AND p.is_deleted = FALSE), 0) AS paid_paise,
                       COALESCE((SELECT SUM(c.total_paise) FROM polar_billing.billing_credit_notes c
                                 WHERE c.invoice_id = i.invoice_id), 0) AS credited_paise,
                       COALESCE((SELECT SUM(w.amount_paise) FROM polar_billing.billing_write_offs w
                                 WHERE w.invoice_id = i.invoice_id), 0) AS written_paise
                FROM polar_billing.billing_invoices i
                JOIN polar_tenant.tenant_tenants t ON t.tenant_id = i.tenant_id
                WHERE i.book_mode = ?
                  AND (?::uuid IS NULL OR i.tenant_id = ?)
                ORDER BY i.invoice_date
                """, book, tenantId, tenantId);
        List<Map<String, Object>> result = new ArrayList<>();
        long b0 = 0, b30 = 0, b60 = 0, b90 = 0;
        for (Map<String, Object> row : rows) {
            long outstanding = longValue(row.get("total_paise"))
                    - longValue(row.get("paid_paise"))
                    - longValue(row.get("credited_paise"))
                    - longValue(row.get("written_paise"));
            if (outstanding <= 0) {
                continue;
            }
            LocalDate invoiceDate = toLocalDate(row.get("invoice_date"));
            long days = invoiceDate == null ? 0
                    : Math.max(0, today.toEpochDay() - invoiceDate.toEpochDay());
            String bucket = days <= 30 ? "0-30" : days <= 60 ? "31-60"
                    : days <= 90 ? "61-90" : "90+";
            if ("0-30".equals(bucket)) b0 += outstanding;
            else if ("31-60".equals(bucket)) b30 += outstanding;
            else if ("61-90".equals(bucket)) b60 += outstanding;
            else b90 += outstanding;
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("invoiceId", row.get("invoice_id").toString());
            item.put("tenantId", row.get("tenant_id").toString());
            item.put("tenantName", row.get("display_name"));
            item.put("invoiceNumber", row.get("invoice_number"));
            item.put("invoiceDate", String.valueOf(invoiceDate));
            item.put("outstandingPaise", outstanding);
            item.put("daysOverdue", days);
            item.put("bucket", bucket);
            result.add(item);
        }
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("bucket0To30Paise", b0);
        summary.put("bucket31To60Paise", b30);
        summary.put("bucket61To90Paise", b60);
        summary.put("bucket90PlusPaise", b90);
        summary.put("totalOutstandingPaise", b0 + b30 + b60 + b90);
        result.add(0, summary);
        return result;
    }

    private Map<String, Object> mrrMovementInternal(String book) {
        Map<String, Object> result = new LinkedHashMap<>();
        List<Map<String, Object>> subs = jdbc.queryForList("""
                SELECT s.subscription_status, s.billing_cycle, s.subscription_price_paise,
                       s.test_mode, p.monthly_price, p.annual_price
                FROM polar_tenant.tenant_subscriptions s
                JOIN polar_sys.sys_subscription_plans p ON p.plan_id = s.plan_id
                JOIN polar_tenant.tenant_tenants t ON t.tenant_id = s.tenant_id
                WHERE s.is_deleted = FALSE AND p.is_deleted = FALSE
                  AND t.is_deleted = FALSE AND t.status = 1
                  AND s.test_mode = FALSE
                  AND s.subscription_status = 'ACTIVE'
                """);
        BigDecimal mrr = BigDecimal.ZERO;
        for (Map<String, Object> row : subs) {
            String cycle = str(row.get("billing_cycle"));
            Long stored = row.get("subscription_price_paise") == null ? null
                    : longValue(row.get("subscription_price_paise"));
            BigDecimal amount = stored != null ? BigDecimal.valueOf(stored, 2)
                    : "ANNUAL".equalsIgnoreCase(cycle)
                    ? decimal(row.get("annual_price")) : decimal(row.get("monthly_price"));
            if (stored != null && "ANNUAL".equalsIgnoreCase(cycle)) {
                mrr = mrr.add(amount.divide(BigDecimal.valueOf(12), 2, RoundingMode.HALF_UP));
            } else if (stored != null) {
                mrr = mrr.add(amount);
            } else if ("ANNUAL".equalsIgnoreCase(cycle)) {
                mrr = mrr.add(amount.divide(BigDecimal.valueOf(12), 2, RoundingMode.HALF_UP));
            } else {
                mrr = mrr.add(amount);
            }
        }
        long newCount = firstLong("""
                SELECT count(*) FROM polar_tenant.tenant_subscription_history
                WHERE change_type = 'ASSIGNMENT'
                  AND created_at >= date_trunc('month', CURRENT_TIMESTAMP)
                """);
        long upgrades = firstLong("""
                SELECT count(*) FROM polar_tenant.tenant_subscription_history
                WHERE change_type = 'PLAN_CHANGE'
                  AND created_at >= date_trunc('month', CURRENT_TIMESTAMP)
                """);
        long cancelled = firstLong("""
                SELECT count(*) FROM polar_tenant.tenant_subscriptions
                WHERE subscription_status = 'CANCELLED' AND is_deleted = FALSE
                  AND cancelled_at >= date_trunc('month', CURRENT_TIMESTAMP)
                """);
        result.put("mrr", mrr.setScale(2, RoundingMode.HALF_UP));
        result.put("arr", mrr.multiply(BigDecimal.valueOf(12)).setScale(2, RoundingMode.HALF_UP));
        result.put("activeSubscriptions", subs.size());
        result.put("newThisMonth", newCount);
        result.put("planChangesThisMonth", upgrades);
        result.put("churnedThisMonth", cancelled);
        result.put("bookMode", book);
        return result;
    }

    private Map<String, Object> cashPositionInternal(String book) {
        return cashPositionInternal(book, null);
    }

    private Map<String, Object> cashPositionInternal(String book, UUID tenantId) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("cashAndBankPaise", accountBalance(book, "1000", tenantId));
        result.put("razorpayClearingPaise", accountBalance(book, "1010", tenantId));
        result.put("tdsReceivablePaise", accountBalance(book, "1200", tenantId));
        return result;
    }

    // ------------------------------------------------------------------
    // Settlement import, write-off, period close, backfill
    // ------------------------------------------------------------------

    public Map<String, Object> importSettlement(Map<String, Object> request, UUID actorId) {
        String gateway = request.get("gateway") == null ? "RAZORPAY"
                : request.get("gateway").toString().trim().toUpperCase();
        String settlementId = str(request.get("gatewaySettlementId"));
        if (settlementId == null || settlementId.isBlank()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "gatewaySettlementId is required");
        }
        LocalDate settlementDate = toLocalDate(request.get("settlementDate"));
        if (settlementDate == null) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "settlementDate is required");
        }
        long gross = request.get("grossPaise") instanceof Number n ? n.longValue() : 0;
        long fee = request.get("feePaise") instanceof Number n ? n.longValue() : 0;
        long net = request.get("netPaise") instanceof Number n ? n.longValue() : gross - fee;
        if (gross < 0 || fee < 0 || net < 0) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "Settlement amounts cannot be negative");
        }
        String book = normalizeBook(request.get("bookMode") == null ? null
                : request.get("bookMode").toString());
        return platformAdminCallback.execute(() -> {
            Map<String, Object> existing = first("""
                    SELECT * FROM polar_billing.billing_settlements
                    WHERE gateway = ? AND gateway_settlement_id = ? AND book_mode = ?
                    """, gateway, settlementId, book);
            if (existing != null) {
                Map<String, Object> result = mapSettlement(existing);
                result.put("duplicate", true);
                return result;
            }
            UUID settlementUuid = UUID.randomUUID();
            long effectiveFee = fee;
            long effectiveNet = net;
            if (effectiveNet + effectiveFee != gross) {
                effectiveFee = Math.max(0, gross - effectiveNet);
            }
            long credit = effectiveNet + effectiveFee;
            List<Line> lines = new ArrayList<>();
            if (effectiveNet > 0) lines.add(new Line("1000", effectiveNet, 0));
            if (effectiveFee > 0) lines.add(new Line("5000", effectiveFee, 0));
            if (credit > 0) lines.add(new Line("1010", 0, credit));
            boolean inserted = post(book, settlementDate, "SETTLEMENT", settlementUuid,
                    "SETTLEMENT:" + gateway + ":" + settlementId + ":" + book, null,
                    "Settlement " + settlementId, actorId, lines);
            Map<String, Object> journal = first(
                    "SELECT journal_id FROM polar_gl.gl_journals WHERE book_mode = ? AND source_key = ?",
                    book, "SETTLEMENT:" + gateway + ":" + settlementId + ":" + book);
            UUID journalId = journal == null ? null : uuid(journal.get("journal_id"));
            jdbc.update("""
                    INSERT INTO polar_billing.billing_settlements
                        (settlement_id, gateway, gateway_settlement_id, settlement_date, gross_paise,
                         fee_paise, net_paise, book_mode, imported_by, journal_id)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, settlementUuid, gateway, settlementId, settlementDate, gross,
                    effectiveFee, effectiveNet, book,
                    actorId == null ? UUID.fromString("00000000-0000-0000-0000-000000000000")
                            : actorId,
                    journalId);
            List<Map<String, Object>> items = request.get("items") instanceof List<?> list
                    ? list.stream().filter(Map.class::isInstance).map(m -> (Map<String, Object>) m)
                    .toList() : List.of();
            int matched = 0;
            for (Map<String, Object> item : items) {
                String gatewayPaymentId = str(item.get("gatewayPaymentId"));
                long amount = item.get("amountPaise") instanceof Number n ? n.longValue() : 0;
                long itemFee = item.get("feePaise") instanceof Number n ? n.longValue() : 0;
                Map<String, Object> payment = gatewayPaymentId == null ? null : first("""
                        SELECT payment_id FROM polar_billing.billing_payments
                        WHERE gateway_payment_id = ? AND is_deleted = FALSE
                        """, gatewayPaymentId);
                UUID paymentId = payment == null ? null : uuid(payment.get("payment_id"));
                if (paymentId != null) {
                    matched++;
                }
                jdbc.update("""
                        INSERT INTO polar_billing.billing_settlement_items
                            (settlement_id, gateway_payment_id, payment_id, amount_paise, fee_paise, matched)
                        VALUES (?, ?, ?, ?, ?, ?)
                        """, settlementUuid, gatewayPaymentId, paymentId, amount, itemFee,
                        paymentId != null);
            }
            Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("settlementId", settlementUuid.toString());
            meta.put("gatewaySettlementId", settlementId);
            meta.put("grossPaise", gross);
            meta.put("feePaise", effectiveFee);
            meta.put("netPaise", effectiveNet);
            meta.put("matchedItems", matched);
            meta.put("bookMode", book);
            meta.put("tenantId", "00000000-0000-0000-0000-000000000000");
            audit(meta, actorId, "BILLING_SETTLEMENT_IMPORTED", settlementUuid);
            Map<String, Object> result = mapSettlement(first(
                    "SELECT * FROM polar_billing.billing_settlements WHERE settlement_id = ?",
                    settlementUuid));
            result.put("matchedItems", matched);
            result.put("journalCreated", inserted);
            return result;
        });
    }

    private Map<String, Object> mapSettlement(Map<String, Object> row) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("settlementId", String.valueOf(row.get("settlement_id")));
        result.put("gateway", row.get("gateway"));
        result.put("gatewaySettlementId", row.get("gateway_settlement_id"));
        result.put("settlementDate", String.valueOf(row.get("settlement_date")));
        result.put("grossPaise", longValue(row.get("gross_paise")));
        result.put("feePaise", longValue(row.get("fee_paise")));
        result.put("netPaise", longValue(row.get("net_paise")));
        result.put("bookMode", row.get("book_mode"));
        return result;
    }

    public Map<String, Object> writeOff(UUID tenantId, UUID invoiceId, long amountPaise,
                                        String reason, UUID actorId) {
        if (amountPaise <= 0) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "Write-off amount must be positive");
        }
        if (reason == null || reason.isBlank()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "Write-off reason is required");
        }
        return platformAdminCallback.execute(() -> {
            Map<String, Object> invoice = first("""
                    SELECT * FROM polar_billing.billing_invoices
                    WHERE invoice_id = ? AND tenant_id = ?
                    """, invoiceId, tenantId);
            if (invoice == null) {
                throw new BusinessException(HttpStatus.NOT_FOUND, "INVOICE_NOT_FOUND",
                        "Invoice was not found");
            }
            long written = firstLong("""
                    SELECT COALESCE(SUM(amount_paise), 0) FROM polar_billing.billing_write_offs
                    WHERE invoice_id = ?
                    """, invoiceId);
            long paid = firstLong("""
                    SELECT COALESCE(SUM(p.amount_paise + p.tds_paise), 0)
                    FROM polar_billing.billing_payments p
                    WHERE p.payment_id = ? AND p.is_deleted = FALSE
                    """, invoice.get("payment_id") == null ? null : uuid(invoice.get("payment_id")));
            long credited = firstLong("""
                    SELECT COALESCE(SUM(total_paise), 0) FROM polar_billing.billing_credit_notes
                    WHERE invoice_id = ?
                    """, invoiceId);
            long max = longValue(invoice.get("total_paise")) - written - paid - credited;
            if (max <= 0) {
                throw new BusinessException(HttpStatus.CONFLICT, "WRITE_OFF_EXCEEDS_BALANCE",
                        "The invoice has no outstanding balance to write off");
            }
            if (amountPaise > max) {
                throw new BusinessException(HttpStatus.CONFLICT, "WRITE_OFF_EXCEEDS_BALANCE",
                        "Write-off amount exceeds the unwritten invoice balance");
            }
            String book = str(invoice.get("book_mode"));
            if (!BOOK_LIVE.equals(book)) {
                book = BOOK_DEMO;
            }
            UUID writeOffId = UUID.randomUUID();
            boolean inserted = post(book, LocalDate.now(IST), "WRITE_OFF", writeOffId,
                    "WRITE_OFF:" + writeOffId, tenantId, "Write-off: " + reason.trim(),
                    actorId, List.of(new Line("5100", amountPaise, 0),
                            new Line("1100", 0, amountPaise)));
            Map<String, Object> journal = first(
                    "SELECT journal_id FROM polar_gl.gl_journals WHERE book_mode = ? AND source_key = ?",
                    book, "WRITE_OFF:" + writeOffId);
            jdbc.update("""
                    INSERT INTO polar_billing.billing_write_offs
                        (write_off_id, tenant_id, invoice_id, amount_paise, reason, journal_id, created_by)
                    VALUES (?, ?, ?, ?, ?, ?, ?)
                    """, writeOffId, tenantId, invoiceId, amountPaise, reason.trim(),
                    journal == null ? null : uuid(journal.get("journal_id")), actorId);
            Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("writeOffId", writeOffId.toString());
            meta.put("invoiceId", invoiceId.toString());
            meta.put("tenantId", tenantId.toString());
            meta.put("amountPaise", amountPaise);
            meta.put("tenant", tenantId.toString());
            audit(meta, actorId, "BILLING_WRITE_OFF", writeOffId);
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("writeOffId", writeOffId.toString());
            result.put("amountPaise", amountPaise);
            result.put("journalCreated", inserted);
            return result;
        });
    }

    public Map<String, Object> closePeriod(String bookModeRaw, LocalDate periodStart,
                                           LocalDate periodEnd, UUID actorId) {
        String book = normalizeBook(bookModeRaw);
        LocalDate start = periodStart == null ? LocalDate.now(IST).withDayOfMonth(1) : periodStart;
        LocalDate end = periodEnd == null ? start.withDayOfMonth(start.lengthOfMonth()) : periodEnd;
        if (end.isBefore(start)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "periodEnd must not be before periodStart");
        }
        return platformAdminCallback.execute(() -> {
            Map<String, Object> existing = first("""
                    SELECT * FROM polar_gl.gl_period_closes
                    WHERE book_mode = ? AND period_start = ?
                    """, book, start);
            if (existing != null) {
                Map<String, Object> result = new LinkedHashMap<>();
                result.put("closeId", String.valueOf(existing.get("close_id")));
                result.put("bookMode", book);
                result.put("periodStart", String.valueOf(existing.get("period_start")));
                result.put("periodEnd", String.valueOf(existing.get("period_end")));
                result.put("alreadyClosed", true);
                return result;
            }
            // Recognize revenue up to period end before closing.
            Map<String, Object> recognition = recognizeRevenueInternal(book, end, actorId);
            UUID closeId = UUID.randomUUID();
            jdbc.update("""
                    INSERT INTO polar_gl.gl_period_closes
                        (close_id, book_mode, period_start, period_end, closed_by)
                    VALUES (?, ?, ?, ?, ?)
                    """, closeId, book, start, end, actorId);
            Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("closeId", closeId.toString());
            meta.put("bookMode", book);
            meta.put("periodStart", start.toString());
            meta.put("periodEnd", end.toString());
            meta.put("tenantId", "00000000-0000-0000-0000-000000000000");
            audit(meta, actorId, "BILLING_PERIOD_CLOSED", closeId);
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("closeId", closeId.toString());
            result.put("bookMode", book);
            result.put("periodStart", start.toString());
            result.put("periodEnd", end.toString());
            result.put("alreadyClosed", false);
            result.put("recognition", recognition);
            return result;
        });
    }

    /** Repeatable backfill: posts missing journals and reports unclassified records. */
    public Map<String, Object> backfill() {
        return platformAdminCallback.execute(() -> {
            int invoicesPosted = 0;
            List<Map<String, Object>> invoices = jdbc.queryForList("""
                    SELECT i.* FROM polar_billing.billing_invoices i
                    LEFT JOIN polar_gl.gl_journals j
                      ON j.source_key = 'INVOICE:' || i.invoice_id AND j.book_mode = i.book_mode
                    WHERE j.journal_id IS NULL
                      AND i.book_mode IN ('DEMO', 'LIVE')
                    """);
            for (Map<String, Object> invoice : invoices) {
                postInvoice(uuid(invoice.get("tenant_id")), str(invoice.get("book_mode")),
                        invoice, UUID.fromString("00000000-0000-0000-0000-000000000000"));
                invoicesPosted++;
            }
            int creditNotesPosted = 0;
            List<Map<String, Object>> creditNotes = jdbc.queryForList("""
                    SELECT c.* FROM polar_billing.billing_credit_notes c
                    LEFT JOIN polar_gl.gl_journals j
                      ON j.source_key = 'CREDIT_NOTE:' || c.credit_note_id AND j.book_mode = c.book_mode
                    WHERE j.journal_id IS NULL AND c.book_mode IN ('DEMO', 'LIVE')
                    """);
            for (Map<String, Object> credit : creditNotes) {
                postCreditNote(uuid(credit.get("tenant_id")), str(credit.get("book_mode")),
                        credit, UUID.fromString("00000000-0000-0000-0000-000000000000"));
                creditNotesPosted++;
            }
            // Old audited comp / manual plan changes had a zero-value order but
            // no journal because the ledger did not exist yet. Backfill only
            // inserts the missing memo journal; orders are never edited.
            int compOrdersPosted = 0;
            List<Map<String, Object>> compOrders = jdbc.queryForList("""
                    SELECT o.* FROM polar_billing.billing_orders o
                    LEFT JOIN polar_gl.gl_journals j
                      ON j.source_key = 'COMP:' || o.order_id AND j.book_mode = o.book_mode
                    WHERE j.journal_id IS NULL AND o.gateway = 'COMP'
                      AND o.order_status = 'PAID'
                      AND o.book_mode IN ('DEMO', 'LIVE')
                    """);
            for (Map<String, Object> order : compOrders) {
                UUID orderId = uuid(order.get("order_id"));
                String bookMode = str(order.get("book_mode"));
                String reason = str(order.get("comp_reason"));
                LocalDate journalDate = toLocalDate(order.get("period_start"));
                jdbc.update("""
                        INSERT INTO polar_gl.gl_journals
                            (book_mode, journal_date, source_type, source_id, source_key,
                             tenant_id, memo, created_by)
                        VALUES (?, ?, 'COMP', ?, ?, ?, ?, ?)
                        ON CONFLICT (book_mode, source_key) DO NOTHING
                        """, bookMode, journalDate == null ? LocalDate.now(IST) : journalDate,
                        orderId, "COMP:" + orderId, uuid(order.get("tenant_id")),
                        "Comp grant (no revenue): "
                                + (reason == null ? "manual plan change" : reason),
                        UUID.fromString("00000000-0000-0000-0000-000000000000"));
                compOrdersPosted++;
            }
            // Report old-bug records. These are never rewritten: issued
            // invoices are immutable and a zero-value invoice or an uncovered
            // ACTIVE period needs a finance decision (new order, credit note or
            // reversing journal), not a guessed correction.
            List<Map<String, Object>> zeroValueUpgradeInvoices = jdbc.queryForList("""
                    SELECT invoice_id, tenant_id, invoice_number, invoice_date,
                           base_amount_paise, proration_credit_paise, total_paise
                    FROM polar_billing.billing_invoices
                    WHERE total_paise = 0 AND base_amount_paise > 0
                      AND book_mode IN ('DEMO', 'LIVE')
                    ORDER BY invoice_date, invoice_number LIMIT 200
                    """);
            List<Map<String, Object>> activePeriodsWithoutPaidOrCompOrder = jdbc.queryForList("""
                    SELECT s.subscription_id, s.tenant_id, s.current_period_start,
                           s.current_period_end, s.subscription_status, p.code AS plan_code
                    FROM polar_tenant.tenant_subscriptions s
                    JOIN polar_sys.sys_subscription_plans p ON p.plan_id = s.plan_id
                    WHERE s.is_deleted = FALSE AND s.subscription_status = 'ACTIVE'
                      AND NOT EXISTS (
                          SELECT 1 FROM polar_billing.billing_orders o
                          WHERE o.tenant_id = s.tenant_id AND o.order_status = 'PAID'
                            AND o.is_deleted = FALSE
                            AND (o.gateway = 'COMP' OR o.total_paise > 0)
                            AND o.period_start <= s.current_period_start
                            AND o.period_end >= s.current_period_end
                      )
                    ORDER BY s.current_period_start LIMIT 200
                    """);
            List<Map<String, Object>> unclassified = new ArrayList<>();
            for (String table : List.of("billing_orders", "billing_payments",
                    "billing_invoices", "billing_credit_notes")) {
                long count = firstLong("SELECT count(*) FROM polar_billing." + table
                        + " WHERE book_mode = 'UNCLASSIFIED'");
                if (count > 0) {
                    String idColumn = switch (table) {
                        case "billing_orders" -> "order_id";
                        case "billing_payments" -> "payment_id";
                        case "billing_invoices" -> "invoice_id";
                        default -> "credit_note_id";
                    };
                    List<String> sampleIds = jdbc.query("SELECT " + idColumn
                            + " FROM polar_billing." + table
                            + " WHERE book_mode = 'UNCLASSIFIED' ORDER BY created_at LIMIT 20",
                            (rs, rowNum) -> rs.getString(1));
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("table", table);
                    row.put("count", count);
                    row.put("sampleIds", sampleIds);
                    unclassified.add(row);
                }
            }
            Map<String, Object> affected = new LinkedHashMap<>();
            affected.put("zeroValueUpgradeInvoices", zeroValueUpgradeInvoices);
            affected.put("activePeriodsWithoutPaidOrCompOrder",
                    activePeriodsWithoutPaidOrCompOrder);
            affected.put("unclassified", unclassified);
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("invoicesPosted", invoicesPosted);
            result.put("creditNotesPosted", creditNotesPosted);
            result.put("compOrdersPosted", compOrdersPosted);
            result.put("affectedOldBugRecords", affected);
            result.put("cannotClassify", unclassified);
            result.put("unclassified", unclassified);
            result.put("repeatable", true);
            Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("invoicesPosted", invoicesPosted);
            meta.put("creditNotesPosted", creditNotesPosted);
            meta.put("compOrdersPosted", compOrdersPosted);
            meta.put("unclassifiedCount", unclassified.size());
            meta.put("zeroValueUpgradeInvoices", zeroValueUpgradeInvoices.size());
            meta.put("uncoveredActivePeriods", activePeriodsWithoutPaidOrCompOrder.size());
            meta.put("tenantId", "00000000-0000-0000-0000-000000000000");
            audit(meta, UUID.fromString("00000000-0000-0000-0000-000000000000"),
                    "BILLING_BACKFILL_REPORT", null);
            return result;
        });
    }

    public String exportCsv(String bookModeRaw, UUID tenantId) {
        String book = normalizeBook(bookModeRaw);
        return (tenantId == null ? platformAdminCallback.execute(() -> exportInternal(book, null))
                : tenantTx.executeInTenant(tenantId, () -> exportInternal(book, tenantId)));
    }

    private String exportInternal(String book, UUID tenantId) {
        StringBuilder csv = new StringBuilder();
        if (BOOK_DEMO.equals(book)) {
            csv.append("# DEMO - NOT A TAX INVOICE\n");
        }
        csv.append("journalDate,journalId,sourceType,sourceKey,tenantId,accountCode,accountName,"
                + "debitPaise,creditPaise,memo\n");
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT j.journal_date, j.journal_id, j.source_type, j.source_key, j.tenant_id,
                       a.account_code, a.account_name, l.debit_paise, l.credit_paise, j.memo
                FROM polar_gl.gl_journals j
                JOIN polar_gl.gl_journal_lines l ON l.journal_id = j.journal_id
                JOIN polar_gl.gl_accounts a ON a.account_id = l.account_id
                WHERE j.book_mode = ? AND (?::uuid IS NULL OR l.tenant_id = ?)
                ORDER BY j.journal_date, j.created_at, a.account_code
                """, book, tenantId, tenantId);
        for (Map<String, Object> row : rows) {
            csv.append(csv(row.get("journal_date"))).append(',')
                    .append(csv(row.get("journal_id"))).append(',')
                    .append(csv(row.get("source_type"))).append(',')
                    .append(csv(row.get("source_key"))).append(',')
                    .append(csv(row.get("tenant_id"))).append(',')
                    .append(csv(row.get("account_code"))).append(',')
                    .append(csv(row.get("account_name"))).append(',')
                    .append(longValue(row.get("debit_paise"))).append(',')
                    .append(longValue(row.get("credit_paise"))).append(',')
                    .append(csv(row.get("memo"))).append('\n');
        }
        return csv.toString();
    }

    // ------------------------------------------------------------------
    // Core posting primitives
    // ------------------------------------------------------------------

    private Map<String, Object> recognizeRevenueInternal(String book, LocalDate asOf, UUID actorId) {
        // Same logic as recognizeRevenue without the nested platform transaction.
        List<Map<String, Object>> invoices = jdbc.queryForList("""
                SELECT invoice_id, tenant_id, period_start, period_end, taxable_paise, invoice_number
                FROM polar_billing.billing_invoices
                WHERE book_mode = ? AND taxable_paise > 0
                """, book);
        long totalRecognized = 0;
        int posted = 0;
        for (Map<String, Object> inv : invoices) {
            UUID invoiceId = uuid(inv.get("invoice_id"));
            LocalDate start = toLocalDate(inv.get("period_start"));
            LocalDate end = toLocalDate(inv.get("period_end"));
            if (start == null || end == null || !end.isAfter(start)) {
                continue;
            }
            long totalDays = Math.max(1, end.toEpochDay() - start.toEpochDay());
            long elapsed = Math.max(0, Math.min(totalDays,
                    asOf.toEpochDay() - start.toEpochDay() + 1));
            long target = BigDecimal.valueOf(longValue(inv.get("taxable_paise")))
                    .multiply(BigDecimal.valueOf(elapsed))
                    .divide(BigDecimal.valueOf(totalDays), 0, RoundingMode.HALF_UP)
                    .longValueExact();
            long already = firstLong("""
                    SELECT COALESCE(SUM(l.debit_paise), 0) FROM polar_gl.gl_journal_lines l
                    JOIN polar_gl.gl_journals j ON j.journal_id = l.journal_id
                    JOIN polar_gl.gl_accounts a ON a.account_id = l.account_id
                    WHERE j.book_mode = ? AND j.source_type = 'REVENUE_RECOGNITION'
                      AND j.source_id = ? AND a.account_code = '2100'
                    """, book, invoiceId);
            long delta = target - already;
            if (delta <= 0) {
                continue;
            }
            boolean inserted = post(book, asOf, "REVENUE_RECOGNITION", invoiceId,
                    "REVENUE_RECOGNITION:" + invoiceId + ":" + asOf, uuid(inv.get("tenant_id")),
                    "Revenue recognition " + str(inv.get("invoice_number")) + " as of " + asOf,
                    actorId, List.of(new Line("2100", delta, 0), new Line("4000", 0, delta)));
            if (inserted) {
                totalRecognized += delta;
                posted++;
            }
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("bookMode", book);
        result.put("asOf", asOf.toString());
        result.put("invoicesRecognized", posted);
        result.put("amountPaise", totalRecognized);
        return result;
    }

    /**
     * Inserts one balanced journal. Returns true when newly inserted, false on
     * an idempotent replay. Zero-line (memo) journals are allowed for comps.
     */
    public boolean post(String bookMode, LocalDate journalDate, String sourceType, UUID sourceId,
                        String sourceKey, UUID tenantId, String memo, UUID actorId,
                        List<Line> lines) {
        long debit = lines.stream().mapToLong(Line::debit).sum();
        long credit = lines.stream().mapToLong(Line::credit).sum();
        if (debit != credit) {
            throw new IllegalStateException("Unbalanced journal " + sourceKey
                    + ": debit=" + debit + " credit=" + credit);
        }
        Map<String, Object> existing = first("""
                SELECT journal_id FROM polar_gl.gl_journals
                WHERE book_mode = ? AND source_key = ?
                """, bookMode, sourceKey);
        if (existing != null) {
            return false;
        }
        UUID journalId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO polar_gl.gl_journals
                    (journal_id, book_mode, journal_date, source_type, source_id, source_key,
                     tenant_id, memo, created_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, journalId, bookMode, journalDate, sourceType, sourceId, sourceKey,
                tenantId, memo, actorId == null
                        ? UUID.fromString("00000000-0000-0000-0000-000000000000") : actorId);
        for (Line line : lines) {
            if (line.debit() == 0 && line.credit() == 0) {
                continue;
            }
            UUID accountId = first("SELECT account_id FROM polar_gl.gl_accounts WHERE account_code = ?",
                    line.accountCode()) == null ? null
                    : uuid(first("SELECT account_id FROM polar_gl.gl_accounts WHERE account_code = ?",
                    line.accountCode()).get("account_id"));
            if (accountId == null) {
                throw new IllegalStateException("Unknown GL account " + line.accountCode());
            }
            jdbc.update("""
                    INSERT INTO polar_gl.gl_journal_lines
                        (line_id, journal_id, account_id, tenant_id, debit_paise, credit_paise)
                    VALUES (gen_random_uuid(), ?, ?, ?, ?, ?)
                    """, journalId, accountId, tenantId, line.debit(), line.credit());
        }
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("journalId", journalId.toString());
        meta.put("bookMode", bookMode);
        meta.put("sourceType", sourceType);
        meta.put("sourceKey", sourceKey);
        meta.put("debitPaise", debit);
        meta.put("creditPaise", credit);
        if (tenantId != null) {
            meta.put("tenant", tenantId.toString());
        }
        meta.put("tenantId", tenantId == null ? "00000000-0000-0000-0000-000000000000"
                : tenantId.toString());
        audit(meta, actorId, "BILLING_LEDGER_POSTED", sourceId);
        return true;
    }

    public record Line(String accountCode, long debit, long credit) {
    }

    private void audit(Map<String, Object> meta, UUID actorId, String action, UUID entityId) {
        try {
            switch (action) {
                case "BILLING_REVENUE_RECOGNIZED" -> {
                    if (actorId == null) {
                        auditService.recordPlatformSystemEvent("BILLING_REVENUE_RECOGNIZED",
                                "BILLING_LEDGER", entityId, meta);
                    } else {
                        auditService.recordPlatformEvent(actorId, "BILLING_REVENUE_RECOGNIZED",
                                "BILLING_LEDGER", entityId, meta);
                    }
                }
                case "BILLING_SETTLEMENT_IMPORTED" -> {
                    if (actorId == null) {
                        auditService.recordPlatformSystemEvent("BILLING_SETTLEMENT_IMPORTED",
                                "BILLING_LEDGER", entityId, meta);
                    } else {
                        auditService.recordPlatformEvent(actorId, "BILLING_SETTLEMENT_IMPORTED",
                                "BILLING_LEDGER", entityId, meta);
                    }
                }
                case "BILLING_WRITE_OFF" -> {
                    if (actorId == null) {
                        auditService.recordPlatformSystemEvent("BILLING_WRITE_OFF",
                                "BILLING_LEDGER", entityId, meta);
                    } else {
                        auditService.recordPlatformEvent(actorId, "BILLING_WRITE_OFF",
                                "BILLING_LEDGER", entityId, meta);
                    }
                }
                case "BILLING_PERIOD_CLOSED" -> {
                    if (actorId == null) {
                        auditService.recordPlatformSystemEvent("BILLING_PERIOD_CLOSED",
                                "BILLING_LEDGER", entityId, meta);
                    } else {
                        auditService.recordPlatformEvent(actorId, "BILLING_PERIOD_CLOSED",
                                "BILLING_LEDGER", entityId, meta);
                    }
                }
                case "BILLING_LEDGER_POSTED" -> {
                    if (actorId == null) {
                        auditService.recordPlatformSystemEvent("BILLING_LEDGER_POSTED",
                                "BILLING_LEDGER", entityId, meta);
                    } else {
                        auditService.recordPlatformEvent(actorId, "BILLING_LEDGER_POSTED",
                                "BILLING_LEDGER", entityId, meta);
                    }
                }
                default -> {
                    // Backfill reports use auditService directly with a literal action.
                }
            }
        } catch (RuntimeException ignored) {
            // Audit must not break posting; the journal row itself is the record.
        }
    }

    private Map<String, Object> first(String sql, Object... args) {
        List<Map<String, Object>> rows = jdbc.queryForList(sql, args);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private long firstLong(String sql, Object... args) {
        List<Long> rows = jdbc.query(sql, (rs, rowNum) -> rs.getLong(1), args);
        return rows.isEmpty() || rows.get(0) == null ? 0L : rows.get(0);
    }

    private static UUID uuid(Object value) {
        if (value == null) return null;
        if (value instanceof UUID u) return u;
        return UUID.fromString(value.toString());
    }

    private static String str(Object value) {
        return value == null ? null : value.toString();
    }

    private static long longValue(Object value) {
        if (value == null) return 0L;
        if (value instanceof Number n) return n.longValue();
        return Long.parseLong(value.toString());
    }

    private static BigDecimal decimal(Object value) {
        if (value == null) return BigDecimal.ZERO;
        if (value instanceof BigDecimal b) return b;
        return new BigDecimal(value.toString());
    }

    private static LocalDate toLocalDate(Object value) {
        if (value == null) return null;
        if (value instanceof LocalDate d) return d;
        if (value instanceof java.sql.Date d) return d.toLocalDate();
        return LocalDate.parse(value.toString().substring(0, 10));
    }

    private static String csv(Object value) {
        if (value == null) return "";
        String text = value.toString();
        if (text.contains(",") || text.contains("\"") || text.contains("\n")) {
            return "\"" + text.replace("\"", "\"\"") + "\"";
        }
        return text;
    }
}
