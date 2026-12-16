package com.portfolio.devportal.service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;

public final class WebhookSigner {

    private WebhookSigner() {}

    public static String signHeader(String secret, long epochSeconds, String payload) {
        String sig = hmacSha256Hex(secret, epochSeconds + "." + payload);
        return "t=" + epochSeconds + ",v1=" + sig;
    }

    public static boolean verify(String secret, long epochSeconds, String payload, String signatureHeader) {
        if (signatureHeader == null || secret == null) return false;
        String expected = signHeader(secret, epochSeconds, payload);
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                signatureHeader.getBytes(StandardCharsets.UTF_8)
        );
    }

    public static String hmacSha256Hex(String secret, String message) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(message.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("HMAC-SHA256 unavailable", e);
        }
    }
}
