package com.sns.backend.infra;

import com.amazonaws.HttpMethod;
import com.amazonaws.services.s3.AmazonS3Client;
import com.amazonaws.services.s3.model.GeneratePresignedUrlRequest;
import com.amazonaws.services.s3.model.ObjectMetadata;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.net.URL;
import java.time.Duration;
import java.util.Date;
import java.util.Objects;
import java.util.UUID;

@Slf4j
@Component
@RequiredArgsConstructor
public class S3Uploader {

    private final AmazonS3Client s3;

    @Value("${s3.bucket}")
    private String bucket;

    /** 선택: 키 prefix (예: feeds, profiles). 비어있으면 루트 사용 */
    @Value("${s3.base-folder:}")
    private String baseFolder;

    // ========= 업로드 =========
    /** 멀티파트 파일 업로드 */
    public UploadedImage upload(MultipartFile file, Long feedId) {
        try (InputStream in = file.getInputStream()) {
            String ext = extractExt(file.getOriginalFilename());
            String key = buildKey(feedId, ext);
            ObjectMetadata meta = new ObjectMetadata();
            meta.setContentLength(file.getSize());
            // contentType이 null인 경우도 있어 방어적으로 세팅
            String ct = file.getContentType();
            if (ct != null && !ct.isBlank()) meta.setContentType(ct);

            log.info("[S3] putObject bucket={}, key={}, size={}, ct={}",
                    bucket, key, file.getSize(), file.getContentType());
            s3.putObject(bucket, key, in, meta);
            log.info("[S3] putObject OK: url={}", s3.getUrl(bucket, key));
            String url = s3.getUrl(bucket, key).toString();

            return new UploadedImage(key, url);
        } catch (Exception e) {
            throw new IllegalStateException("S3 업로드 실패: " + e.getMessage(), e);
        }
    }

    /** 바이트 스트림 업로드(필요 시) */
    public UploadedImage upload(InputStream in, long contentLength, String contentType, Long feedId, String ext) {
        try (in) {
            String key = buildKey(feedId, safeExt(ext));
            ObjectMetadata meta = new ObjectMetadata();
            meta.setContentLength(contentLength);
            if (contentType != null && !contentType.isBlank()) meta.setContentType(contentType);

            s3.putObject(bucket, key, in, meta);
            String url = s3.getUrl(bucket, key).toString();
            return new UploadedImage(key, url);
        } catch (Exception e) {
            throw new IllegalStateException("S3 업로드 실패: " + e.getMessage(), e);
        }
    }

    // ========= 삭제 =========
    public void delete(String key) {
        if (key == null || key.isBlank()) return; // 키 모르면 삭제 불가
        try {
            s3.deleteObject(bucket, key);
        } catch (Exception e) {
            // 운영에서는 재시도/보상 트랜잭션 고려
            log.warn("S3 삭제 실패 (계속 진행). key={}, msg={}", key, e.getMessage());
        }
    }

    // ========= 프리사인드 URL (선택) =========
    /** GET용 프리사인드 URL */
    public URL presignedGetUrl(String key, Duration ttl) {
        Date expires = new Date(System.currentTimeMillis() + ttl.toMillis());
        GeneratePresignedUrlRequest req = new GeneratePresignedUrlRequest(bucket, key)
                .withMethod(HttpMethod.GET)
                .withExpiration(expires);
        return s3.generatePresignedUrl(req);
    }

    /** PUT용 프리사인드 URL (클라이언트가 직접 업로드할 때) */
    public URL presignedPutUrl(String key, String contentType, Duration ttl) {
        Date expires = new Date(System.currentTimeMillis() + ttl.toMillis());
        GeneratePresignedUrlRequest req = new GeneratePresignedUrlRequest(bucket, key)
                .withMethod(HttpMethod.PUT)
                .withExpiration(expires);
        // 일부 클라이언트는 헤더 일치 필요 → content-type 헤더를 같이 사용하게 가이드
        return s3.generatePresignedUrl(req);
    }

    /** 프리사인드 업로드용 키 미리 발급 */
    public String newObjectKey(Long feedId, String ext) {
        return buildKey(feedId, safeExt(ext));
    }

    // ========= 내부 유틸 =========
    private String buildKey(Long feedId, String extWithDot) {
        String folder = (baseFolder == null || baseFolder.isBlank()) ? "" : baseFolder.trim() + "/";
        String fid = (feedId == null) ? "tmp" : String.valueOf(feedId);
        String uuid = UUID.randomUUID().toString();
        return folder + fid + "/" + uuid + extWithDot;
    }

    private String extractExt(String filename) {
        if (filename == null) return "";
        int i = filename.lastIndexOf('.');
        if (i < 0) return "";
        String ext = filename.substring(i);
        // 간단한 화이트리스트(이미지 확장자만 허용하고 싶다면 여기서 필터)
        return sanitizeExt(ext);
    }

    private String safeExt(String ext) {
        if (ext == null) return "";
        String e = ext.startsWith(".") ? ext : "." + ext;
        return sanitizeExt(e);
    }

    private String sanitizeExt(String ext) {
        // 공백/제어문자 제거
        String e = Objects.toString(ext, "").trim();
        if (e.length() > 10) e = e.substring(0, 10); // 비정상적으로 긴 확장자 컷
        return e.replaceAll("[^a-zA-Z0-9.]", "");
    }

    @Getter
    @AllArgsConstructor
    public static class UploadedImage {
        private String key;
        private String url;
    }
}
