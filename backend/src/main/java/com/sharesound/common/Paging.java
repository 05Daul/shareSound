package com.sharesound.common;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

public final class Paging {
    public static final int MAX_PAGE_SIZE = 50;

    private Paging() {}

    /** 최신순(같은 시각이면 id가 큰 순). 쪽은 0 이상, 크기는 1~50으로 맞춘다. */
    public static PageRequest newestFirst(int page, int size) {
        return PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), MAX_PAGE_SIZE),
                Sort.by(Sort.Direction.DESC, "createdAt", "id"));
    }
}
