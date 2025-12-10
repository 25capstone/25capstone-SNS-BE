package com.sns.backend.security;

import io.jsonwebtoken.*;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import jakarta.annotation.PostConstruct;
import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.util.Date;

@Component
public class JwtProvider {

    @Value("${jwt.secret}") // 최소 32바이트 이상(HS256)
    private String secretKey;

    @Value("${jwt.expiration-in-ms}")           // access 토큰 만료(ms)
    private long accessExpirationInMs;

    @Value("${jwt.refresh-expiration-in-ms}")   // refresh 토큰 만료(ms)  예: 1209600000 (14일)
    private long refreshExpirationInMs;

    private Key key; // access/refresh 모두 같은 키를 사용 (간단 모드)

    private static final String CLAIM_USER_ID = "userId";
    private static final String CLAIM_TOKEN_TYPE = "tokenType";
    private static final String TYPE_ACCESS = "access";
    private static final String TYPE_REFRESH = "refresh";

    @PostConstruct
    public void init() {
        this.key = Keys.hmacShaKeyFor(secretKey.getBytes(StandardCharsets.UTF_8));
    }

    /* ===================== 생성 ===================== */

    // 액세스 토큰 생성
    public String createToken(String loginId, Long userId) {
        return buildToken(loginId, userId, accessExpirationInMs, TYPE_ACCESS);
    }

    // 리프레시 토큰 생성
    public String createRefreshToken(String loginId, Long userId) {
        return buildToken(loginId, userId, refreshExpirationInMs, TYPE_REFRESH);
    }

    private String buildToken(String loginId, Long userId, long ttlMs, String tokenType) {
        Date now = new Date();
        Date exp = new Date(now.getTime() + ttlMs);

        return Jwts.builder()
                .setSubject(loginId)                // sub = loginId
                .claim(CLAIM_USER_ID, userId)       // uid
                .claim(CLAIM_TOKEN_TYPE, tokenType) // "access" | "refresh"
                .setIssuedAt(now)
                .setExpiration(exp)
                .signWith(key, SignatureAlgorithm.HS256)
                .compact();
    }

    /* ===================== 파싱/검증 ===================== */

    private Claims getAllClaims(String token) {
        return Jwts.parserBuilder().setSigningKey(key).build()
                .parseClaimsJws(token).getBody();
    }

    // 공통 검증 (유효/서명/만료)
    public boolean validateToken(String token) {
        try {
            Jwts.parserBuilder().setSigningKey(key).build().parseClaimsJws(token);
            return true;
        } catch (JwtException | IllegalArgumentException e) {
            return false;
        }
    }

    public boolean validateAccess(String token) {
        if (!validateToken(token)) return false;
        // 토큰의 tokenType 클레임이 "access" 인지 확인
        return TYPE_ACCESS.equals(getAllClaims(token).get("tokenType", String.class));
    }

    public boolean validateRefresh(String token) {
        if (!validateToken(token)) return false;
        return TYPE_REFRESH.equals(getAllClaims(token).get(CLAIM_TOKEN_TYPE, String.class));
    }

    /* ===================== 추출 ===================== */

    public String getLoginIdFromToken(String token) {
        return getAllClaims(token).getSubject();
    }

    public Long getUserIdFromToken(String token) {
        Object val = getAllClaims(token).get(CLAIM_USER_ID);
        if (val instanceof Integer i) return i.longValue();
        if (val instanceof Long l) return l;
        if (val instanceof String s) return Long.valueOf(s);
        throw new IllegalArgumentException("Invalid userId claim type: " + (val == null ? "null" : val.getClass()));
    }

    /* ===================== 재발급 ===================== */

    // refresh 토큰으로 access 재발급
    public String reissueAccess(String refreshToken) {
        if (!validateRefresh(refreshToken)) {
            throw new JwtException("Invalid refresh token");
        }
        String loginId = getLoginIdFromToken(refreshToken);
        Long userId = getUserIdFromToken(refreshToken);
        return createToken(loginId, userId);
    }


}
