package com.aihub.document.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;

@ConfigurationProperties(prefix = "aihub.storage")
public class StorageProperties {

    private String endpoint = "http://localhost:9000";
    private String accessKey = "aihub";
    private String secretKey = "aihub_dev_password";
    private String bucket = "aihub-documents";

    /** Created on startup if absent, so a fresh environment just works. */
    private boolean createBucketOnStartup = true;

    /**
     * Upload ceiling. Also bounds extraction: the whole file is held in memory
     * while hashing and parsing, so this is a heap constraint as much as a
     * product one.
     */
    private DataSize maxFileSize = DataSize.ofMegabytes(50);

    /** Cap on extracted characters, guarding against archive-bomb style input. */
    private int maxExtractedCharacters = 2_000_000;

    public String getEndpoint() {
        return endpoint;
    }

    public void setEndpoint(String endpoint) {
        this.endpoint = endpoint;
    }

    public String getAccessKey() {
        return accessKey;
    }

    public void setAccessKey(String accessKey) {
        this.accessKey = accessKey;
    }

    public String getSecretKey() {
        return secretKey;
    }

    public void setSecretKey(String secretKey) {
        this.secretKey = secretKey;
    }

    public String getBucket() {
        return bucket;
    }

    public void setBucket(String bucket) {
        this.bucket = bucket;
    }

    public boolean isCreateBucketOnStartup() {
        return createBucketOnStartup;
    }

    public void setCreateBucketOnStartup(boolean createBucketOnStartup) {
        this.createBucketOnStartup = createBucketOnStartup;
    }

    public DataSize getMaxFileSize() {
        return maxFileSize;
    }

    public void setMaxFileSize(DataSize maxFileSize) {
        this.maxFileSize = maxFileSize;
    }

    public int getMaxExtractedCharacters() {
        return maxExtractedCharacters;
    }

    public void setMaxExtractedCharacters(int maxExtractedCharacters) {
        this.maxExtractedCharacters = maxExtractedCharacters;
    }
}
