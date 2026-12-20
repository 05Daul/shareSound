package com.sharesound.playcount;

import com.sharesound.playcount.PlayCounter.Viewer;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Arrays;
import java.util.Base64;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

/**
 * 재생 요청을 보낸 사람을 정한다. 로그인했으면 사용자 id, 아니면 익명 쿠키다. 쿠키가 없으면 새로 발급한다.
 * IP는 요청의 remoteAddr다. 신뢰하는 중계가 보낸 X-Forwarded-For는 Tomcat(RemoteIpValve)이 이미 반영했다.
 */
@Component
public class PlayViewers {
    static final String COOKIE = "ss_viewer";
    private static final Duration COOKIE_AGE = Duration.ofDays(365);
    private static final Pattern COOKIE_VALUE = Pattern.compile("[A-Za-z0-9_-]{43}");
    private static final SecureRandom RANDOM = new SecureRandom();

    private final boolean secureCookie;

    public PlayViewers(@Value("${sharesound.play-count.secure-cookie:true}") boolean secureCookie) {
        this.secureCookie = secureCookie;
    }

    public Viewer resolve(HttpServletRequest request, HttpServletResponse response) {
        String ip = request.getRemoteAddr();
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth instanceof JwtAuthenticationToken jwt) return new Viewer("u:" + jwt.getToken().getSubject(), ip);
        String anonymous = anonymousId(request);
        if (anonymous == null) {
            anonymous = newId();
            response.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from(COOKIE, anonymous)
                    .httpOnly(true).secure(secureCookie).sameSite("Lax").path("/api").maxAge(COOKIE_AGE)
                    .build().toString());
        }
        return new Viewer("a:" + anonymous, ip);
    }

    /** 모양이 맞지 않는 값은 없는 것으로 보고 새로 발급한다. */
    private static String anonymousId(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) return null;
        return Arrays.stream(cookies)
                .filter(c -> COOKIE.equals(c.getName()) && COOKIE_VALUE.matcher(c.getValue()).matches())
                .map(Cookie::getValue).findFirst().orElse(null);
    }

    private static String newId() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
