package com.sns.backend.config;

import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.util.MultiValueMap;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.List;
import java.util.Map;

@Component
public class JwtHandshakeInterceptor implements HandshakeInterceptor {

    public static final String ATTR_AUTH_TOKEN = "AUTH_TOKEN";

    @Override
    public boolean beforeHandshake(ServerHttpRequest req,
                                   ServerHttpResponse res,
                                   WebSocketHandler handler,
                                   Map<String, Object> attrs) {
        String token = null;

        // 1) Authorization 헤더
        List<String> authz = req.getHeaders().getOrEmpty("Authorization");
        if (!authz.isEmpty()) {
            String v = authz.get(0).trim();
            if (v.toLowerCase().startsWith("bearer")) {
                int i = v.indexOf(' ');
                v = (i >= 0) ? v.substring(i + 1).trim() : v.substring("bearer".length()).trim();
            }
            token = v;
        }

        // 2) 쿼리스트링
        if (isBlank(token)) {
            MultiValueMap<String, String> q = UriComponentsBuilder.fromUri(req.getURI()).build().getQueryParams();
            token = first(q.getFirst("access_token"), q.getFirst("token"), q.getFirst("auth"), q.getFirst("jwt"), q.getFirst("authorization"));
            if (!isBlank(token) && token.toLowerCase().startsWith("bearer")) {
                int i = token.indexOf(' ');
                token = (i >= 0) ? token.substring(i + 1).trim() : token.substring("bearer".length()).trim();
            }
        }

        // 3) 쿠키
        if (isBlank(token)) {
            for (String c : req.getHeaders().getOrEmpty("Cookie")) {
                for (String part : c.split(";")) {
                    String[] kv = part.trim().split("=", 2);
                    if (kv.length == 2) {
                        String k = kv[0].trim(), v = kv[1].trim();
                        if (k.equalsIgnoreCase("access_token") || k.equalsIgnoreCase("Authorization")) {
                            token = v;
                        }
                    }
                }
            }
        }

        if (!isBlank(token)) {
            attrs.put(ATTR_AUTH_TOKEN, token); // ✅ 세션 속성에 저장 → CONNECT에서 복구
        }
        return true;
    }

    @Override public void afterHandshake(ServerHttpRequest req, ServerHttpResponse res, WebSocketHandler wsHandler, Exception ex) { }

    private static boolean isBlank(String s) { return s == null || s.trim().isEmpty(); }
    private static String first(String... vals) { if (vals==null) return null; for (String s: vals) if (!isBlank(s)) return s; return null; }
}
