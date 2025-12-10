// src/main/java/com/sns/backend/controller/ChatShareController.java
package com.sns.backend.controller;

import com.sns.backend.dto.ChatDTO;
import com.sns.backend.security.JwtProvider;
import com.sns.backend.service.ChatShareService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/chat/share")
@RequiredArgsConstructor
public class ChatShareController {

    private final ChatShareService chatShareService;
    private final JwtProvider jwtProvider;

    private Long currentUserId(String authorization) {
        if (authorization == null || authorization.isBlank()) {
            throw new IllegalArgumentException("Authorization 헤더가 비어있습니다.");
        }
        String token = authorization.replaceFirst("(?i)^\\s*Bearer\\s+", "").trim();
        if (token.isEmpty()) {
            throw new IllegalArgumentException("유효하지 않은 Authorization 헤더입니다.");
        }
        return jwtProvider.getUserIdFromToken(token);
    }

    /**
     * 피드를 여러 사용자에게 공유하여, 대상별로
     * - 기존 DM 방이 있으면 해당 방에 메시지 발송
     * - 없으면 DM 방 생성 후 메시지 발송
     * 의 결과를 묶어서 반환합니다.
     *
     * 요청: { feedId, recipientUserIds[] }
     * 응답: { feedId, results: [{recipientUserId, roomId, messageId}, ...] }
     */
    @PostMapping("/feed")
    public ResponseEntity<ChatDTO.ShareFeedResponse> shareFeed(
            @RequestHeader("Authorization") String authorization,
            @RequestBody ChatDTO.ShareFeedRequest req
    ) {
        Long senderId = currentUserId(authorization);

        if (req.getFeedId() == null) {
            return ResponseEntity.badRequest().build();
        }
        if (req.getRecipientUserIds() == null || req.getRecipientUserIds().isEmpty()) {
            return ResponseEntity.badRequest().build();
        }

        ChatDTO.ShareFeedResponse res = chatShareService.shareFeedToRecipients(
                senderId, req.getFeedId(), req.getRecipientUserIds()
        );
        return ResponseEntity.ok(res);
    }
}
