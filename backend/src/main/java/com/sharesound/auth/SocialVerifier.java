package com.sharesound.auth;

/** 소셜 제공자 하나의 토큰 검증기. 새 제공자는 구현 클래스 하나로 추가한다. */
public interface SocialVerifier {
    String provider();

    /** 토큰이 올바르지 않으면 {@link AuthException}을 던진다. */
    SocialProfile verify(String token);
}
