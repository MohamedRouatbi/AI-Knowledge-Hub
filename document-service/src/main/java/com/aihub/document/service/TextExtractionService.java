package com.aihub.document.service;

import com.aihub.document.config.StorageProperties;
import org.apache.tika.metadata.Metadata;
import org.apache.tika.parser.AutoDetectParser;
import org.apache.tika.parser.ParseContext;
import org.apache.tika.sax.BodyContentHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.InputStream;

/**
 * Extracts plain text from uploaded files using Apache Tika.
 *
 * <p>One parser covers every format the platform accepts — PDF, DOCX, PPTX,
 * XLSX, HTML and Markdown — which is why there is no per-format branching here.
 * The output feeds chunking and embedding in Phase 3.
 */
@Service
public class TextExtractionService {

    private static final Logger log = LoggerFactory.getLogger(TextExtractionService.class);

    private final StorageProperties properties;

    public TextExtractionService(StorageProperties properties) {
        this.properties = properties;
    }

    /** Outcome of an extraction attempt. Failure is expected, not exceptional. */
    public record Result(boolean success, String text, String error, boolean truncated) {

        static Result ok(String text, boolean truncated) {
            return new Result(true, text, null, truncated);
        }

        static Result failed(String error) {
            return new Result(false, null, error, false);
        }
    }

    /**
     * @param content  raw file bytes
     * @param filename used only as a hint to Tika's format detection
     */
    public Result extract(byte[] content, String filename) {
        // Tika answers empty input with a ZeroByteFileException. Detecting it
        // here keeps the failure message in our own vocabulary.
        if (content == null || content.length == 0) {
            return Result.failed("No extractable text found (the file is empty)");
        }

        BodyContentHandler handler = new BodyContentHandler(properties.getMaxExtractedCharacters());
        Metadata metadata = new Metadata();
        metadata.set("resourceName", filename);

        boolean truncated = false;
        try (InputStream stream = new ByteArrayInputStream(content)) {
            new AutoDetectParser().parse(stream, handler, metadata, new ParseContext());
        } catch (Exception ex) {
            // Tika signals "write limit reached" by throwing, but the handler
            // still holds everything it wrote. So: text present means we hit
            // the cap and should keep the truncated text; text absent means the
            // file genuinely could not be parsed.
            String partial = handler.toString();
            if (partial != null && !partial.isBlank()) {
                log.info("Extraction of '{}' hit the {}-character cap; keeping truncated text",
                        filename, properties.getMaxExtractedCharacters());
                truncated = true;
            } else {
                log.warn("Could not extract text from '{}': {}", filename, ex.getMessage());
                return Result.failed(ex.getClass().getSimpleName() + ": " + ex.getMessage());
            }
        }

        String text = handler.toString();
        if (text == null || text.isBlank()) {
            // A scanned PDF with no text layer lands here. Not an error — it is
            // what OCR is for, in a later phase.
            return Result.failed("No extractable text found (the file may be an image or a scan)");
        }

        return Result.ok(text.strip(), truncated);
    }
}
