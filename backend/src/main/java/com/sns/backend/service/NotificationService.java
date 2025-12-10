package com.sns.backend.service;

import com.sns.backend.entity.FcmDeviceToken;
import com.sns.backend.repository.FcmDeviceTokenRepository;
import com.sns.backend.repository.FollowRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

/**
 * 도메인 이벤트 → FCM 발송을 담당하는 서비스
 * - 팔로우 요청, 새 피드, 좋아요, 댓글, (옵션) 채팅
 * - 토큰 조회는 FcmDeviceTokenRepository, 발송은 FcmService 사용
 */
@Service
@RequiredArgsConstructor
public class NotificationService {

    private final FcmService fcmService;
    private final FcmDeviceTokenRepository tokenRepo;
    private final FollowRepository followRepository;

    /* ======================== Public API ======================== */

    /** A. 팔로우 요청: targetId 1명에게 */
    public void notifyFollowRequest(Long requesterId, String requesterName,
                                    Long requestId, Long targetId) {
        if (same(requesterId, targetId)) return;
        var tokens = tokensOfUserIds(List.of(targetId));
        fcmService.sendToTokens(tokens,
                "새 팔로우 요청",
                requesterName + "님이 팔로우를 요청했습니다.",
                mapOf(
                        "type","FOLLOW_REQUEST",
                        "requestId", requestId,
                        "requesterId", requesterId,
                        "requesterName", requesterName
                )
        );
    }

    /** B. 팔로우 요청 수락: 요청 보낸 사람(requester)에게 통지 */
    public void notifyFollowAccepted(Long approverId, String approverName,
                                     Long requesterId, Long requestId, Long followId) {
        if (same(approverId, requesterId)) return; // 자기 자신 보호
        var tokens = tokensOfUserIds(List.of(requesterId));

        fcmService.sendToTokens(tokens,
                "팔로우 요청이 수락되었습니다",
                approverName + "님이 회원님의 팔로우 요청을 수락했습니다.",
                mapOf(
                        "type", "FOLLOW_ACCEPTED",   // ← Flutter에서 라우팅 분기 키
                        "requestId", requestId,
                        "followId",  followId,       // 수락으로 생성된 Follow PK (있다면)
                        "approverId", approverId,
                        "approverName", approverName
                )
        );
    }

    /** C. 새 피드: 작성자를 '팔로우하는 사람들'(followers)에게 팬아웃 */
    public void notifyFeedPublished(Long authorId, String authorName, Long feedId) {
        // 🔎 followers = 나를 팔로우하는 사용자들
        List<Long> followerIds = followRepository.findFollowerUserIdsByFollowedId(authorId);
        followerIds.removeIf(id -> same(id, authorId)); // 안전차단(자기 자신 제외)
        var tokens = tokensOfUserIds(followerIds);
        fcmService.sendToTokens(tokens,
                "새 피드",
                authorName + "님이 새 이야기를 올렸습니다.",
                mapOf(
                        "type","FEED",
                        "feedId", feedId,
                        "authorId", authorId,
                        "authorName", authorName
                )
        );
    }

    /** D. 좋아요: 피드 소유자 1명에게 (본인 좋아요는 제외) */
    public void notifyFeedLiked(Long feedOwnerId, Long likerId, String likerName,
                                Long likeId, Long feedId) {
        if (same(feedOwnerId, likerId)) return;
        var tokens = tokensOfUserIds(List.of(feedOwnerId));
        fcmService.sendToTokens(tokens,
                "새 좋아요",
                likerName + "님이 회원님 피드를 좋아합니다.",
                mapOf(
                        "type","LIKE",
                        "likeId", likeId,
                        "feedId", feedId,
                        "actorId", likerId,
                        "actorName", likerName
                )
        );
    }

    /** E. 댓글: 피드 소유자 1명에게 (본인 댓글은 제외) */
    public void notifyCommentAdded(Long feedOwnerId, Long commenterId, String commenterName,
                                   Long commentId, Long feedId, String commentText) {
        if (same(feedOwnerId, commenterId)) return;
        var tokens = tokensOfUserIds(List.of(feedOwnerId));
        fcmService.sendToTokens(tokens,
                "새 댓글",
                commenterName + "님이 댓글을 남겼습니다.",
                mapOf(
                        "type","COMMENT",
                        "commentId", commentId,
                        "feedId", feedId,
                        "actorId", commenterId,
                        "actorName", commenterName,
                        "commentText", safeSnippet(commentText, 120) // ★ 추가
                )
        );
    }

    /**
     * F. 채팅: 방 멤버 ID들을 이미 가지고 있는 경우(예: 서비스단에서 조회) → 보낸 사람 제외 후 팬아웃
     *  - 멤버 조회를 여기서 하고 싶으시면 ChatMembershipRepository 주입 후 오버로드를 하나 더 만드시면 됩니다.
     */
    public void notifyChatMessageByMemberIds(Collection<Long> memberUserIds,
                                             Long senderId, String roomTitle,
                                             Long roomId, Long messageId, String messageText, String senderName) {
        var targets = memberUserIds.stream().filter(id -> !same(id, senderId)).distinct().toList();
        var tokens = tokensOfUserIds(targets);
        fcmService.sendToTokens(tokens,
                "새 메시지",
                roomTitle + "에 새 메시지가 왔습니다.",
                mapOf(
                        "type","CHAT",
                        "roomId", roomId,
                        "messageId", messageId,
                        "messageText", safeSnippet(messageText, 120), // ★ 추가
                        "senderName", senderName                       // ★ 추가
                )
        );
    }

    /* ======================== Helpers ======================== */

    private boolean same(Long a, Long b) {
        return Objects.equals(a, b);
    }

    /** userId 집합 → 토큰 중복 제거 목록 */
    private List<String> tokensOfUserIds(Collection<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) return List.of();
        return tokenRepo.findByUser_UserIdIn(userIds.stream().distinct().toList())
                .stream()
                .map(FcmDeviceToken::getToken)
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());
    }

    /** 가독성 좋은 key-value 맵 빌더 */
    private Map<String, String> mapOf(Object... kv) {
        Map<String, String> m = new HashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            if (kv[i] == null || kv[i + 1] == null) continue;
            m.put(String.valueOf(kv[i]), String.valueOf(kv[i + 1]));
        }
        return m;
    }

    private String safeSnippet(String s, int max) {
        if (s == null) return "";
        s = s.strip();
        return s.length() <= max ? s : s.substring(0, Math.max(0, max - 1)) + "…";
    }
}
