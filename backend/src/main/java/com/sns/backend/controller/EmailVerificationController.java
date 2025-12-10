package com.sns.backend.controller;

import com.sns.backend.common.ApiResponse;
import com.sns.backend.service.EmailVerificationStatelessService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/auth/email")
public class EmailVerificationController {

    private final EmailVerificationStatelessService svc;

    @Data static class SendReq { private String email; }
    @Data static class VerifyReq { private String email; private String code; }
    @Data static class TokenRes { private String verificationToken; }

    @PostMapping("/send-code")
    public ResponseEntity<ApiResponse<Void>> send(@RequestBody SendReq req) {
        svc.sendCode(req.getEmail());
        return ResponseEntity.ok(ApiResponse.success(null, "인증코드 전송", 200));
    }

    @PostMapping("/verify")
    public ResponseEntity<ApiResponse<TokenRes>> verify(@RequestBody VerifyReq req) {
        String token = svc.verifyAndIssueToken(req.getEmail(), req.getCode());
        TokenRes res = new TokenRes(); res.setVerificationToken(token);
        return ResponseEntity.ok(ApiResponse.success(res, "이메일 인증 완료", 200));
    }
}
