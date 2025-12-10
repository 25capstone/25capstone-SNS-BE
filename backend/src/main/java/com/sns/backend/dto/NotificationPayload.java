package com.sns.backend.dto;

import lombok.*;
import java.util.Map;

@Getter @Setter @Builder
@NoArgsConstructor @AllArgsConstructor
public class NotificationPayload {
    private String title;
    private String body;
    private Map<String, String> data;
}