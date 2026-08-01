package com.aihub.document.service;

import com.aihub.document.config.StorageProperties;
import com.aihub.shared.error.ApiException;
import com.aihub.shared.error.ErrorCode;
import io.minio.BucketExistsArgs;
import io.minio.GetObjectArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.UUID;

/**
 * Object storage for document bytes, backed by MinIO (S3-compatible).
 *
 * <p>Keys are {@code {tenantId}/{documentId}/{versionId}}. Leading with the
 * tenant means a tenant's objects share a prefix, which makes per-tenant
 * lifecycle rules, usage accounting and bulk export straightforward later.
 */
@Service
public class ObjectStorageService {

    private static final Logger log = LoggerFactory.getLogger(ObjectStorageService.class);

    private final MinioClient client;
    private final StorageProperties properties;

    public ObjectStorageService(MinioClient client, StorageProperties properties) {
        this.client = client;
        this.properties = properties;
    }

    @PostConstruct
    void ensureBucketExists() {
        if (!properties.isCreateBucketOnStartup()) {
            return;
        }
        try {
            boolean exists = client.bucketExists(
                    BucketExistsArgs.builder().bucket(properties.getBucket()).build());
            if (!exists) {
                client.makeBucket(MakeBucketArgs.builder().bucket(properties.getBucket()).build());
                log.info("Created object storage bucket '{}'", properties.getBucket());
            }
        } catch (Exception ex) {
            // Fail fast and loudly: without a bucket, every upload would fail
            // one at a time with a confusing error.
            throw new IllegalStateException(
                    "Unable to reach object storage at " + properties.getEndpoint(), ex);
        }
    }

    public static String storageKey(UUID tenantId, UUID documentId, UUID versionId) {
        return "%s/%s/%s".formatted(tenantId, documentId, versionId);
    }

    public void put(String key, byte[] content, String contentType) {
        try (InputStream stream = new ByteArrayInputStream(content)) {
            client.putObject(PutObjectArgs.builder()
                    .bucket(properties.getBucket())
                    .object(key)
                    // Both are boxed Long in the MinIO 9 API; -1 means "let the
                    // client pick the part size" since the length is known.
                    .stream(stream, (long) content.length, -1L)
                    .contentType(contentType)
                    .build());
        } catch (Exception ex) {
            log.error("Failed to store object {}", key, ex);
            throw new ApiException(ErrorCode.UPSTREAM_UNAVAILABLE, "Could not store the uploaded file", null, ex);
        }
    }

    public byte[] get(String key) {
        try (InputStream stream = client.getObject(GetObjectArgs.builder()
                .bucket(properties.getBucket())
                .object(key)
                .build())) {
            return stream.readAllBytes();
        } catch (Exception ex) {
            log.error("Failed to read object {}", key, ex);
            throw new ApiException(ErrorCode.UPSTREAM_UNAVAILABLE, "Could not read the stored file", null, ex);
        }
    }

    /**
     * Best-effort removal, used to roll back a half-finished upload.
     *
     * <p>Deliberately swallows failures: it runs while another error is already
     * being handled, and masking that error with a cleanup failure would hide
     * the real cause. A leftover object is a garbage-collection problem, not a
     * correctness one.
     */
    public void deleteQuietly(String key) {
        try {
            client.removeObject(RemoveObjectArgs.builder()
                    .bucket(properties.getBucket())
                    .object(key)
                    .build());
        } catch (Exception ex) {
            log.warn("Could not remove orphaned object {} - it will need sweeping later", key, ex);
        }
    }
}
