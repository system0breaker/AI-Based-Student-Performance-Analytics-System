package com.analytics.sps.dto;

import java.util.List;

public record PageDto<T>(
        List<T> content,
        int page,
        int size,
        long totalElements,
        int totalPages) {

    public static <T> PageDto<T> of(List<T> all, int page, int size) {
        int from = Math.min(page * size, all.size());
        int to = Math.min(from + size, all.size());
        int pages = (int) Math.ceil(all.size() / (double) size);
        return new PageDto<>(all.subList(from, to), page, size, all.size(), pages);
    }
}
