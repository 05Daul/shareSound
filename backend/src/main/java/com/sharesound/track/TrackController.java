package com.sharesound.track;

import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import com.sharesound.common.MediaDelivery;
import com.sharesound.common.PageResponse;
import com.sharesound.track.TrackDtos.TrackMeta;
import com.sharesound.track.TrackDtos.TrackResponse;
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
@RequestMapping("/api/tracks")
public class TrackController {
    private final TrackService service;
    private final PlayViewers viewers;

    public TrackController(TrackService service, PlayViewers viewers) {
        this.service = service;
        this.viewers = viewers;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    TrackResponse upload(@AuthenticationPrincipal Jwt jwt,
                         @Valid @RequestPart("meta") TrackMeta meta,
                         @RequestPart("audio") MultipartFile audio,
                         @RequestPart(value = "cover", required = false) MultipartFile cover) {
        return service.upload(Long.valueOf(jwt.getSubject()), meta, audio, cover);
    }

    @GetMapping
    PageResponse<TrackResponse> list(@RequestParam(required = false) Long userId,
                                     @RequestParam(defaultValue = "0") int page,
                                     @RequestParam(defaultValue = "20") int size) {
        return service.list(userId, page, size);
    }

    @GetMapping("/{id}")
    TrackResponse get(@PathVariable Long id) {
        return service.get(id);
    }

    /** Resource로 돌려주면 Spring이 Range 요청(206)을 처리한다. */
    @ApiResponse(responseCode = "200", description = "파일. Range 요청이면 206", content = {@Content(mediaType = "audio/mpeg", schema = @Schema(type = "string", format = "binary")), @Content(mediaType = "audio/mp4", schema = @Schema(type = "string", format = "binary"))})
    @GetMapping("/{id}/audio")
    ResponseEntity<Resource> audio(@PathVariable Long id) {
        return file(service.audio(id));
    }

    @ApiResponse(responseCode = "200", description = "파일. Range 요청이면 206", content = {@Content(mediaType = "image/jpeg", schema = @Schema(type = "string", format = "binary"))})
    @GetMapping("/{id}/cover")
    ResponseEntity<Resource> cover(@PathVariable Long id) {
        return file(service.cover(id));
    }

    @PostMapping("/{id}/play")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void play(@PathVariable Long id, HttpServletRequest request, HttpServletResponse response) {
        service.play(id, viewers.resolve(request, response));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        service.delete(Long.valueOf(jwt.getSubject()), id);
    }

    private static ResponseEntity<Resource> file(StoredFile file) {
        return MediaDelivery.immutable(file.resource(), file.format().mediaType());
    }
}
