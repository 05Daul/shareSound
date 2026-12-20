package com.sharesound.common;

import jakarta.validation.constraints.NotNull;
import java.util.List;

public record PageResponse<T>(@NotNull List<T> items, int page, int size, long totalItems) {}
