package com.techzone.payment.interfaces.rest.dto;

import com.techzone.payment.domain.model.PageResult;

import java.util.List;
import java.util.function.Function;

public record PageResponse<T>(
        List<T> content,
        int number,
        int size,
        long totalElements,
        int totalPages,
        boolean first,
        boolean last,
        int numberOfElements,
        boolean empty
) {
    public static <S, T> PageResponse<T> from(PageResult<S> page, Function<S, T> mapper) {
        return new PageResponse<>(
                page.content().stream().map(mapper).toList(),
                page.number(),
                page.size(),
                page.totalElements(),
                page.totalPages(),
                page.first(),
                page.last(),
                page.numberOfElements(),
                page.empty()
        );
    }
}
