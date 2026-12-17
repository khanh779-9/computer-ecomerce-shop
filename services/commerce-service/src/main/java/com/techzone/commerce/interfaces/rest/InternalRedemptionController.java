package com.techzone.commerce.interfaces.rest;

import com.techzone.commerce.application.VoucherService;
import com.techzone.commerce.domain.model.VoucherValidation;
import com.techzone.commerce.interfaces.rest.dto.ReserveVoucherRequest;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Service-to-service voucher reservation contract used by the Order candidate.
 * Protected by InternalApiKeyFilter; never exposed to browsers by the gateway.
 */
@RestController
@RequestMapping("/api/commerce/v1/internal/redemptions")
public class InternalRedemptionController {

    private final VoucherService voucherService;

    public InternalRedemptionController(VoucherService voucherService) {
        this.voucherService = voucherService;
    }

    @PostMapping("/reserve")
    public VoucherValidation reserve(@RequestBody ReserveVoucherRequest request) {
        return voucherService.reserve(
                request.code(), request.orderAmount(), request.orderId(), request.customerId());
    }

    @PostMapping("/{orderId}/used")
    public void markUsed(@PathVariable Long orderId) {
        voucherService.markUsed(orderId);
    }

    @PostMapping("/{orderId}/release")
    public void release(@PathVariable Long orderId) {
        voucherService.release(orderId);
    }
}
