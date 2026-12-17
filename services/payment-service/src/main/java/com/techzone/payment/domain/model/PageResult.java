package com.techzone.payment.domain.model;

import java.util.List;

public record PageResult<T>(List<T> content, int number, int size, long totalElements, int totalPages) {
    public boolean first() {
        return number == 0;
    }

    public boolean last() {
        return number >= totalPages - 1;
    }

    public int numberOfElements() {
        return content.size();
    }

    public boolean empty() {
        return content.isEmpty();
    }
}
