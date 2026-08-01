package com.aihub.document.service;

import com.aihub.document.config.StorageProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

/** Pure unit tests — no Docker, no Spring context. */
class TextExtractionServiceTest {

    private final StorageProperties properties = new StorageProperties();
    private final TextExtractionService service = new TextExtractionService(properties);

    @Test
    @DisplayName("extracts text from a plain text file")
    void extractsPlainText() {
        var result = service.extract("Quarterly revenue rose 12%.".getBytes(StandardCharsets.UTF_8), "notes.txt");

        assertThat(result.success()).isTrue();
        assertThat(result.text()).contains("Quarterly revenue rose 12%");
        assertThat(result.truncated()).isFalse();
    }

    @Test
    @DisplayName("extracts visible text from HTML and drops the markup")
    void extractsFromHtml() {
        String html = "<html><body><h1>Employee Handbook</h1><p>Leave policy applies.</p></body></html>";
        var result = service.extract(html.getBytes(StandardCharsets.UTF_8), "handbook.html");

        assertThat(result.success()).isTrue();
        assertThat(result.text()).contains("Employee Handbook").contains("Leave policy applies");
        assertThat(result.text()).doesNotContain("<h1>").doesNotContain("<body>");
    }

    @Test
    @DisplayName("a file with no extractable text fails without throwing")
    void reportsFailureForUnparseableContent() {
        // Random bytes: Tika finds no text layer. This is the scanned-PDF case,
        // which must degrade gracefully rather than fail the upload.
        byte[] noise = new byte[512];
        for (int i = 0; i < noise.length; i++) {
            noise[i] = (byte) (i * 37 % 251);
        }

        var result = service.extract(noise, "scan.bin");

        assertThat(result.success()).isFalse();
        assertThat(result.error()).isNotBlank();
        assertThat(result.text()).isNull();
    }

    @Test
    @DisplayName("an empty file yields a failure, not an empty success")
    void treatsEmptyContentAsFailure() {
        var result = service.extract(new byte[0], "empty.txt");

        assertThat(result.success()).isFalse();
        assertThat(result.error()).contains("No extractable text");
    }

    @Test
    @DisplayName("text beyond the character cap is truncated, not rejected")
    void truncatesBeyondTheCap() {
        properties.setMaxExtractedCharacters(100);

        String long_ = "word ".repeat(500);
        var result = service.extract(long_.getBytes(StandardCharsets.UTF_8), "long.txt");

        assertThat(result.success()).isTrue();
        assertThat(result.truncated()).isTrue();
        // Keeping what we got beats discarding a large document entirely.
        assertThat(result.text()).isNotEmpty();
        assertThat(result.text().length()).isLessThanOrEqualTo(200);
    }
}
