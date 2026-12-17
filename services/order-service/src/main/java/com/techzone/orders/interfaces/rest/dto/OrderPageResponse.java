package com.techzone.orders.interfaces.rest.dto;

import com.techzone.orders.domain.model.Order;
import com.techzone.orders.domain.model.PageResult;

import java.util.List;

public record OrderPageResponse(
        List<OrderResponse> content,
        int number,
        int size,
        long totalElements,
        int totalPages,
        boolean first,
        boolean last,
        int numberOfElements,
        boolean empty
) {
    public static OrderPageResponse from(PageResult<Order> page) {
        return new OrderPageResponse(
                page.content().stream().map(order -> OrderResponse.from(order, null)).toList(),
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
