package com.sns.backend.controller;

import com.sns.backend.common.ApiResponse;
import com.sns.backend.dto.UserDTO;
import com.sns.backend.security.CustomUserDetails;
import com.sns.backend.service.AuthService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/users")
public class UserController {

    private final AuthService userService;

    /** 닉네임(=displayName) LIKE 검색 (현재 정책상 인증 필요) */
    @PreAuthorize("isAuthenticated()")
    @GetMapping("/search")
    public ResponseEntity<ApiResponse<Page<UserDTO.SearchItem>>> searchByNickname(
            @RequestParam("nickname") String nickname,
            Pageable pageable,
            @AuthenticationPrincipal CustomUserDetails principal
    ) {
        Page<UserDTO.SearchItem> page = userService.searchByNickname(nickname, pageable);
        return ResponseEntity.ok(ApiResponse.success(page, "닉네임 검색 성공", 200));
    }
}
