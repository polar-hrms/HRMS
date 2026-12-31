package com.polar.hrms.emp.service;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * GAP-M4-06: minimal dependency-free PDF text writer for generated letters.
 * Produces a valid single-page PDF 1.4 document with Helvetica 11pt text.
 */
public final class SimplePdfGenerator {

    private SimplePdfGenerator() {
    }

    public static byte[] fromText(String text) {
        String safe = text == null ? "" : text;
        StringBuilder stream = new StringBuilder();
        stream.append("BT\n/F1 11 Tf\n14 TL\n50 790 Td\n");
        for (String line : wrapLines(safe)) {
            stream.append('(').append(escape(line)).append(") Tj\nT*\n");
        }
        stream.append("ET\n");
        byte[] content = stream.toString().getBytes(StandardCharsets.ISO_8859_1);

        List<byte[]> objects = new ArrayList<>();
        objects.add("<< /Type /Catalog /Pages 2 0 R >>".getBytes(StandardCharsets.ISO_8859_1));
        objects.add("<< /Type /Pages /Kids [3 0 R] /Count 1 >>".getBytes(StandardCharsets.ISO_8859_1));
        objects.add("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] "
                .concat("/Resources << /Font << /F1 4 0 R >> >> /Contents 5 0 R >>")
                .getBytes(StandardCharsets.ISO_8859_1));
        objects.add("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>"
                .getBytes(StandardCharsets.ISO_8859_1));
        byte[] prefix = ("<< /Length " + content.length + " >>\nstream\n")
                .getBytes(StandardCharsets.ISO_8859_1);
        byte[] suffix = "\nendstream".getBytes(StandardCharsets.ISO_8859_1);
        byte[] streamObj = new byte[prefix.length + content.length + suffix.length];
        System.arraycopy(prefix, 0, streamObj, 0, prefix.length);
        System.arraycopy(content, 0, streamObj, prefix.length, content.length);
        System.arraycopy(suffix, 0, streamObj, prefix.length + content.length, suffix.length);
        objects.add(streamObj);

        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        write(out, "%PDF-1.4\n");
        List<Integer> offsets = new ArrayList<>();
        for (int i = 0; i < objects.size(); i++) {
            offsets.add(out.size());
            write(out, (i + 1) + " 0 obj\n");
            out.writeBytes(objects.get(i));
            write(out, "\nendobj\n");
        }
        int xrefStart = out.size();
        write(out, "xref\n0 " + (objects.size() + 1) + "\n");
        write(out, "0000000000 65535 f \n");
        for (Integer offset : offsets) {
            write(out, String.format("%010d 00000 n \n", offset));
        }
        write(out, "trailer\n<< /Size " + (objects.size() + 1) + " /Root 1 0 R >>\n");
        write(out, "startxref\n" + xrefStart + "\n%%EOF\n");
        return out.toByteArray();
    }

    private static List<String> wrapLines(String text) {
        List<String> lines = new ArrayList<>();
        for (String raw : text.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1)) {
            String line = raw;
            while (line.length() > 95) {
                lines.add(line.substring(0, 95));
                line = line.substring(95);
            }
            lines.add(line);
        }
        return lines;
    }

    private static String escape(String value) {
        StringBuilder escaped = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '\\' || c == '(' || c == ')') {
                escaped.append('\\').append(c);
            } else if (c >= 32 && c <= 126) {
                escaped.append(c);
            } else if (c == '\t') {
                escaped.append(' ');
            } else {
                escaped.append('?');
            }
        }
        return escaped.toString();
    }

    private static void write(java.io.ByteArrayOutputStream out, String value) {
        out.writeBytes(value.getBytes(StandardCharsets.ISO_8859_1));
    }
}
