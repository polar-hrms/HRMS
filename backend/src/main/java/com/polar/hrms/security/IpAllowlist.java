package com.polar.hrms.security;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.List;

/**
 * GAP-M5-01: parses and evaluates comma-separated IP/CIDR allow-list entries.
 * No DNS lookup is performed; only numeric IPv4/IPv6 literals are accepted.
 * IPv4-mapped IPv6 peers (::ffff:a.b.c.d) are matched against IPv4 ranges.
 */
public final class IpAllowlist {

    private static final String NUMERIC_LITERAL = "[0-9a-fA-F:.]+";

    private IpAllowlist() {
    }

    /** Returns a normalized list or null when blank. Throws IllegalArgumentException on bad input. */
    public static String normalize(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        List<String> entries = new ArrayList<>();
        for (String part : raw.split(",")) {
            String entry = part.trim();
            if (entry.isEmpty()) {
                continue;
            }
            parse(entry);
            entries.add(entry);
        }
        return entries.isEmpty() ? null : String.join(",", entries);
    }

    public static boolean matches(String allowlist, String clientIp) {
        if (allowlist == null || allowlist.isBlank()) {
            return true;
        }
        if (clientIp == null || clientIp.isBlank()) {
            return false;
        }
        String trimmed = clientIp.trim();
        if (!trimmed.matches(NUMERIC_LITERAL)) {
            return false;
        }
        byte[] clientBytes;
        try {
            clientBytes = addressBytes(InetAddress.getByName(trimmed));
        } catch (UnknownHostException exception) {
            return false;
        }
        for (String part : allowlist.split(",")) {
            String entry = part.trim();
            if (entry.isEmpty()) {
                continue;
            }
            Cidr range = parse(entry);
            if (clientBytes.length != range.address().length) {
                continue;
            }
            int prefix = range.prefix();
            int fullBytes = prefix / 8;
            int remainingBits = prefix % 8;
            boolean same = true;
            for (int index = 0; index < fullBytes; index++) {
                if (clientBytes[index] != range.address()[index]) {
                    same = false;
                    break;
                }
            }
            if (same && remainingBits > 0) {
                int mask = (0xFF << (8 - remainingBits)) & 0xFF;
                same = (clientBytes[fullBytes] & mask)
                        == (range.address()[fullBytes] & mask);
            }
            if (same) {
                return true;
            }
        }
        return false;
    }

    private static Cidr parse(String entry) {
        String addressPart = entry;
        Integer prefix = null;
        int slash = entry.indexOf('/');
        if (slash >= 0) {
            addressPart = entry.substring(0, slash);
            try {
                prefix = Integer.parseInt(entry.substring(slash + 1));
            } catch (NumberFormatException exception) {
                throw new IllegalArgumentException("Invalid CIDR prefix: " + entry);
            }
        }
        if (addressPart.isEmpty() || !addressPart.matches(NUMERIC_LITERAL)) {
            throw new IllegalArgumentException("Invalid IP address: " + entry);
        }
        InetAddress address;
        try {
            address = InetAddress.getByName(addressPart);
        } catch (UnknownHostException exception) {
            throw new IllegalArgumentException("Invalid IP address: " + entry);
        }
        byte[] bytes = addressBytes(address);
        int maxBits = bytes.length * 8;
        if (prefix == null) {
            prefix = maxBits;
        }
        if (prefix < 0 || prefix > maxBits) {
            throw new IllegalArgumentException("Invalid CIDR prefix: " + entry);
        }
        return new Cidr(bytes, prefix);
    }

    private static byte[] addressBytes(InetAddress address) {
        byte[] bytes = address.getAddress();
        if (bytes.length == 16 && isIpv4Mapped(bytes)) {
            return new byte[] {bytes[12], bytes[13], bytes[14], bytes[15]};
        }
        return bytes;
    }

    private static boolean isIpv4Mapped(byte[] bytes) {
        for (int index = 0; index < 10; index++) {
            if (bytes[index] != 0) {
                return false;
            }
        }
        return bytes[10] == (byte) 0xFF && bytes[11] == (byte) 0xFF;
    }

    private record Cidr(byte[] address, int prefix) {
    }
}
