package com.sharesound.clip;

import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import com.sharesound.clip.ClipDtos.ClipMeta;
import com.sharesound.clip.ClipDtos.ClipResponse;
import com.sharesound.common.MediaDelivery;
import com.sharesound.common.PageResponse;
import com.sharesound.track.UploadFiles.StoredFile;
import com.sharesound.playcount.PlayViewers;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
public class ClipController {
    private final ClipService service;
    private final PlayViewers viewers;

    public ClipController(ClipService service, PlayViewers viewers) {
        this.service = service;
        this.viewers = viewers;
    }

    @PostMapping(path = "/api/clips", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    ClipResponse upload(@AuthenticationPrincipal Jwt jwt,
                        @Valid @RequestPart(value = "meta", required = false) ClipMeta meta,
                        @RequestPart("video") MultipartFile video) {
        return service.upload(Long.valueOf(jwt.getSubject()), meta == null ? new ClipMeta(null, null) : meta, video);
    }

    @GetMapping("/api/clips")
    PageResponse<ClipResponse> list(@RequestParam(required = false) Long userId,
                                    @RequestParam(required = false) Long trackId,
                                    @RequestParam(defaultValue = "0") int page,
                                    @RequestParam(defaultValue = "20") int size) {
        return service.list(userId, trackId, page, size);
    }

    @GetMapping("/api/me/clips")
    PageResponse<ClipResponse> mine(@AuthenticationPrincipal Jwt jwt,
                                    @RequestParam(defaultValue = "0") int page,
                                    @RequestParam(defaultValue = "20") int size) {
        return service.mine(Long.valueOf(jwt.getSubject()), page, size);
    }

    @GetMapping("/api/clips/{id}")
    ClipResponse get(@PathVariable Long id) {
        return service.get(id);
    }

    /** Resource로 돌려주면 Spring이 Range 요청(206)을 처리한다. */
    @ApiResponse(responseCode = "200", description = "파일. Range 요청이면 206", content = {@Content(mediaType = "video/mp4", schema = @Schema(type = "string", format = "binary"))})
    @GetMapping("/api/clips/{id}/video")
    ResponseEntity<Resource> video(@PathVariable Long id) {
        return file(service.video(id));
    }

    @ApiResponse(responseCode = "200", description = "파일. Range 요청이면 206", content = {@Content(mediaType = "image/jpeg", schema = @Schema(type = "string", format = "binary"))})
    @GetMapping("/api/clips/{id}/thumbnail")
    ResponseEntity<Resource> thumbnail(@PathVariable Long id) {
        return file(service.thumbnail(id));
    }

    @PostMapping("/api/clips/{id}/view")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void view(@PathVariable Long id, HttpServletRequest request, HttpServletResponse response) {
        service.view(id, viewers.resolve(request, response));
    }

    @DeleteMapping("/api/clips/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        service.delete(Long.valueOf(jwt.getSubject()), id);
    }

    private static ResponseEntity<Resource> file(StoredFile file) {
        return MediaDelivery.immutable(file.resource(), file.format().mediaType());
    }
}
