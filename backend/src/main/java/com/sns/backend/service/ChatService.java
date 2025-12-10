// src/main/java/com/sns/backend/service/ChatService.java
package com.sns.backend.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sns.backend.entity.ChatMembership;
import com.sns.backend.entity.ChatMessage;
import com.sns.backend.entity.ChatRoom;
import com.sns.backend.entity.Feed;
import com.sns.backend.entity.User;
import com.sns.backend.repository.ChatMembershipRepository;
import com.sns.backend.repository.ChatMessageRepository;
import com.sns.backend.repository.ChatRoomRepository;
import com.sns.backend.repository.FeedRepository;
import com.sns.backend.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static com.sns.backend.util.TxUtils.afterCommit;

@Service
@RequiredArgsConstructor
public class ChatService {

    private final NotificationService notificationService;
    private final ChatRoomRepository chatRoomRepository;
    private final ChatMembershipRepository membershipRepository;
    private final ChatMessageRepository messageRepository;
    private final UserRepository userRepository;

    // ===== 추가 의존성 (기존 로직 영향 없음) =====
    private final FeedRepository feedRepository;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private static final String FEED_LINK_PREFIX = "FEED_LINK::";

    /**
     * 방 생성
     * - GROUP: creator + memberIds 전체 참여
     * - DM   : creator + partner(정확히 1명) 참여
     *
     * 최소 변경 보강:
     *  1) type 가드 및 대소문자 정규화
     *  2) 멤버셋 확정 후, 모든 사용자 존재 여부 사전 검증(내부 500 방지 → 400)
     *  3) 이미 로드한 사용자 컬렉션 재사용(불필요한 orElseThrow 제거)
     */
    @Transactional
    public ChatRoom createRoom(Long creatorId, String type, String title, List<Long> memberIds) {
        // 0-0) type 가드 + 정규화
        if (type == null) {
            throw new IllegalArgumentException("type은 DM 또는 GROUP 이어야 합니다.");
        }
        ChatRoom.RoomType roomType = ChatRoom.RoomType.valueOf(type.trim().toUpperCase());

        // 0) 멤버셋 정규화 (중복/널 제거 + 생성자 포함)
        HashSet<Long> set = new HashSet<>();
        if (memberIds != null) {
            for (Long id : memberIds) {
                if (id != null) set.add(id);
            }
        }
        set.add(creatorId);

        // DM 규칙: 파트너 1명 필수(= creator 제외 1명)
        if (roomType == ChatRoom.RoomType.DM) {
            set.removeIf(Objects::isNull);
            set.remove(creatorId);
            if (set.size() != 1) {
                throw new IllegalArgumentException("DM 방은 상대방 1명이 필요합니다.");
            }
            Long partnerId = set.iterator().next();
            set.clear();
            set.add(creatorId);
            set.add(partnerId);
        } else {
            // GROUP도 최소 2명 보장
            if (set.size() < 2) {
                throw new IllegalArgumentException("채팅방은 최소 2명이어야 합니다.");
            }
        }

        // ✅ 모든 사용자 존재 여부 사전 검증 — 잘못된 userId로 인한 내부 예외(500) 방지
        List<Long> idsToCheck = new ArrayList<>(set);
        List<User> existingUsers = userRepository.findAllById(idsToCheck);
        if (existingUsers.size() != idsToCheck.size()) {
            throw new IllegalArgumentException("존재하지 않는 사용자가 포함되어 있습니다.");
        }

        // 1) 같은 멤버셋 + 타입 동일한 방 재사용(교집합 기반)
        //    - 첫 사용자 기준 후보 수집 → 나머지 사용자들과 교집합 → 후보들 중 "타입 동일 + 멤버셋 정확 일치" 검사
        List<Long> memberList = new ArrayList<>(set);

        // 1-1) 첫 사용자 기준 후보 방 (이미 로드한 사용자 컬렉션 재사용)
        User firstUser = existingUsers.stream()
                .filter(u -> u.getUserId().equals(memberList.get(0)))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("존재하지 않는 사용자입니다."));

        List<ChatRoom> intersection = new ArrayList<>(
                membershipRepository.findByUser(firstUser).stream()
                        .map(ChatMembership::getRoom)
                        .toList()
        );

        // 1-2) 나머지 사용자들과 교집합 (roomId 비교로 안전하게 유지)
        for (int i = 1; i < memberList.size() && !intersection.isEmpty(); i++) {
            final Long uid = memberList.get(i);
            User u = existingUsers.stream()
                    .filter(x -> x.getUserId().equals(uid))
                    .findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("존재하지 않는 사용자입니다."));

            List<Long> roomIdsOfU = membershipRepository.findByUser(u).stream()
                    .map(ChatMembership::getRoom)
                    .map(ChatRoom::getRoomId) // ✅ ChatRoom PK: roomId
                    .toList();

            intersection.removeIf(r -> !roomIdsOfU.contains(r.getRoomId()));
        }

        // 1-3) 후보들 중 타입/멤버셋 정확 일치 검사
        for (ChatRoom candidate : intersection) {
            if (candidate.getType() != roomType) continue;

            var membersInRoom = membershipRepository.findByRoom(candidate).stream()
                    .map(m -> m.getUser().getUserId()) // ✅ User PK: userId
                    .collect(java.util.stream.Collectors.toSet());

            if (membersInRoom.size() == set.size() && membersInRoom.containsAll(set)) {
                // ✅ 정확히 같은 멤버셋 방 발견 → 재사용
                return candidate;
            }
        }

        // 2) 기존 방이 없으면 새로 생성
        ChatRoom room = ChatRoom.builder()
                .type(roomType)
                .title(roomType == ChatRoom.RoomType.GROUP ? title : null)
                .build();
        room = chatRoomRepository.save(room);

        // 3) 멤버십 저장 (존재하지 않을 때만 생성) — 이미 로드한 사용자 재사용
        List<ChatMembership> toSave = new ArrayList<>();
        for (Long uid : set) {
            User u = existingUsers.stream()
                    .filter(x -> x.getUserId().equals(uid))
                    .findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("존재하지 않는 사용자입니다."));

            var existing = membershipRepository.findByRoomAndUser(room, u);
            if (existing.isEmpty()) {
                ChatMembership m = new ChatMembership();
                m.setRoom(room);
                m.setUser(u);
                toSave.add(m);
            }
        }
        if (!toSave.isEmpty()) {
            membershipRepository.saveAll(toSave);
        }

        return room;
    }

    /**
     * 내가 속한 방 목록
     */
    @Transactional(readOnly = true)
    public List<ChatRoom> myRooms(Long userId) {
        User me = userRepository.findById(userId).orElseThrow();
        return membershipRepository.findByUser(me).stream()
                .map(ChatMembership::getRoom)
                .toList();
    }

    /**
     * 멤버 초대
     * - null/빈 리스트 가드
     * - 이미 멤버면 건너뜀
     */
    @Transactional
    public void invite(Long roomId, List<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) return;

        ChatRoom room = chatRoomRepository.findById(roomId).orElseThrow();

        for (Long uid : new HashSet<>(userIds)) {
            if (uid == null) continue;
            User u = userRepository.findById(uid).orElseThrow();

            var existing = membershipRepository.findByRoomAndUser(room, u);
            if (existing.isEmpty()) {
                ChatMembership m = new ChatMembership();
                m.setRoom(room);
                m.setUser(u);
                membershipRepository.save(m);
            }
        }
    }

    /**
     * 메시지 저장
     * - 보낸 사람이 방 멤버인지 확인
     */
    @Transactional
    public ChatMessage saveMessage(Long senderId, Long roomId, String type, String content) {
        ChatRoom room = chatRoomRepository.findById(roomId).orElseThrow();
        User sender = userRepository.findById(senderId).orElseThrow();

        // 멤버인지 확인 (아니면 예외)
        membershipRepository.findByRoomAndUser(room, sender).orElseThrow();

        ChatMessage msg = ChatMessage.builder()
                .room(room)
                .sender(sender)
                .type(ChatMessage.MessageType.valueOf(type))
                .content(content)
                .build();

        ChatMessage saved = messageRepository.save(msg);

        // ✅ 커밋 후: 방 멤버(본인 제외)에게 FCM 푸시
        afterCommit(() -> {
            List<Long> memberIds = membershipRepository.findUserIdsByRoomId(roomId);
            notificationService.notifyChatMessageByMemberIds(
                    memberIds, senderId, resolveRoomTitle(room), roomId, saved.getMessageId(), saved.getContent(), sender.getDisplayName()
            );
        });

        return saved;
    }

    /**
     * 메시지 히스토리 (최신 우선 → 컨트롤러에서 오름차순 정렬하여 반환)
     */
    @Transactional(readOnly = true)
    public List<ChatMessage> history(Long roomId, int page, int size) {
        ChatRoom room = chatRoomRepository.findById(roomId).orElseThrow();
        return messageRepository
                .findByRoomOrderByCreatedAtDesc(room, PageRequest.of(page, size))
                .getContent();
    }

    // ─────────────────────────────────────────────────────────────────────
    // ✅ 방 나가기 서비스 로직 (메서드명: leaveroom) — 기존 그대로
    // ─────────────────────────────────────────────────────────────────────
    @Transactional
    public LeaveResult leaveroom(Long roomId, Long userId) {
        ChatRoom room = chatRoomRepository.findById(roomId)
                .orElseThrow(() -> new IllegalArgumentException("채팅방을 찾을 수 없습니다."));

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("사용자를 찾을 수 없습니다."));

        boolean left = membershipRepository.findByRoomAndUser(room, user)
                .map(m -> { membershipRepository.delete(m); return true; })
                .orElse(false);

        int remaining = membershipRepository.findByRoom(room).size();

        boolean roomDeleted = false;
        if (remaining == 0) {
            messageRepository.deleteByRoom(room);
            membershipRepository.deleteByRoom(room);
            chatRoomRepository.delete(room);
            roomDeleted = true;
        }

        return new LeaveResult(left, roomDeleted, remaining);
    }

    private String resolveRoomTitle(ChatRoom room) {
        return (room.getType() == ChatRoom.RoomType.GROUP)
                ? room.getTitle()
                : "대화";
    }

    @lombok.Getter
    @lombok.AllArgsConstructor
    public static class LeaveResult {
        private final boolean left;
        private final boolean roomDeleted;
        private final int remainingMembers;
    }

    // ─────────────────────────────────────────────────────────────────────
    // ⬇⬇⬇ 여기부터 "피드 공유 → DM 전송" 신규 메서드 (기존 로직 변경 없음) ⬇⬇⬇
    // ─────────────────────────────────────────────────────────────────────

    /**
     * DM 방 보장 (기존 createRoom 재사용)
     */
    @Transactional
    public ChatRoom ensureDmRoom(Long creatorId, Long partnerUserId) {
        // createRoom이 동일 멤버셋/타입 방을 재사용하므로 그대로 호출
        return createRoom(creatorId, "DM", null, List.of(partnerUserId));
    }

    /**
     * 피드 링크를 한 명에게 DM으로 전송
     * - FEED_LINK::<json> 규약의 TEXT 메시지를 생성
     * - Notification은 saveMessage 내부 afterCommit 훅으로 처리
     */
    @Transactional
    public ChatMessage sendFeedLink(Long senderId, Long recipientUserId, Long feedId) {
        Feed feed = feedRepository.findById(feedId)
                .orElseThrow(() -> new IllegalArgumentException("피드를 찾을 수 없습니다: " + feedId));

        String content = buildFeedLinkPayload(feed);

        ChatRoom room = ensureDmRoom(senderId, recipientUserId);
        return saveMessage(senderId, room.getRoomId(), "TEXT", content);
    }

    /**
     * 피드 링크를 다수 수신자에게 각각 DM으로 전송
     * - 각 수신자별로 DM 방을 보장하고 메시지를 보냅니다.
     * - 실패 시 예외 전파(트랜잭션 롤백) — 컨트롤러에서 한/전체 정책 선택 가능
     */
    @Transactional
    public List<SendResult> sendFeedLinkToMany(Long senderId, Long feedId, List<Long> recipientUserIds) {
        if (recipientUserIds == null || recipientUserIds.isEmpty()) {
            throw new IllegalArgumentException("수신자 목록이 비어 있습니다.");
        }
        Feed feed = feedRepository.findById(feedId)
                .orElseThrow(() -> new IllegalArgumentException("피드를 찾을 수 없습니다: " + feedId));

        String content = buildFeedLinkPayload(feed);

        List<SendResult> results = new ArrayList<>();
        for (Long recipientId : new HashSet<>(recipientUserIds)) { // 중복 방지
            if (recipientId == null) continue;
            ChatRoom room = ensureDmRoom(senderId, recipientId);
            ChatMessage msg = saveMessage(senderId, room.getRoomId(), "TEXT", content);
            results.add(new SendResult(recipientId, room.getRoomId(), msg.getMessageId()));
        }
        return results;
    }

    /**
     * FEED_LINK::<json> 페이로드 생성
     * - 프론트에서 prefix 확인 후 JSON 파싱 → 카드 렌더링
     * - thumbnailUrl은 첫 번째 이미지가 있으면 사용, 없으면 null
     */
    private String buildFeedLinkPayload(Feed feed) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("kind", "FEED_LINK");
        m.put("feedId", feed.getFeedId());
        m.put("title", feed.getTitle() == null ? "" : feed.getTitle());
        m.put("thumbnailUrl",
                (feed.getImages() != null && !feed.getImages().isEmpty())
                        ? feed.getImages().get(0).getImageUrl()
                        : null);
        m.put("authorId", feed.getUser() != null ? feed.getUser().getUserId() : null);

        try {
            return FEED_LINK_PREFIX + objectMapper.writeValueAsString(m);
        } catch (JsonProcessingException e) {
            // 실패 시 텍스트 폴백 (카드 렌더링 대신 일반 텍스트)
            return "[피드 공유] " + m.get("title") + " (feedId=" + m.get("feedId") + ")";
        }
    }

    @lombok.Getter
    @lombok.AllArgsConstructor
    public static class SendResult {
        private final Long recipientUserId;
        private final Long roomId;
        private final Long messageId;
    }
}
