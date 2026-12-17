package com.portfolio.devportal.service;

import org.springframework.http.HttpStatus;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.util.Locale;

/**
 * Validates outbound webhook URLs against SSRF by checking scheme, hostname,
 * and every resolved IP address (IPv4 and IPv6, including ULA, CGNAT, 0.0.0.0/8,
 * link-local metadata ranges, and IPv4-mapped IPv6 addresses).
 */
public final class WebhookUrlValidator {

    private WebhookUrlValidator() {}

    public static String validate(String url, boolean allowLoopbackTargets) {
        try {
            URI uri = URI.create(url);
            String scheme = uri.getScheme();
            String host = uri.getHost();
            if (scheme == null || (!scheme.equalsIgnoreCase("http") && !scheme.equalsIgnoreCase("https"))
                    || host == null || host.isBlank() || uri.getUserInfo() != null) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "Invalid Webhook URL",
                        "Webhook targetUrl must be a valid http(s) URL without embedded credentials");
            }
            if (!allowLoopbackTargets) {
                String lowerHost = host.toLowerCase(Locale.ROOT);
                if (lowerHost.startsWith("[") && lowerHost.endsWith("]")) {
                    lowerHost = lowerHost.substring(1, lowerHost.length() - 1);
                }
                if (lowerHost.equals("localhost")
                        || lowerHost.endsWith(".localhost")
                        || lowerHost.endsWith(".local")
                        || lowerHost.endsWith(".internal")) {
                    throw new ApiException(HttpStatus.BAD_REQUEST, "Unsafe Webhook Target",
                            "Loopback or local webhook targets are blocked");
                }
                InetAddress[] addresses = InetAddress.getAllByName(host);
                if (addresses.length == 0) {
                    throw new ApiException(HttpStatus.BAD_REQUEST, "Invalid Webhook URL",
                            "Webhook host did not resolve to any IP address");
                }
                for (InetAddress addr : addresses) {
                    if (isBlockedAddress(addr)) {
                        throw new ApiException(HttpStatus.BAD_REQUEST, "Unsafe Webhook Target",
                                "Private, loopback, link-local, ULA, or CGNAT webhook targets are blocked");
                    }
                }
            }
            return url;
        } catch (ApiException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Invalid Webhook URL",
                    "Unable to parse or resolve webhook URL");
        }
    }

    static boolean isBlockedAddress(InetAddress addr) {
        if (addr.isLoopbackAddress()
                || addr.isAnyLocalAddress()
                || addr.isLinkLocalAddress()
                || addr.isSiteLocalAddress()
                || addr.isMulticastAddress()) {
            return true;
        }
        byte[] bytes = addr.getAddress();
        if (addr instanceof Inet4Address && bytes.length == 4) {
            return isBlockedIpv4(bytes, 0);
        }
        if (addr instanceof Inet6Address && bytes.length == 16) {
            // IPv4-mapped IPv6 (::ffff:0:0/96) or deprecated IPv4-compatible IPv6 (::/96)
            if (isIpv4MappedIpv6(bytes) || isIpv4CompatibleIpv6(bytes)) {
                return isBlockedIpv4(bytes, 12);
            }
            int b0 = bytes[0] & 0xFF;
            int b1 = bytes[1] & 0xFF;
            // 6to4 (2002::/16 — embeds an IPv4 address in bytes 2..5)
            if (b0 == 0x20 && b1 == 0x02) {
                return true;
            }
            // Unique Local Address (fc00::/7 — covers fc00::/8 and fd00::/8)
            if ((b0 & 0xFE) == 0xFC) {
                return true;
            }
            // Link-local fe80::/10 or site-local fec0::/10
            if (b0 == 0xFE && ((b1 & 0xC0) == 0x80 || (b1 & 0xC0) == 0xC0)) {
                return true;
            }
            // NAT64 well-known prefix 64:ff9b::/96
            if (b0 == 0x00 && b1 == 0x64 && (bytes[2] & 0xFF) == 0xFF && (bytes[3] & 0xFF) == 0x9B) {
                return true;
            }
        }
        return false;
    }

    private static boolean isIpv4MappedIpv6(byte[] b) {
        for (int i = 0; i < 10; i++) {
            if (b[i] != 0) return false;
        }
        return (b[10] & 0xFF) == 0xFF && (b[11] & 0xFF) == 0xFF;
    }

    private static boolean isIpv4CompatibleIpv6(byte[] b) {
        for (int i = 0; i < 12; i++) {
            if (b[i] != 0) return false;
        }
        return true;
    }

    private static boolean isBlockedIpv4(byte[] b, int offset) {
        int b0 = b[offset] & 0xFF;
        int b1 = b[offset + 1] & 0xFF;
        int b2 = b[offset + 2] & 0xFF;
        // 0.0.0.0/8 ("this network")
        if (b0 == 0) return true;
        // 10.0.0.0/8 (RFC 1918)
        if (b0 == 10) return true;
        // 100.64.0.0/10 (RFC 6598 CGNAT + Alibaba metadata 100.100.100.200)
        if (b0 == 100 && (b1 & 0xC0) == 64) return true;
        // 127.0.0.0/8 (loopback)
        if (b0 == 127) return true;
        // 169.254.0.0/16 (link-local / cloud metadata 169.254.169.254)
        if (b0 == 169 && b1 == 254) return true;
        // 172.16.0.0/12 (RFC 1918)
        if (b0 == 172 && (b1 & 0xF0) == 16) return true;
        // 192.0.0.0/24 (IETF protocol assignments) & 192.0.2.0/24 (TEST-NET-1)
        if (b0 == 192 && b1 == 0 && (b2 == 0 || b2 == 2)) return true;
        // 192.168.0.0/16 (RFC 1918)
        if (b0 == 192 && b1 == 168) return true;
        // 198.18.0.0/15 (benchmarking)
        if (b0 == 198 && (b1 == 18 || b1 == 19)) return true;
        // 198.51.100.0/24 (TEST-NET-2)
        if (b0 == 198 && b1 == 51 && b2 == 100) return true;
        // 203.0.113.0/24 (TEST-NET-3)
        if (b0 == 203 && b1 == 0 && b2 == 113) return true;
        // 224.0.0.0/4 (multicast) and 240.0.0.0/4 (reserved/broadcast)
        return b0 >= 224;
    }
}
