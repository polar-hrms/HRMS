package com.polar.hrms.billing;

import com.polar.hrms.billing.Pricing.TaxBreakup;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Part A arithmetic: paise, tax rounding, proration, IST and FY boundaries. */
class BillingPricingTest {

    @Test
    void taxChargesNothingWithoutSupplierGstinAndDoesNotCallItTaxInvoice() {
        TaxBreakup none = Pricing.tax(100_000, false, new BigDecimal("18"), "Karnataka", "Maharashtra");
        assertThat(none.taxApplied()).isFalse();
        assertThat(none.totalTaxPaise()).isZero();
        assertThat(none.totalPaise()).isEqualTo(100_000);
    }

    @Test
    void intraStateTaxSplitsIntoCgstAndSgstWithExactTotal() {
        // 999 paise at 18% = 179.82 => HALF_UP 180; CGST 90 + SGST 90.
        TaxBreakup tax = Pricing.tax(999, true, new BigDecimal("18"), "Karnataka", "Karnataka");
        assertThat(tax.taxRateBp()).isEqualTo(1800);
        assertThat(tax.interState()).isFalse();
        assertThat(tax.cgstPaise()).isEqualTo(90);
        assertThat(tax.sgstPaise()).isEqualTo(90);
        assertThat(tax.igstPaise()).isZero();
        assertThat(tax.totalPaise()).isEqualTo(1179);
    }

    @Test
    void oddTaxSplitsWithRemainderToSgstAndHalfUpRounding() {
        // 99 paise at 18% = 17.82 => 18; CGST 9 + SGST 9.
        TaxBreakup first = Pricing.tax(99, true, new BigDecimal("18"), "Karnataka", "KARNATAKA");
        assertThat(first.cgstPaise() + first.sgstPaise()).isEqualTo(18);
        assertThat(first.totalPaise()).isEqualTo(117);
        // 101 paise at 18% = 18.18 => 18.
        TaxBreakup second = Pricing.tax(101, true, new BigDecimal("18"), "Karnataka", "Karnataka");
        assertThat(second.totalTaxPaise()).isEqualTo(18);
        // 183 paise at 18% = 32.94 => 33; CGST 16, SGST 17.
        TaxBreakup third = Pricing.tax(183, true, new BigDecimal("18"), "Karnataka", "Karnataka");
        assertThat(third.cgstPaise()).isEqualTo(16);
        assertThat(third.sgstPaise()).isEqualTo(17);
        assertThat(third.totalTaxPaise()).isEqualTo(33);
        // 25 paise at 18% = 4.5 => HALF_UP 5; CGST 2, SGST 3.
        TaxBreakup half = Pricing.tax(25, true, new BigDecimal("18"), "Karnataka", "Karnataka");
        assertThat(half.totalTaxPaise()).isEqualTo(5);
        assertThat(half.cgstPaise()).isEqualTo(2);
        assertThat(half.sgstPaise()).isEqualTo(3);
    }

    @Test
    void interStateTaxChargesIgst() {
        TaxBreakup tax = Pricing.tax(100_000, true, new BigDecimal("18"), "Karnataka", "Maharashtra");
        assertThat(tax.interState()).isTrue();
        assertThat(tax.igstPaise()).isEqualTo(18_000);
        assertThat(tax.cgstPaise()).isZero();
        assertThat(tax.sgstPaise()).isZero();
        assertThat(tax.totalPaise()).isEqualTo(118_000);
    }

    @Test
    void prorationRoundsHalfUpAndClamps() {
        assertThat(Pricing.prorate(1_000, 10, 30)).isEqualTo(333);
        assertThat(Pricing.prorate(1_000, 5, 30)).isEqualTo(167);
        assertThat(Pricing.prorate(1_000, 0, 30)).isZero();
        assertThat(Pricing.prorate(1_000, 45, 30)).isEqualTo(1_000);
    }

    @Test
    void istAndFinancialYearBoundaries() {
        // 31 March 2026 23:59:59 IST is FY 2025-26; one second later is FY 2026-27.
        Instant beforeFy = LocalDate.of(2026, 3, 31).atTime(23, 59, 59).toInstant(ZoneOffset.ofHoursMinutes(5, 30));
        Instant afterFy = beforeFy.plusSeconds(1);
        assertThat(Pricing.todayIst(beforeFy)).isEqualTo(LocalDate.of(2026, 3, 31));
        assertThat(Pricing.todayIst(afterFy)).isEqualTo(LocalDate.of(2026, 4, 1));
        assertThat(Pricing.financialYear(Pricing.todayIst(beforeFy))).isEqualTo("2025-26");
        assertThat(Pricing.financialYear(Pricing.todayIst(afterFy))).isEqualTo("2026-27");
        assertThat(Pricing.financialYearToken(LocalDate.of(2026, 3, 31))).isEqualTo("2526");
        assertThat(Pricing.financialYearToken(LocalDate.of(2026, 4, 1))).isEqualTo("2627");
        // UTC 31 March 20:00 is already 1 April 01:30 in IST.
        assertThat(Pricing.todayIst(Instant.parse("2026-03-31T20:00:00Z")))
                .isEqualTo(LocalDate.of(2026, 4, 1));
    }

    @Test
    void serialIsAtMostSixteenCharactersAndGaplessPerSequence() {
        String one = Pricing.serial("INV", LocalDate.of(2026, 4, 1), 1);
        assertThat(one).isEqualTo("INV262700000001");
        assertThat(one).hasSize(15);
        String max = Pricing.serial("ABCDEFGH", LocalDate.of(2026, 4, 1), 99_999_999L);
        assertThat(max).hasSize(16);
        assertThat(max).startsWith("ABCD262799999999");
        assertThat(Pricing.serial("", LocalDate.of(2027, 3, 31), 2))
                .isEqualTo("INV262700000002");
        assertThatThrownBy(() -> Pricing.serial("INV", LocalDate.of(2026, 4, 1), 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Pricing.serial("INV", LocalDate.of(2026, 4, 1), 100_000_000L))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rupeesConvertToIntegerPaise() {
        assertThat(Pricing.toPaise(new BigDecimal("999.00"))).isEqualTo(99_900);
        assertThat(Pricing.toPaise(new BigDecimal("0.01"))).isEqualTo(1);
        assertThat(Pricing.toPaise(new BigDecimal("12.345"))).isEqualTo(1_235);
        assertThat(Pricing.toPaise(null)).isZero();
    }
}
