package com.techzone.computer.modules.payment.service;

import com.techzone.computer.modules.payment.dto.PaymentRefundRequestResponse;

import java.util.List;

public interface PaymentRefundService {

    PaymentRefundRequestResponse requestRefund(Long orderId, Long paymentTransactionId, String reason);

    List<PaymentRefundRequestResponse> listPendingRefunds();
}
