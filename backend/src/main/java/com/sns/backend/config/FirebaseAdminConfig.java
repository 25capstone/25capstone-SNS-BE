package com.sns.backend.config;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.messaging.FirebaseMessaging;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;

import java.io.IOException;
import java.io.InputStream;

/**
 * Firebase Admin SDK 초기화 설정.
 * - fcm.service-account-file: classpath:, file:, 절대경로 모두 지원
 * - fcm.project-id: 비워두면 JSON의 project_id 사용
 *
 * 예)
 *   fcm.service-account-file: file:/home/ubuntu/config/firebase-service-account.json
 *   # 혹은
 *   fcm.service-account-file: classpath:firebase/firebase-service-account.json
 */
@Configuration
@RequiredArgsConstructor
public class FirebaseAdminConfig {

    private static final Logger log = LoggerFactory.getLogger(FirebaseAdminConfig.class);

    private final ResourceLoader resourceLoader;

    @Value("${fcm.service-account-file}")
    private String serviceAccountFile; // 필수

    @Value("${fcm.project-id:}")       // 선택: 비우면 JSON의 project_id 사용
    private String projectId;

    @Bean
    public FirebaseApp firebaseApp() throws IOException {
        if (serviceAccountFile == null || serviceAccountFile.isBlank()) {
            throw new IllegalStateException("fcm.service-account-file 프로퍼티가 비었습니다. (file:/..., classpath:... 등으로 지정)");
        }

        Resource resource = resourceLoader.getResource(serviceAccountFile);
        if (!resource.exists()) {
            throw new IllegalStateException("FCM 서비스 계정 키를 찾을 수 없습니다: " + serviceAccountFile);
        }

        try (InputStream is = resource.getInputStream()) {
            GoogleCredentials credentials = GoogleCredentials.fromStream(is);

            FirebaseOptions.Builder builder = FirebaseOptions.builder()
                    .setCredentials(credentials);

            if (projectId != null && !projectId.isBlank()) {
                builder.setProjectId(projectId);
            }

            FirebaseOptions options = builder.build();

            FirebaseApp app;
            if (FirebaseApp.getApps().isEmpty()) {
                app = FirebaseApp.initializeApp(options);
                log.info("[FCM] FirebaseApp initialized (name: {})", app.getName());
            } else {
                app = FirebaseApp.getInstance();
                log.info("[FCM] FirebaseApp already initialized (name: {})", app.getName());
            }
            return app;
        }
    }

    /**
     * FirebaseMessaging을 빈으로 노출하여 의존성 순서를 보장합니다.
     * FcmService 등에서는 FirebaseMessaging을 주입받아 사용하십시오.
     */
    @Bean
    public FirebaseMessaging firebaseMessaging(FirebaseApp app) {
        return FirebaseMessaging.getInstance(app);
    }
}
