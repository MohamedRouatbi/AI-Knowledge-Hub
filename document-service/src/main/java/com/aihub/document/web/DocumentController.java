package com.aihub.document.web;

import com.aihub.document.domain.Document;
import com.aihub.document.domain.DocumentVersion;
import com.aihub.document.service.DocumentService;
import com.aihub.document.web.dto.DocumentDtos.DocumentDetail;
import com.aihub.document.web.dto.DocumentDtos.DocumentSummary;
import com.aihub.document.web.dto.DocumentDtos.UpdateStatusRequest;
import com.aihub.document.web.dto.DocumentDtos.VersionSummary;
import com.aihub.shared.api.PageResponse;
import com.aihub.shared.security.HubHeaders;
import jakarta.validation.Valid;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/documents")
public class DocumentController {

    /** Keeps a hostile {@code size} parameter from asking for the whole table. */
    private static final int MAX_PAGE_SIZE = 100;

    private final DocumentService documentService;

    public DocumentController(DocumentService documentService) {
        this.documentService = documentService;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<DocumentDetail> upload(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "title", required = false) String title,
            @RequestHeader(HubHeaders.USER_ID) UUID userId,
            @RequestHeader(value = HubHeaders.ROLES, required = false) String roles) {

        Document document = documentService.create(title, file, Caller.of(userId, roles));
        return ResponseEntity.status(HttpStatus.CREATED).body(detailOf(document));
    }

    @PostMapping(path = "/{id}/versions", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<DocumentDetail> addVersion(
            @PathVariable UUID id,
            @RequestParam("file") MultipartFile file,
            @RequestHeader(HubHeaders.USER_ID) UUID userId,
            @RequestHeader(value = HubHeaders.ROLES, required = false) String roles) {

        Document document = documentService.addVersion(id, file, Caller.of(userId, roles));
        return ResponseEntity.status(HttpStatus.CREATED).body(detailOf(document));
    }

    @GetMapping
    public PageResponse<DocumentSummary> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {

        int safeSize = Math.clamp(size, 1, MAX_PAGE_SIZE);
        return documentService.list(Math.max(page, 0), safeSize).map(DocumentSummary::from);
    }

    @GetMapping("/{id}")
    public DocumentDetail get(@PathVariable UUID id) {
        return detailOf(documentService.requireDocument(id));
    }

    @GetMapping("/{id}/versions")
    public List<VersionSummary> versions(@PathVariable UUID id) {
        return documentService.versionsOf(id).stream().map(VersionSummary::from).toList();
    }

    /** Downloads the stored bytes — the current version unless one is named. */
    @GetMapping("/{id}/content")
    public ResponseEntity<Resource> content(
            @PathVariable UUID id,
            @RequestParam(required = false) Integer version) {

        DocumentVersion documentVersion = documentService.requireVersion(id, version);
        byte[] bytes = documentService.contentOf(documentVersion);

        // 'attachment' is deliberate: serving user-uploaded HTML or SVG inline
        // would execute it on our origin.
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(documentVersion.getOriginalFilename(), StandardCharsets.UTF_8)
                .build();

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .contentType(MediaType.parseMediaType(documentVersion.getContentType()))
                .contentLength(documentVersion.getSizeBytes())
                .body(new ByteArrayResource(bytes));
    }

    @PatchMapping("/{id}/status")
    public DocumentSummary updateStatus(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateStatusRequest request,
            @RequestHeader(HubHeaders.USER_ID) UUID userId,
            @RequestHeader(value = HubHeaders.ROLES, required = false) String roles) {

        return DocumentSummary.from(
                documentService.updateStatus(id, request.status(), Caller.of(userId, roles)));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(
            @PathVariable UUID id,
            @RequestHeader(HubHeaders.USER_ID) UUID userId,
            @RequestHeader(value = HubHeaders.ROLES, required = false) String roles) {

        documentService.delete(id, Caller.of(userId, roles));
        return ResponseEntity.noContent().build();
    }

    private DocumentDetail detailOf(Document document) {
        return DocumentDetail.of(document, documentService.versionsOf(document.getId()));
    }
}
