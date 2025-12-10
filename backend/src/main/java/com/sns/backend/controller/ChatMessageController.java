package com.sns.backend.controller;

import com.sns.backend.config.WebSocketJwtChannelInterceptor.WsUser;
import com.sns.backend.dto.ChatDTO;
import com.sns.backend.entity.ChatMessage;
import com.sns.backend.service.ChatService;
import lombok.RequiredArgsConstructor;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Controller;

import java.security.Principal;

@Controller
@RequiredArgsConstructor
public class ChatMessageController {

    private final ChatService chatService;
    private final SimpMessagingTemplate simp; // 그대로 사용해도 이제 빈 주입 OK

    /** 클라이언트 -> /app/chat.send , 구독 -> /topic/rooms/{roomId} */
    @MessageMapping("/chat.send")
    public void send(@Payload ChatDTO.SendMessageRequest req, Principal principal) {
        if (!(principal instanceof WsUser ws)) {
            throw new IllegalStateException("Unauthenticated STOMP principal");
        }
        ChatMessage saved = chatService.saveMessage(ws.userId(), req.getRoomId(), req.getType(), req.getContent());
        var dto = ChatDTO.MessageResponse.from(saved);
        simp.convertAndSend("/topic/rooms/" + req.getRoomId(), dto);
    }
}
