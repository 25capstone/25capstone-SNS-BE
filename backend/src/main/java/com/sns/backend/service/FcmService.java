package com.sns.backend.service;

import com.google.firebase.messaging.*;
import com.sns.backend.repository.FcmDeviceTokenRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Firebase Admin SDK 기반 FCM 발송 서비스
 * - 단일 토큰 / 다중 토큰(500개 청크) / 토픽 전송
 * - userId 목록으로 토큰 조회 후 발송
 * - 배치 실패(UNREGISTERED 등) 시 토큰 자동 정리
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FcmService {

    private final FcmDeviceTokenRepository tokenRepo;

    // ✅ Config(FirebaseAdminConfig)에서 생성된 Bean을 주입받습니다.
    private final FirebaseMessaging messaging;

    /* ===================== Public APIs ===================== */

    /** 단일 토큰 전송 */
    public String sendToToken(String token, String title, String body, Map<String, String> data) {
        if (token == null || token.isBlank()) return null;

        Message.Builder mb = Message.builder()
                .setToken(token)
                .setNotification(Notification.builder()
                        .setTitle(nullSafe(title))
                        .setBody(nullSafe(body))
                        .build())
                .putAllData(safeData(data))
                .setAndroidConfig(AndroidConfig.builder()
                        .setPriority(AndroidConfig.Priority.HIGH)
                        .build())
                .setApnsConfig(ApnsConfig.builder()
                        .setAps(Aps.builder().setContentAvailable(true).build())
                        .build());

        try {
            String msgId = messaging.send(mb.build());
            if (log.isDebugEnabled()) log.debug("[FCM] sent token={} id={}", mask(token), msgId);
            return msgId;
        } catch (Exception e) {
            log.warn("[FCM] send fail token={} err={}", mask(token), e.toString());
            // 필요시: 특정 코드(UNREGISTERED 등)면 tokenRepo.deleteByToken(token) 수행
            return null;
        }
    }

    /** 다중 토큰 전송 (자동 500개 청크) */
    public void sendToTokens(List<String> tokens, String title, String body, Map<String, String> data) {
        List<String> list = distinctNonBlank(tokens);
        if (list.isEmpty()) return;

        for (int i = 0; i < list.size(); i += 500) {
            int end = Math.min(i + 500, list.size());
            List<String> batch = list.subList(i, end);
            sendMulticastBatch(batch, title, body, data);
        }
    }

    /** userId 목록에게 전송 (토큰 조회 포함) */
    public void sendToUserIds(Collection<Long> userIds, String title, String body, Map<String, String> data) {
        if (userIds == null || userIds.isEmpty()) return;
        List<String> tokens = tokenRepo.findByUser_UserIdIn(userIds.stream().distinct().toList())
                .stream().map(t -> t.getToken()).distinct().toList();
        sendToTokens(tokens, title, body, data);
    }

    /** 단일 userId에게 전송 */
    public void sendToUserId(Long userId, String title, String body, Map<String, String> data) {
        if (userId == null) return;
        List<String> tokens = tokenRepo.findByUser(userIdToEntityProxy(userId))
                .stream().map(t -> t.getToken()).distinct().toList();
        sendToTokens(tokens, title, body, data);
    }

    /** 토픽 전송 (예: chat_room_{roomId}) */
    public String sendToTopic(String topic, String title, String body, Map<String, String> data) {
        if (topic == null || topic.isBlank()) return null;

        Message message = Message.builder()
                .setTopic(topic)
                .setNotification(Notification.builder()
                        .setTitle(nullSafe(title))
                        .setBody(nullSafe(body))
                        .build())
                .putAllData(safeData(data))
                .build();
        try {
            String msgId = messaging.send(message);
            if (log.isDebugEnabled()) log.debug("[FCM] sent topic={} id={}", topic, msgId);
            return msgId;
        } catch (Exception e) {
            log.error("[FCM] topic send fail topic={} err={}", topic, e.toString());
            return null;
        }
    }

    /* ===================== Internal Helpers ===================== */

    /** 배치 전송(<=500) + 실패 토큰 정리 */
    @Transactional // ✅ 삭제 처리 포함 → 트랜잭션 필요
    protected void sendMulticastBatch(List<String> tokens, String title, String body, Map<String, String> data) {
        if (tokens.isEmpty()) return;

        MulticastMessage msg = MulticastMessage.builder()
                .addAllTokens(tokens)
                .setNotification(Notification.builder()
                        .setTitle(nullSafe(title))
                        .setBody(nullSafe(body))
                        .build())
                .putAllData(safeData(data))
                .setAndroidConfig(AndroidConfig.builder()
                        .setPriority(AndroidConfig.Priority.HIGH)
                        .build())
                .setApnsConfig(ApnsConfig.builder()
                        .setAps(Aps.builder().setContentAvailable(true).build())
                        .build())
                .build();
        try {
            BatchResponse resp = messaging.sendEachForMulticast(msg);
            int ok = resp.getSuccessCount();
            int fail = resp.getFailureCount();
            log.info("[FCM] batch sent size={} ok={} fail={}", tokens.size(), ok, fail);

            if (fail > 0) {
                removeInvalidTokens(tokens, resp);
            }
        } catch (Exception e) {
            log.error("[FCM] batch send fail size={} err={}", tokens.size(), e.toString());
        }
    }

    /** 실패 응답을 파싱하여 무효 토큰 정리 */
    private void removeInvalidTokens(List<String> tokens, BatchResponse resp) {
        List<Integer> badIdx = new ArrayList<>();
        for (int i = 0; i < resp.getResponses().size(); i++) {
            SendResponse r = resp.getResponses().get(i);
            if (!r.isSuccessful()) {
                MessagingErrorCode code = extractErrorCode(r.getException());
                if (code == MessagingErrorCode.UNREGISTERED
                        || code == MessagingErrorCode.INVALID_ARGUMENT
                        || code == MessagingErrorCode.SENDER_ID_MISMATCH) { // ⬅︎ 실무에서 종종 나옵니다.
                    badIdx.add(i);
                }
            }
        }
        if (!badIdx.isEmpty()) {
            List<String> toDelete = badIdx.stream().map(tokens::get).collect(Collectors.toList());
            toDelete.forEach(t -> {
                try {
                    tokenRepo.deleteByToken(t);
                    if (log.isDebugEnabled()) log.debug("[FCM] deleted invalid token={}", mask(t));
                } catch (Exception e) {
                    log.warn("[FCM] delete token failed token={} err={}", mask(t), e.toString());
                }
            });
            log.info("[FCM] invalid tokens removed count={}", toDelete.size());
        }
    }

    private MessagingErrorCode extractErrorCode(Exception ex) {
        if (ex instanceof FirebaseMessagingException fme) {
            return fme.getMessagingErrorCode(); // null일 수도 있어 null 처리 필요
        }
        return null;
    }

    private Map<String, String> safeData(Map<String, String> data) {
        return (data == null) ? Collections.emptyMap() : data.entrySet().stream()
                .filter(e -> e.getKey() != null && e.getValue() != null)
                .collect(Collectors.toMap(
                        e -> String.valueOf(e.getKey()),
                        e -> String.valueOf(e.getValue())
                ));
    }

    private List<String> distinctNonBlank(List<String> tokens) {
        if (tokens == null) return List.of();
        return tokens.stream().filter(t -> t != null && !t.isBlank()).distinct().toList();
    }

    private String nullSafe(String s) { return s == null ? "" : s; }

    private String mask(String token) {
        if (token == null || token.length() < 8) return "****";
        return token.substring(0, 4) + "..." + token.substring(token.length() - 4);
    }

    private com.sns.backend.entity.User userIdToEntityProxy(Long userId) {
        com.sns.backend.entity.User u = new com.sns.backend.entity.User();
        u.setUserId(userId);
        return u;
    }
}
