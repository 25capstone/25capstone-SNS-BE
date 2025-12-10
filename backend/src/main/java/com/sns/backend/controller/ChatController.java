// src/main/java/com/sns/backend/controller/ChatController.java
package com.sns.backend.controller;

import com.sns.backend.dto.ChatDTO;
import com.sns.backend.entity.ChatMessage;
import com.sns.backend.entity.ChatRoom;
import com.sns.backend.security.JwtProvider;
import com.sns.backend.service.ChatService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Comparator;
import java.util.List;

@RestController
@RequestMapping("/api/v1/chat")
@RequiredArgsConstructor
public class ChatController {

    private final ChatService chatService;
    private final JwtProvider jwtProvider;

    private Long currentUserId(String authorization) {
        if (authorization == null || authorization.isBlank()) {
            throw new IllegalArgumentException("Authorization 헤더가 비어있습니다.");
        }
        // 대소문자 무시, 앞뒤 공백, 다중 공백까지 안전 제거
        String token = authorization.replaceFirst("(?i)^\\s*Bearer\\s+", "").trim();
        if (token.isEmpty()) {
            throw new IllegalArgumentException("유효하지 않은 Authorization 헤더입니다.");
        }
        return jwtProvider.getUserIdFromToken(token);
    }

    // 방 생성
    @PostMapping("/rooms")
    public ResponseEntity<ChatDTO.RoomResponse> createRoom(
            @RequestHeader("Authorization") String authorization,
            @RequestBody ChatDTO.CreateRoomRequest req
    ) {
        Long me = currentUserId(authorization);
        ChatRoom room = chatService.createRoom(me, req.getType(), req.getTitle(), req.getMemberIds());
        return ResponseEntity.ok(ChatDTO.RoomResponse.from(room));
    }

    // 내가 속한 방 목록
    @GetMapping("/rooms")
    public ResponseEntity<List<ChatDTO.RoomResponse>> myRooms(
            @RequestHeader("Authorization") String authorization
    ) {
        Long me = currentUserId(authorization);
        List<ChatDTO.RoomResponse> list = chatService.myRooms(me).stream()
                .sorted(Comparator.comparing(ChatRoom::getCreatedAt).reversed())
                .map(ChatDTO.RoomResponse::from)
                .toList();
        return ResponseEntity.ok(list);
    }

    // 멤버 초대
    @PostMapping("/rooms/{roomId}/invite")
    public ResponseEntity<Boolean> invite(
            @RequestHeader("Authorization") String authorization,
            @PathVariable Long roomId,
            @RequestBody ChatDTO.InviteRequest req
    ) {
        currentUserId(authorization); // 권한 검증 포인트
        chatService.invite(roomId, req.getMemberIds());
        return ResponseEntity.ok(true);
    }

    // 메시지 히스토리 조회
    @GetMapping("/rooms/{roomId}/messages")
    public ResponseEntity<List<ChatDTO.MessageResponse>> history(
            @RequestHeader("Authorization") String authorization,
            @PathVariable Long roomId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size
    ) {
        currentUserId(authorization); // 토큰 검증
        List<ChatDTO.MessageResponse> list = chatService.history(roomId, page, size).stream()
                .sorted(Comparator.comparing(ChatMessage::getCreatedAt)) // 시간 오름차순
                .map(ChatDTO.MessageResponse::from)
                .toList();
        return ResponseEntity.ok(list);
    }

    // 방 나가기(DELETE). 남은 멤버가 0명이면 메시지/멤버십/방까지 정리.
    @DeleteMapping("/rooms/{roomId}")
    public ResponseEntity<ChatDTO.LeaveResponse> deleteOrLeave(
            @RequestHeader("Authorization") String authorization,
            @PathVariable Long roomId
    ) {
        Long me = currentUserId(authorization);
        var r = chatService.leaveroom(roomId, me);
        return ResponseEntity.ok(
                ChatDTO.LeaveResponse.from(
                        r.isLeft(), r.isRoomDeleted(), r.getRemainingMembers()
                )
        );
    }

    // ⛔️ 피드 공유 엔드포인트는 ChatShareController로 이관됨 (/api/v1/chat/share/feed)
}
