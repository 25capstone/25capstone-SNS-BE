package com.sns.backend.diag;

import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class JwtSecretProbe {
    private final Environment env;

    @PostConstruct
    void check() {
        // jwt.secret이 우선, 없으면 환경변수 JWT_SECRET 조회
        String v = env.getProperty("jwt.secret", env.getProperty("JWT_SECRET"));
        int len = v == null ? 0 : v.length();
        String head = v == null ? "null" : v.substring(0, Math.min(6, len));
        log.info("[JWT] resolved len={}, head={}*****", len, head);
        log.info("[profiles] {}", String.join(",", env.getActiveProfiles()));
    }
}
