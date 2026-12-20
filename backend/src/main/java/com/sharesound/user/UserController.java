package com.sharesound.user;

import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import com.sharesound.user.UserDtos.ProfileResponse;
import com.sharesound.user.UserDtos.RenameRequest;
import jakarta.validation.Valid;
import java.time.Duration;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
public class UserController {
    private final UserService service;

    public UserController(UserService service) {
        this.service = service;
    }

    @GetMapping("/api/users/{id}")
    ProfileResponse profile(@PathVariable Long id) {
        return service.profile(id);
    }

    /** 주소의 v가 사진마다 달라서 오래 캐시해도 된다. */
    @ApiResponse(responseCode = "200", description = "파일. Range 요청이면 206", content = {@Content(mediaType = "image/jpeg", schema = @Schema(type = "string", format = "binary"))})
    @GetMapping("/api/users/{id}/avatar")
    ResponseEntity<Resource> avatar(@PathVariable Long id) {
        var file = service.avatar(id);
        return ResponseEntity.ok().cacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable())
                .contentType(file.format().mediaType()).body(file.resource());
    }

    @GetMapping("/api/me")
    ProfileResponse me(@AuthenticationPrincipal Jwt jwt) {
        return service.profile(userId(jwt));
    }

    @PatchMapping("/api/me")
    ProfileResponse rename(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody RenameRequest request) {
        return service.rename(userId(jwt), request.name());
    }

    @PutMapping(path = "/api/me/avatar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ProfileResponse replaceAvatar(@AuthenticationPrincipal Jwt jwt, @RequestPart("avatar") MultipartFile avatar) {
        return service.replaceAvatar(userId(jwt), avatar);
    }

    @DeleteMapping("/api/me/avatar")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteAvatar(@AuthenticationPrincipal Jwt jwt) {
        service.deleteAvatar(userId(jwt));
    }

    private static Long userId(Jwt jwt) {
        return Long.valueOf(jwt.getSubject());
    }
}
