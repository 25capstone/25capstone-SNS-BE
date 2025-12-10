// src/main/java/com/sns/backend/dto/chat/ChatDTO.java
package com.sns.backend.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.sns.backend.entity.ChatMessage;
import com.sns.backend.entity.ChatRoom;
import com.sns.backend.entity.User;
import lombok.*;

import java.time.LocalDateTime;
import java.util.List;

public class ChatDTO {

    // ====== Room ======
    @Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
    public static class CreateRoomRequest {
        private String type;          // "DM" | "GROUP"
        private String title;         // GROUP에서 사용
        private List<Long> memberIds; // 방에 참여시킬 사용자들(본인은 서버에서 자동 포함)
    }

    @Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
    public static class InviteRequest {
        private List<Long> memberIds;
    }

    @Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
    public static class RoomResponse {
        private Long roomId;
        private String type;          // "DM" | "GROUP"
        private String title;
        private LocalDateTime createdAt;

        public static RoomResponse from(ChatRoom r) {
            return RoomResponse.builder()
                    .roomId(r.getRoomId())
                    .type(r.getType().name())
                    .title(r.getTitle())
                    .createdAt(r.getCreatedAt())
                    .build();
        }
    }

    // ====== Message ======
    @Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
    public static class SendMessageRequest {
        private Long roomId;
        private String type;          // "TEXT"|"IMAGE"|"SYSTEM"
        private String content;
    }

    @Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
    @JsonInclude(JsonInclude.Include.NON_NULL) // null 필드는 응답에서 생략
    public static class MessageResponse {
        private Long messageId;
        private Long roomId;
        private Long senderId;

        // 표준 표시명(프론트는 이걸 쓰면 됨)
        private String displayName;

        // 하위 호환(프론트가 senderName을 읽는 경우 대비; 같은 값 복사)
        private String senderName;

        private String type;
        private String content;
        private LocalDateTime createdAt;

        public static MessageResponse from(ChatMessage m) {
            final User sender = m.getSender();
            final String dn = (sender == null) ? null : safeDisplayName(sender);

            return MessageResponse.builder()
                    .messageId(m.getMessageId())
                    .roomId(m.getRoom().getRoomId())
                    .senderId(sender != null ? sender.getUserId() : null)
                    .displayName(dn)
                    .senderName(dn) // 동일 값
                    .type(m.getType().name())
                    .content(m.getContent())
                    .createdAt(m.getCreatedAt())
                    .build();
        }

        // User에 displayName만 있다고 가정
        private static String safeDisplayName(User u) {
            final String v = u.getDisplayName();     // <-- 여기에만 의존
            return (v != null && !v.isBlank()) ? v : null;
        }
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class MemberResponse {
        private Long userId;
        private String displayName;
        private String username;     // 선택: 필요시 노출
        private String profileImage; // 선택: 필요시 노출
    }

    // ====== Leave (방 나가기 응답) ======
    @Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
    public static class LeaveResponse {
        private boolean left;            // 본인 멤버십 삭제 여부
        private boolean roomDeleted;     // 남은 멤버 0명 → 방/메시지 정리 여부
        private int remainingMembers;    // 남은 멤버 수

        public static LeaveResponse from(boolean left, boolean roomDeleted, int remaining) {
            return LeaveResponse.builder()
                    .left(left)
                    .roomDeleted(roomDeleted)
                    .remainingMembers(remaining)
                    .build();
        }
    }

    // ====== Share Feed (피드 링크를 채팅으로 공유) ======
    @Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
    public static class ShareFeedRequest {
        private Long feedId;                 // 공유할 피드 ID
        private List<Long> recipientUserIds; // 수신자 사용자 ID 목록(각각 DM 방으로 전송)
    }

    @Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
    public static class ShareResult {
        private Long recipientUserId; // 수신자
        private Long roomId;          // 메시지가 기록된 방 ID(DM)
        private Long messageId;       // 생성된 메시지 ID
    }

    @Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
    public static class ShareFeedResponse {
        private Long feedId;              // 공유된 피드 ID
        private List<ShareResult> results; // 수신자별 전송 결과
    }
}
