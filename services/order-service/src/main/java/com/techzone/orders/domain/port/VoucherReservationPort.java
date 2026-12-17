package com.techzone.orders.domain.port;

import com.techzone.orders.domain.model.VoucherReservation;

public interface VoucherReservationPort {
    VoucherReservation reserve(String code, long orderAmount, Long orderId, Long customerId);
    void markUsed(Long orderId);
    void release(Long orderId);
}
