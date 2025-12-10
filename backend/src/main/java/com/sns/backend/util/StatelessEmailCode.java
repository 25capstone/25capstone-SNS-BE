package com.sns.backend.util;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

public class StatelessEmailCode {

    // 6자리 코드
    public static String generate(String email, String secret, long epochSeconds, int stepSeconds) {
        long counter = epochSeconds / stepSeconds; // 현재 타임슬롯
        byte[] key = secret.getBytes(StandardCharsets.UTF_8);
        String data = email.toLowerCase() + ":" + counter;

        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            byte[] h = mac.doFinal(data.getBytes(StandardCharsets.UTF_8));

            // dynamic truncation (간단화)
            int offset = h[h.length - 1] & 0x0F;
            int bin = ((h[offset] & 0x7f) << 24) |
                    ((h[offset+1] & 0xff) << 16) |
                    ((h[offset+2] & 0xff) << 8)  |
                    (h[offset+3] & 0xff);

            int code = bin % 1_000_000; // 6 digits
            return String.format("%06d", code);
        } catch (Exception e) {
            throw new IllegalStateException("HMAC error", e);
        }
    }

    /** 현재/이전 슬롯까지 허용(시간 드리프트 보정) */
    public static boolean verify(String email, String secret, String inputCode, int stepSeconds) {
        long now = Instant.now().getEpochSecond();
        String c1 = generate(email, secret, now, stepSeconds);
        if (c1.equals(inputCode)) return true;

        // 바로 이전 슬롯 허용 (예: 10분 스텝이면 최대 ~20분)
        String c0 = generate(email, secret, now - stepSeconds, stepSeconds);
        return c0.equals(inputCode);
    }
}
