package com.sns.backend.service;

import com.sns.backend.security.EmailVerificationTokenProvider;
import com.sns.backend.util.StatelessEmailCode;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class EmailVerificationStatelessService {

    @Value("${email.code.secret}")
    private String codeSecret;

    @Value("${email.code.ttl-minutes}")
    private int ttlMinutes;

    private final MailService mailService;
    private final EmailVerificationTokenProvider tokenProvider;

    public void sendCode(String email) {
        int step = ttlMinutes * 60;
        String code = StatelessEmailCode.generate(email, codeSecret, System.currentTimeMillis()/1000, step);
        mailService.sendVerificationCode(email, code);
    }

    /** 코드가 맞으면 가입용 verificationToken 발급 */
    public String verifyAndIssueToken(String email, String code) {
        int step = ttlMinutes * 60;
        boolean ok = StatelessEmailCode.verify(email, codeSecret, code, step);
        if (!ok) throw new IllegalArgumentException("인증코드가 유효하지 않습니다.");
        return tokenProvider.createToken(email);
    }

    /** 가입 시 토큰 유효성 확인 */
    public String getEmailFromToken(String token) {
        return tokenProvider.getEmailIfValid(token);
    }
}
