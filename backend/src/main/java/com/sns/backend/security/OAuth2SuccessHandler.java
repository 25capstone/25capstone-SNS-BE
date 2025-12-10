package com.sns.backend.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.Duration;

@Component
public class OAuth2SuccessHandler implements AuthenticationSuccessHandler {

    private final JwtProvider jwtProvider;

    @Value("${app.front-url}")     // 예: https://app.example.com  또는 http://localhost:5173
    private String frontUrl;

    public OAuth2SuccessHandler(JwtProvider jwtProvider) {
        this.jwtProvider = jwtProvider;
    }

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request,
                                        HttpServletResponse response,
                                        Authentication authentication) throws IOException {
        CustomOAuth2User oAuth2User = (CustomOAuth2User) authentication.getPrincipal();

        // 1) refresh 토큰 발급 (access는 /auth/refresh에서 재발급)
        String refresh = jwtProvider.createRefreshToken(
                oAuth2User.getUser().getLoginId(),
                oAuth2User.getUser().getUserId()
        );

        // 2) HttpOnly 쿠키로 내려주기 (크로스 도메인이면 SameSite=None; Secure 필수)
        ResponseCookie cookie = ResponseCookie.from("refresh", refresh)
                .httpOnly(true)
                .secure(true)          // 로컬 http 개발이면 임시로 false 가능
                .sameSite("None")      // 크로스 도메인 쿠키용
                .path("/")
                .maxAge(Duration.ofDays(14))
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());

        // 3) 프론트 콜백 라우트로 리다이렉트
        response.sendRedirect(frontUrl + "/oauth/callback");
    }
}
