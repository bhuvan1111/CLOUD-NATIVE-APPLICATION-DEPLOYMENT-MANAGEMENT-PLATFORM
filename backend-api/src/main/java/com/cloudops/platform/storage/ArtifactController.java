package com.cloudops.platform.storage;

import com.cloudops.platform.common.api.ApiResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/artifacts")
public class ArtifactController {

    private final StorageService storageService;

    public ArtifactController(StorageService storageService) {
        this.storageService = storageService;
    }

    @GetMapping("/download-url")
    public ApiResponse<StorageProvider.PresignedDownload> getDownloadUrl(@RequestParam String uri) {
        return ApiResponse.ok(storageService.getDownloadUrlForUri(uri, 300));
    }

    @GetMapping("/local")
    public ResponseEntity<byte[]> downloadLocal(@RequestParam String key) {
        byte[] content = storageService.readLocalArtifact(key);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"artifact.log\"")
                .contentType(MediaType.TEXT_PLAIN)
                .body(content);
    }
}
