// src/main/java/com/sns/backend/service/ChatShareService.java
package com.sns.backend.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sns.backend.dto.ChatDTO;
import com.sns.backend.entity.ChatMessage;
import com.sns.backend.entity.ChatRoom;
import com.sns.backend.entity.Feed;
import com.sns.backend.repository.FeedRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
@RequiredArgsConstructor
public class ChatShareService {

    private final ChatService chatService;            // DM 보장/메시지 전송 재사용
    private final FeedRepository feedRepository;
    private final ObjectMapper om = new ObjectMapper();

    private String buildFeedLinkPayload(Feed feed) {
        // FEED_LINK:: 뒤에 JSON을 붙입니다. (프론트에서 파싱하여 카드 렌더링)
        Map<String,Object> m = new LinkedHashMap<>();
        m.put("kind", "FEED_LINK");
        m.put("feedId", feed.getFeedId());
        m.put("title", Optional.ofNullable(feed.getTitle()).orElse(""));
        m.put("thumbnailUrl",
                (feed.getImages() != null && !feed.getImages().isEmpty())
                        ? feed.getImages().get(0).getImageUrl()
                        : null);
        m.put("authorId", (feed.getUser() != null) ? feed.getUser().getUserId() : null);
        try {
            return "FEED_LINK::" + om.writeValueAsString(m);
        } catch (JsonProcessingException e) {
            // fallback: 일반 텍스트
            return "[피드 공유] " + Optional.ofNullable(feed.getTitle()).orElse("") +
                    " (feedId=" + feed.getFeedId() + ")";
        }
    }

    @Transactional
    public ChatDTO.ShareFeedResponse shareFeedToRecipients(Long senderId, Long feedId, List<Long> recipientIds) {
        if (recipientIds == null || recipientIds.isEmpty()) {
            throw new IllegalArgumentException("수신자 목록이 비어 있습니다.");
        }

        Feed feed = feedRepository.findById(feedId)
                .orElseThrow(() -> new IllegalArgumentException("Feed not found: " + feedId));

        String content = buildFeedLinkPayload(feed);
        List<ChatDTO.ShareResult> results = new ArrayList<>();

        // 중복/널 제거
        for (Long recipientId : new LinkedHashSet<>(recipientIds)) {
            if (recipientId == null) continue;

            // ✅ ChatService의 메서드 시그니처에 맞춰 호출
            ChatRoom room = chatService.ensureDmRoom(senderId, recipientId);
            ChatMessage msg = chatService.saveMessage(senderId, room.getRoomId(), "TEXT", content);

            results.add(new ChatDTO.ShareResult(recipientId, room.getRoomId(), msg.getMessageId()));
        }

        return new ChatDTO.ShareFeedResponse(feedId, results);
    }
}
