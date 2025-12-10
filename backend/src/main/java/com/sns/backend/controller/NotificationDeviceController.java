package com.sns.backend.controller;

import com.sns.backend.dto.RegisterTokenRequest;
import com.sns.backend.entity.FcmDeviceToken;
import com.sns.backend.entity.User;
import com.sns.backend.repository.FcmDeviceTokenRepository;
import com.sns.backend.repository.UserRepository;
import com.sns.backend.security.CustomUserDetails;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/notifications")
@RequiredArgsConstructor
public class NotificationDeviceController {

    private final FcmDeviceTokenRepository tokenRepo;
    private final UserRepository userRepository;

    @PostMapping("/devices")
    public ResponseEntity<?> register(
            @AuthenticationPrincipal CustomUserDetails principal,
            @Valid @RequestBody RegisterTokenRequest req
    ) {
        Long me = principal.getUserId(); // 표준 패턴: JWT → userId
        User user = userRepository.findById(me)
                .orElseThrow(() -> new IllegalArgumentException("사용자를 찾을 수 없습니다."));

        tokenRepo.findByToken(req.getToken()).ifPresentOrElse(t -> {
            t.setUser(user);
            t.setPlatform(req.getPlatform());
            t.setAppVersion(req.getAppVersion());
            tokenRepo.save(t);
        }, () -> tokenRepo.save(FcmDeviceToken.builder()
                .user(user)
                .token(req.getToken())
                .platform(req.getPlatform())
                .appVersion(req.getAppVersion())
                .build()));

        return ResponseEntity.ok().build();
    }

    @DeleteMapping("/devices/{token}")
    public ResponseEntity<?> unregister(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable String token
    ) {
        // (선택) 토큰 소유자 검증을 하려면 tokenRepo.findByToken(token) 후 t.getUser().getUserId() == me 체크
        tokenRepo.deleteByToken(token);
        return ResponseEntity.noContent().build();
    }
}