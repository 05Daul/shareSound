package com.sharesound.common;

/** 오류 응답의 본문. 문서(OpenAPI)의 오류 모양도 이 레코드에서 나온다. */
public record ErrorResponse(String message) {}
