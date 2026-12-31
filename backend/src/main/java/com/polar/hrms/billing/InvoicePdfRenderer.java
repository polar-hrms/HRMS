package com.polar.hrms.billing;

import com.polar.hrms.billing.BillingDtos.InvoiceResponse;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Minimal, dependency-free PDF renderer for invoices. Each invoice line is
 * plain Helvetica text; the PDF contains the CGST Rule 46 particulars that the
 * invoice row holds, including an authorised signature field.
 */
public final class InvoicePdfRenderer {

    private InvoicePdfRenderer() {
    }

    public static byte[] render(InvoiceResponse invoice) {
        List<String> lines = new ArrayList<>();
        boolean demo = invoice.documentTitle() != null
                && invoice.documentTitle().contains("DEMO");
        if (demo) {
            lines.add("DEMO - NOT A TAX INVOICE");
        }
        lines.add(invoice.documentTitle());
        lines.add("Invoice No: " + invoice.invoiceNumber());
        lines.add("Invoice Date: " + invoice.invoiceDate());
        lines.add("Financial Year: " + invoice.financialYear());
        lines.add("");
        lines.add("Supplier: " + invoice.supplierLegalName());
        lines.add("Address: " + invoice.supplierAddress());
        lines.add("State: " + invoice.supplierState()
                + (invoice.supplierStateCode() == null ? "" : " (" + invoice.supplierStateCode() + ")"));
        lines.add("GSTIN: " + (invoice.supplierGstin() == null ? "-" : invoice.supplierGstin()));
        lines.add("CIN: " + (invoice.supplierCin() == null || invoice.supplierCin().isBlank()
                ? "-" : invoice.supplierCin()));
        lines.add("");
        lines.add("Recipient: " + invoice.recipientLegalName());
        lines.add("Address: " + invoice.recipientAddress());
        lines.add("State: " + invoice.recipientState()
                + (invoice.recipientStateCode() == null ? "" : " (" + invoice.recipientStateCode() + ")"));
        lines.add("GSTIN: " + (invoice.recipientGstin() == null ? "-" : invoice.recipientGstin()));
        lines.add("Place of supply: " + invoice.placeOfSupplyState()
                + (invoice.placeOfSupplyStateCode() == null ? "" : " (" + invoice.placeOfSupplyStateCode() + ")"));
        lines.add("");
        lines.add("Plan: " + invoice.planName() + " (" + invoice.planCode() + ")");
        lines.add("Billing cycle: " + invoice.billingCycle());
        lines.add("Period: " + invoice.periodStart() + " to " + invoice.periodEnd());
        lines.add("SAC: " + (invoice.sacCode() == null || invoice.sacCode().isBlank()
                ? "-" : invoice.sacCode()));
        lines.add("");
        lines.add("Base amount (paise): " + invoice.baseAmountPaise());
        if (invoice.prorationCreditPaise() > 0) {
            lines.add("Proration credit (paise): " + invoice.prorationCreditPaise());
        }
        lines.add("Taxable value (paise): " + invoice.taxablePaise());
        lines.add("Tax rate: " + BigDecimal.valueOf(invoice.taxRateBp())
                .movePointLeft(2).stripTrailingZeros().toPlainString() + "%");
        lines.add("CGST (paise): " + invoice.cgstPaise());
        lines.add("SGST (paise): " + invoice.sgstPaise());
        lines.add("IGST (paise): " + invoice.igstPaise());
        lines.add("Total (paise): " + invoice.totalPaise() + " " + invoice.currency());
        lines.add("");
        lines.add("Authorised signature: " + invoice.authorisedSignatory());
        lines.add("____________________________");
        if (demo) {
            lines.add("DEMO - NOT A TAX INVOICE");
        }
        return buildPdf(lines);
    }

    private static byte[] buildPdf(List<String> lines) {
        StringBuilder content = new StringBuilder();
        content.append("BT\n/F1 10 Tf\n");
        float y = 800;
        for (String line : lines) {
            content.append("1 0 0 1 40 ").append(String.format("%.2f", y)).append(" Tm\n");
            content.append("(").append(escape(line)).append(") Tj\n");
            y -= 14;
            if (y < 40) {
                break;
            }
        }
        content.append("ET\n");
        byte[] contentBytes = content.toString().getBytes(StandardCharsets.ISO_8859_1);

        List<byte[]> objects = new ArrayList<>();
        objects.add("<< /Type /Catalog /Pages 2 0 R >>".getBytes(StandardCharsets.ISO_8859_1));
        objects.add("<< /Type /Pages /Kids [3 0 R] /Count 1 >>".getBytes(StandardCharsets.ISO_8859_1));
        objects.add("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] "
                .concat("/Resources << /Font << /F1 4 0 R >> >> /Contents 5 0 R >>")
                .getBytes(StandardCharsets.ISO_8859_1));
        objects.add("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>"
                .getBytes(StandardCharsets.ISO_8859_1));
        byte[] streamHeader = ("<< /Length " + contentBytes.length + " >>\nstream\n")
                .getBytes(StandardCharsets.ISO_8859_1);
        byte[] streamFooter = "\nendstream".getBytes(StandardCharsets.ISO_8859_1);
        byte[] streamObject = new byte[streamHeader.length + contentBytes.length + streamFooter.length];
        System.arraycopy(streamHeader, 0, streamObject, 0, streamHeader.length);
        System.arraycopy(contentBytes, 0, streamObject, streamHeader.length, contentBytes.length);
        System.arraycopy(streamFooter, 0, streamObject, streamHeader.length + contentBytes.length,
                streamFooter.length);
        objects.add(streamObject);

        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        write(out, "%PDF-1.4\n");
        int[] offsets = new int[objects.size() + 1];
        for (int i = 0; i < objects.size(); i++) {
            offsets[i + 1] = out.size();
            write(out, (i + 1) + " 0 obj\n");
            out.writeBytes(objects.get(i));
            write(out, "\nendobj\n");
        }
        int xref = out.size();
        write(out, "xref\n0 " + (objects.size() + 1) + "\n0000000000 65535 f \n");
        for (int i = 1; i <= objects.size(); i++) {
            write(out, String.format("%010d 00000 n \n", offsets[i]));
        }
        write(out, "trailer\n<< /Size " + (objects.size() + 1) + " /Root 1 0 R >>\nstartxref\n"
                + xref + "\n%%EOF\n");
        return out.toByteArray();
    }

    private static void write(java.io.ByteArrayOutputStream out, String text) {
        out.writeBytes(text.getBytes(StandardCharsets.ISO_8859_1));
    }

    private static String escape(String text) {
        if (text == null) {
            return "";
        }
        return text.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)")
                .replaceAll("[^\\x20-\\x7E]", " ");
    }
}
