package com.techzone.computer.modules.payment.controller;

import com.techzone.computer.modules.payment.dto.PaymentRefundRequestResponse;
import com.techzone.computer.modules.payment.service.PaymentRefundService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/internal/payment/refunds")
@RequiredArgsConstructor
public class PaymentOpsController {

    private final PaymentRefundService paymentRefundService;

    @GetMapping
    public List<PaymentRefundRequestResponse> listPendingRefunds() {
        return paymentRefundService.listPendingRefunds();
    }
}
