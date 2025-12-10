package com.sns.backend.controller;

import com.sns.backend.common.ApiResponse;
import com.sns.backend.dto.ChatDTO;
import com.sns.backend.security.JwtProvider;
import com.sns.backend.service.ChatMemberService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/chat")
@RequiredArgsConstructor
public class ChatMemberController {

    private final ChatMemberService chatMemberService;
    private final JwtProvider jwtProvider;

    private Long currentUserId(String authorization) {
        if (authorization == null) return null;
        String token = authorization.replace("Bearer ", "").trim();
        try {
            return jwtProvider.getUserIdFromToken(token);
        } catch (Exception e) {
            return null;
        }
    }

    /** 고정 경로: GET /api/v1/chat/rooms/{roomId}/members */
    @GetMapping("/rooms/{roomId}/members")
    public ResponseEntity<ApiResponse<List<ChatDTO.MemberResponse>>> listMembers(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable Long roomId
    ) {
        Long me = currentUserId(authorization);
        List<ChatDTO.MemberResponse> members = chatMemberService.listMembers(roomId, me);
        return ResponseEntity.ok(
                ApiResponse.success(members, "멤버 조회 성공", 200)
        );
    }
}
