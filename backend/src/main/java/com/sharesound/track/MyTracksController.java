package com.sharesound.track;

import com.sharesound.common.PageResponse;
import com.sharesound.track.TrackDtos.TrackResponse;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class MyTracksController {
    private final TrackService service;

    public MyTracksController(TrackService service) {
        this.service = service;
    }

    @GetMapping("/api/me/tracks")
    PageResponse<TrackResponse> mine(@AuthenticationPrincipal Jwt jwt,
                                     @RequestParam(defaultValue = "0") int page,
                                     @RequestParam(defaultValue = "20") int size) {
        return service.mine(Long.valueOf(jwt.getSubject()), page, size);
    }
}
