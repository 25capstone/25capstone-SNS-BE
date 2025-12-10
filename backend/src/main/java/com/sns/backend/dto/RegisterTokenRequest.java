package com.sns.backend.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;

@Getter @Setter
public class RegisterTokenRequest {
    @NotBlank private String token;
    @NotBlank private String platform;    // ANDROID / IOS / WEB
    private String appVersion;           // optional
}