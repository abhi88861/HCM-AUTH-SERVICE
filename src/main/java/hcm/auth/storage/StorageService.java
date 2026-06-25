package hcm.auth.storage;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.*;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;

import java.io.IOException;
import java.time.Duration;
import java.util.Set;

/**
 * Per-tenant object storage. All keys are prefixed with the tenant slug so a
 * misconfigured bucket policy still segregates blast radius:
 *
 *   tenants/{slug}/branding/logo.png
 *   tenants/{slug}/employees/{employeeId}/documents/{filename}
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class StorageService {

    private static final Set<String> ALLOWED_IMAGE_TYPES = Set.of(
            "image/png", "image/jpeg", "image/jpg", "image/svg+xml", "image/webp");
    private static final long MAX_LOGO_BYTES = 2L * 1024 * 1024; // 2 MB

    private final S3Client         s3Client;
    private final S3Presigner      s3Presigner;
    private final StorageProperties props;

    public String uploadTenantLogo(String tenantSlug, MultipartFile file) {
        validateImage(file);
        String key = "tenants/" + tenantSlug + "/branding/logo" + extensionOf(file);
        putObject(key, file);
        log.info("Tenant logo uploaded: {}", key);
        return key;
    }

    public String uploadEmployeeDocument(String tenantSlug, String employeeUuid,
                                          String docType, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("File is required");
        }
        String key = "tenants/" + tenantSlug
                + "/employees/" + employeeUuid
                + "/documents/" + docType + "-" + System.currentTimeMillis()
                + extensionOf(file);
        putObject(key, file);
        return key;
    }

    /**
     * Generate a time-limited HTTPS URL the client can use to GET the object directly.
     */
    public String presignedGetUrl(String key) {
        GetObjectRequest get = GetObjectRequest.builder()
                .bucket(props.getBucket())
                .key(key)
                .build();
        GetObjectPresignRequest req = GetObjectPresignRequest.builder()
                .signatureDuration(Duration.ofMinutes(props.getSignedUrlTtlMinutes()))
                .getObjectRequest(get)
                .build();
        return s3Presigner.presignGetObject(req).url().toString();
    }

    public String bucket() {
        return props.getBucket();
    }

    public void delete(String key) {
        if (key == null || key.isBlank()) return;
        s3Client.deleteObject(DeleteObjectRequest.builder()
                .bucket(props.getBucket()).key(key).build());
    }

    // ── helpers ─────────────────────────────────────────────

    private void putObject(String key, MultipartFile file) {
        try {
            s3Client.putObject(
                    PutObjectRequest.builder()
                            .bucket(props.getBucket())
                            .key(key)
                            .contentType(file.getContentType())
                            .build(),
                    RequestBody.fromInputStream(file.getInputStream(), file.getSize()));
        } catch (IOException e) {
            throw new RuntimeException("Failed to upload " + key, e);
        }
    }

    private void validateImage(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("File is required");
        }
        if (file.getSize() > MAX_LOGO_BYTES) {
            throw new IllegalArgumentException("Logo must be 2 MB or smaller");
        }
        String type = file.getContentType();
        if (type == null || !ALLOWED_IMAGE_TYPES.contains(type.toLowerCase())) {
            throw new IllegalArgumentException(
                    "Logo must be one of: " + ALLOWED_IMAGE_TYPES);
        }
    }

    private String extensionOf(MultipartFile file) {
        String name = file.getOriginalFilename();
        if (name == null) return "";
        int dot = name.lastIndexOf('.');
        return dot >= 0 ? name.substring(dot) : "";
    }
}
