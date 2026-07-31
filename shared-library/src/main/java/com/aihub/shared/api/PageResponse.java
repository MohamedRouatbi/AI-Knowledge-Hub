package com.aihub.shared.api;

import java.util.List;
import java.util.function.Function;

/**
 * Envelope for paginated results.
 *
 * <p>Deliberately not Spring's {@code Page}: that type's JSON shape is tied to
 * its internals and has changed across Spring versions, which would leak into
 * the frontend contract. This record is ours and is stable.
 */
public record PageResponse<T>(
        List<T> content,
        int page,
        int size,
        long totalElements,
        int totalPages,
        boolean first,
        boolean last) {

    public PageResponse {
        content = content == null ? List.of() : List.copyOf(content);
    }

    public static <T> PageResponse<T> of(List<T> content, int page, int size, long totalElements) {
        int totalPages = size <= 0 ? 0 : (int) Math.ceil((double) totalElements / size);
        return new PageResponse<>(
                content,
                page,
                size,
                totalElements,
                totalPages,
                page == 0,
                page >= totalPages - 1);
    }

    /** Maps the payload while preserving pagination metadata. */
    public <R> PageResponse<R> map(Function<? super T, ? extends R> mapper) {
        return new PageResponse<>(
                content.stream().<R>map(mapper).toList(),
                page, size, totalElements, totalPages, first, last);
    }
}
