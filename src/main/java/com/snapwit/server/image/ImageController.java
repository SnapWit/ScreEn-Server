package com.snapwit.server.image;

import com.snapwit.server.common.ApiException;
import java.nio.file.Files;
import java.time.Duration;
import java.util.UUID;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class ImageController {
    private final ImageService images;

    public ImageController(ImageService images) { this.images = images; }

    @GetMapping("/images/{cardId}")
    ResponseEntity<Resource> image(@PathVariable UUID cardId) {
        var path = images.file(cardId);
        if (!Files.isRegularFile(path)) throw new ApiException(HttpStatus.NOT_FOUND, "이미지가 없어요");
        return ResponseEntity.ok().contentType(MediaType.IMAGE_JPEG)
            .cacheControl(CacheControl.maxAge(Duration.ofDays(30)).cachePublic())
            .body(new FileSystemResource(path));
    }

    @PostMapping("/cards/{cardId}/image-report")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void report(@PathVariable UUID cardId) { images.report(cardId); }
}
