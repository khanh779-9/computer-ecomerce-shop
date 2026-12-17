package com.techzone.payment.interfaces.rest;

import com.techzone.payment.application.PaymentQueryService;
import com.techzone.payment.interfaces.rest.dto.PageResponse;
import com.techzone.payment.interfaces.rest.dto.PaymentRefundRequestResponse;
import com.techzone.payment.interfaces.rest.dto.PaymentTransactionResponse;
import com.techzone.payment.interfaces.rest.dto.PaymentWebhookEventResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** ADMIN-only read endpoints over the payment ledger and refund queue. */
@RestController
@RequestMapping("/api/payment/v1")
public class PaymentOpsController {

    private final PaymentQueryService queryService;

    public PaymentOpsController(PaymentQueryService queryService) {
        this.queryService = queryService;
    }

    @GetMapping("/transactions")
    public PageResponse<PaymentTransactionResponse> listTransactions(
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return PageResponse.from(
                queryService.getTransactions(status, page, size),
                PaymentTransactionResponse::from);
    }

    @GetMapping("/transactions/{id}")
    public PaymentTransactionResponse getTransaction(@PathVariable Long id) {
        return PaymentTransactionResponse.from(queryService.getTransaction(id));
    }

    @GetMapping("/transactions/order/{orderId}")
    public List<PaymentTransactionResponse> getTransactionsByOrder(@PathVariable Long orderId) {
        return queryService.getTransactionsByOrder(orderId).stream()
                .map(PaymentTransactionResponse::from)
                .toList();
    }

    @GetMapping("/webhooks")
    public PageResponse<PaymentWebhookEventResponse> listWebhooks(
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return PageResponse.from(
                queryService.getWebhooks(status, page, size),
                PaymentWebhookEventResponse::from);
    }

    @GetMapping("/webhooks/{id}")
    public PaymentWebhookEventResponse getWebhook(@PathVariable Long id) {
        return PaymentWebhookEventResponse.from(queryService.getWebhook(id));
    }

    @GetMapping("/refunds/pending")
    public List<PaymentRefundRequestResponse> listPendingRefunds() {
        return queryService.getPendingRefunds().stream()
                .map(PaymentRefundRequestResponse::from)
                .toList();
    }

    @GetMapping("/refunds")
    public PageResponse<PaymentRefundRequestResponse> listRefunds(
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return PageResponse.from(
                queryService.getRefunds(status, page, size),
                PaymentRefundRequestResponse::from);
    }

    @GetMapping("/refunds/{id}")
    public PaymentRefundRequestResponse getRefund(@PathVariable Long id) {
        return PaymentRefundRequestResponse.from(queryService.getRefund(id));
    }
}
