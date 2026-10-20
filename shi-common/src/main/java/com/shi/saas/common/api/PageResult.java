package com.shi.saas.common.api;

import java.util.List;
import java.util.function.Function;

/** 分页响应。page 从 1 开始。 */
public record PageResult<T>(List<T> records, long total, long page, long size) {

    public <R> PageResult<R> map(Function<? super T, ? extends R> mapper) {
        return new PageResult<>(records.stream().<R>map(mapper).toList(), total, page, size);
    }
}
