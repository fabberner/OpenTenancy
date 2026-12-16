package org.opentenancy.communication;

import java.net.InetAddress;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;

/**
 * Helpers of the proof page (requirement 185, decision 533): the SHA-256 of the confirmed document, the shortened IP
 * address (IPv4 /24, IPv6 /48) and the device read from the user agent.
 */
final class ConfirmationProof {

    private ConfirmationProof() {
    }

    static String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** "192.0.2.0/24" or "2001:db8:1::/48"; null for anything that is not an IP literal. */
    static String ipPrefix(String address) {
        if (address == null || address.isBlank() || !address.matches("[0-9a-fA-F.:]+")) {
            return null;
        }
        try {
            byte[] bytes = InetAddress.ofLiteral(address.strip()).getAddress();
            if (bytes.length == 4) {
                return (bytes[0] & 0xff) + "." + (bytes[1] & 0xff) + "." + (bytes[2] & 0xff) + ".0/24";
            }
            StringBuilder prefix = new StringBuilder();
            for (int i = 0; i < 6; i += 2) {
                prefix.append(Integer.toHexString(((bytes[i] & 0xff) << 8) | (bytes[i + 1] & 0xff))).append(':');
            }
            return prefix + ":/48";
        } catch (IllegalArgumentException _) {
            return null;
        }
    }

    /** "Chrome on Android" and the like; null without user agent. */
    static String device(String userAgent) {
        if (userAgent == null || userAgent.isBlank()) {
            return null;
        }
        String ua = userAgent.toLowerCase(Locale.ROOT);
        String browser;
        if (ua.contains("edg/") || ua.contains("edga/") || ua.contains("edgios/")) {
            browser = "Edge";
        } else if (ua.contains("firefox/") || ua.contains("fxios/")) {
            browser = "Firefox";
        } else if (ua.contains("opr/")) {
            browser = "Opera";
        } else if (ua.contains("chrome/") || ua.contains("crios/")) {
            browser = "Chrome";
        } else if (ua.contains("safari/")) {
            browser = "Safari";
        } else {
            browser = null;
        }
        String system;
        if (ua.contains("android")) {
            system = "Android";
        } else if (ua.contains("iphone") || ua.contains("ipad")) {
            system = "iOS";
        } else if (ua.contains("windows")) {
            system = "Windows";
        } else if (ua.contains("mac os x") || ua.contains("macintosh")) {
            system = "macOS";
        } else if (ua.contains("linux")) {
            system = "Linux";
        } else {
            system = null;
        }
        if (browser == null && system == null) {
            return truncate(userAgent, 120);
        }
        return browser == null ? system : system == null ? browser : browser + " / " + system;
    }

    static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        String text = value.strip();
        return text.length() > max ? text.substring(0, max) : text;
    }
}
