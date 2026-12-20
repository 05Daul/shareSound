package com.sharesound.auth;

import com.sharesound.auth.AuthDtos.AuthResponse;
import com.sharesound.auth.AuthDtos.DevLoginRequest;
import jakarta.validation.Valid;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 개발 전용 로그인. dev 프로파일에서만 등록되며 운영에서는 존재하지 않는다. */
@RestController
@Profile("dev")
@RequestMapping("/api/auth")
public class DevAuthController {
    private final AuthService auth;

    public DevAuthController(AuthService auth) {
        this.auth = auth;
    }

    @PostMapping("/dev")
    AuthResponse dev(@Valid @RequestBody DevLoginRequest req) {
        return auth.login("dev", new SocialProfile(req.name(), null, req.name()));
    }
}
