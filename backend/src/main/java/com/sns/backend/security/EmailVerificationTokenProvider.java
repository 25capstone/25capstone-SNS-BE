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
public class EmailVerificationTokenProvider {

    @Value("${verification.token.secret}")
    private String secret;

    @Value("${verification.token.ttl-minutes}")
    private long ttlMinutes;

    private Key key;

    @PostConstruct
    void init() {
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }

    public String createToken(String email) {
        Date now = new Date();
        Date exp = new Date(now.getTime() + ttlMinutes * 60_000);
        return Jwts.builder()
                .setSubject("email-verification")
                .claim("email", email.toLowerCase())
                .setIssuedAt(now)
                .setExpiration(exp)
                .signWith(key, SignatureAlgorithm.HS256)
                .compact();
    }

    public String getEmailIfValid(String token) {
        Claims c = Jwts.parserBuilder().setSigningKey(key).build()
                .parseClaimsJws(token).getBody();
        return c.get("email", String.class);
    }
}
