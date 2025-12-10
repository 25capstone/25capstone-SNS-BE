package com.sns.backend.config;

import com.sns.backend.security.JwtProvider;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.stereotype.Component;

import java.security.Principal;
import java.util.Objects;

@Slf4j
@Component
@RequiredArgsConstructor
public class WebSocketJwtChannelInterceptor implements ChannelInterceptor {

    private final JwtProvider jwtProvider;

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        // ✅ 기존 Accessor를 반드시 재사용해야 변경이 반영됨
        StompHeaderAccessor acc = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (acc == null) {
            acc = StompHeaderAccessor.wrap(message); // (드묾) 없을 때만 생성
        }
        acc.setLeaveMutable(true); // ✅ 헤더 락 방지

        // 하트비트 등 command 없는 프레임은 패스
        if (acc.getCommand() == null) {
            return MessageBuilder.createMessage(message.getPayload(), acc.getMessageHeaders());
        }

        // =========================
        // 1) CONNECT: 강제 인증
        // =========================
        if (acc.getMessageType() == SimpMessageType.CONNECT || StompCommand.CONNECT.equals(acc.getCommand())) {
            String token = extractFromAuthorization(acc);                  // a) STOMP NativeHeader: Authorization
            if (isBlank(token)) token = acc.getFirstNativeHeader("login"); // b) STOMP login 헤더(백업 경로)
            if (isBlank(token)) token = getTokenFromSessionAttrs(acc);     // c) Handshake 세션에서 복구

            if (isBlank(token)) {
                log.warn("[WS] CONNECT rejected: missing token, session={}", acc.getSessionId());
                throw new MessagingException("WS CONNECT rejected: missing token");
            }
            if (!jwtProvider.validateAccess(token)) {
                log.warn("[WS] CONNECT rejected: invalid token, session={}", acc.getSessionId());
                throw new MessagingException("WS CONNECT rejected: invalid token");
            }

            Long userId = jwtProvider.getUserIdFromToken(token);
            String loginId = jwtProvider.getLoginIdFromToken(token);
            acc.setUser(new WsUser(loginId, userId)); // ✅ Principal 주입
            log.debug("[WS] CONNECT ok: userId={}, loginId={}, session={}", userId, loginId, acc.getSessionId());
        }

        // ==========================================================
        // 2) SUBSCRIBE/SEND: 복구 시도
        //    - SUBSCRIBE: 예외 던지지 않음(구독은 통과)
        //    - SEND: 인증 강제 (principal 없으면 예외)
        // ==========================================================
        if (acc.getMessageType() == SimpMessageType.SUBSCRIBE
                || StompCommand.SUBSCRIBE.equals(acc.getCommand())
                || StompCommand.SEND.equals(acc.getCommand())) {

            ensurePrincipalIfPossible(acc); // 토큰 있으면 복구

            if (StompCommand.SEND.equals(acc.getCommand())) {
                // SEND는 반드시 인증되어야 함
                if (acc.getUser() == null) {
                    log.warn("[WS] SEND rejected: unauthenticated, dest={}, session={}",
                            acc.getDestination(), acc.getSessionId());
                    throw new MessagingException("WS SEND rejected: unauthenticated");
                }
            } else {
                // SUBSCRIBE는 통과 (로그만)
                log.debug("[WS] {} dest={}, user={}",
                        acc.getCommand(), acc.getDestination(),
                        acc.getUser() != null ? acc.getUser().getName() : "null");
            }
        }

        // ✅ 수정된 헤더를 담아 반환
        return MessageBuilder.createMessage(message.getPayload(), acc.getMessageHeaders());
    }

    // ===== Helpers =====

    private void ensurePrincipalIfPossible(StompHeaderAccessor acc) {
        Principal p = acc.getUser();
        boolean needRecover = !(p instanceof WsUser ws) || ws.userId() == null;
        if (!needRecover) return;

        String token = extractFromAuthorization(acc);
        if (isBlank(token)) token = getTokenFromSessionAttrs(acc);

        if (!isBlank(token) && jwtProvider.validateAccess(token)) {
            Long userId = jwtProvider.getUserIdFromToken(token);
            String loginId = jwtProvider.getLoginIdFromToken(token);
            acc.setUser(new WsUser(loginId, userId));
            log.debug("[WS] principal recovered: userId={}, loginId={}, session={}",
                    userId, loginId, acc.getSessionId());
        }
    }

    /**
     * STOMP Native Header에서 Authorization 계열을 탐색.
     * "Bearer ..." prefix가 있으면 잘라낸 순수 토큰을 반환.
     */
    private String extractFromAuthorization(StompHeaderAccessor acc) {
        for (String key : new String[]{"Authorization", "authorization", "AUTHORIZATION"}) {
            String raw = acc.getFirstNativeHeader(key);
            if (!isBlank(raw)) {
                String v = raw.trim();
                if (v.toLowerCase().startsWith("bearer")) {
                    int i = v.indexOf(' ');
                    v = (i >= 0) ? v.substring(i + 1).trim() : v.substring("bearer".length()).trim();
                }
                return v;
            }
        }
        return null;
    }

    /**
     * Handshake 인터셉터가 저장한 세션 속성에서 토큰을 복구.
     */
    private String getTokenFromSessionAttrs(StompHeaderAccessor acc) {
        var attrs = acc.getSessionAttributes();
        if (attrs == null) return null;
        Object v = attrs.get(JwtHandshakeInterceptor.ATTR_AUTH_TOKEN);
        return (v instanceof String s && !isBlank(s)) ? s : null;
    }

    private boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }

    /** 현재 구조 유지: 인터셉터 내부 중첩 타입 */
    public record WsUser(String loginId, Long userId) implements Principal {
        @Override public String getName() { return Objects.toString(userId, ""); }
    }
}
