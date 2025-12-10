// controller/ProfileViewController.java
package com.sns.backend.controller;

import com.sns.backend.common.ApiResponse;
import com.sns.backend.dto.ProfileViewDTO;
import com.sns.backend.security.CustomUserDetails;
import com.sns.backend.service.ProfileViewService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.*;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

// controller/ProfileViewController.java
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/users")
public class ProfileViewController {

    private final ProfileViewService service;

    /** 인스타그램형 프로필(헤더+카운트+팔로우상태+피드 페이지) */
    @GetMapping("/{userId}/profile")
    public ResponseEntity<ApiResponse<ProfileViewDTO.ProfilePageResponse>> getProfile(
            @PathVariable Long userId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "12") int size,
            @RequestParam(defaultValue = "createdAt,desc") String sort,
            @AuthenticationPrincipal CustomUserDetails principal
    ) {
        Sort s = Sort.by(
                Sort.Order.by(sort.split(",")[0])
                        .with(sort.endsWith(",asc") ? Sort.Direction.ASC : Sort.Direction.DESC)
        );
        Pageable pageable = PageRequest.of(page, size, s);

        Long viewerId = (principal != null) ? principal.getUserId() : null;
        var resp = service.buildProfilePageByUserId(userId, viewerId, pageable);
        return ResponseEntity.ok(ApiResponse.success(resp, "ok", 200));
    }
}
