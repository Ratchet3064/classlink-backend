package me.asell.classlink.common;

import java.util.List;
import java.util.function.Function;
import org.springframework.data.domain.Page;

/** One page of a long list. {@code page} counts from 0. */
public record PageResponse<T>(List<T> items, int page, int totalPages, long totalItems) {

    public static <E, T> PageResponse<T> of(Page<E> page, Function<E, T> toDto) {
        return new PageResponse<>(page.getContent().stream().map(toDto).toList(),
                page.getNumber(), page.getTotalPages(), page.getTotalElements());
    }
}
