package com.techzone.computer.modules.payment.controller;

import com.techzone.computer.common.security.JwtSubjects;
import com.techzone.computer.modules.payment.dto.VNPayCallbackResponse;
import com.techzone.computer.modules.payment.dto.VNPayPaymentRequest;
import com.techzone.computer.modules.payment.dto.VNPayPaymentResponse;
import com.techzone.computer.modules.payment.service.VNPayService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/payment/vnpay")
public class VNPayController {

    private final VNPayService vnPayService;

    public VNPayController(VNPayService vnPayService) {
        this.vnPayService = vnPayService;
    }

    @PostMapping("/create-payment")
    public VNPayPaymentResponse createPayment(
            @Valid @RequestBody VNPayPaymentRequest req,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @AuthenticationPrincipal Jwt jwt,
            HttpServletRequest request
    ) {
        return vnPayService.createPaymentUrl(
                req, request, JwtSubjects.externalCustomerId(jwt), idempotencyKey);
    }

    @GetMapping("/create-payment/{orderId}")
    public VNPayPaymentResponse createPaymentForOrder(
            @PathVariable Long orderId,
            @RequestParam(required = false) String bankCode,
            @RequestParam(required = false) String accessToken,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @AuthenticationPrincipal Jwt jwt,
            HttpServletRequest request
    ) {
        VNPayPaymentRequest req = new VNPayPaymentRequest(orderId, bankCode, accessToken);
        return vnPayService.createPaymentUrl(
                req, request, JwtSubjects.externalCustomerId(jwt), idempotencyKey);
    }

    @GetMapping("/callback")
    public VNPayCallbackResponse handleCallback(@RequestParam Map<String, String> params) {
        return vnPayService.processCallback(params);
    }

    @GetMapping({"/ipn", "/vnpay-ipn"})
    public com.techzone.computer.modules.payment.dto.VNPayIpnResponse handleIpn(
            @RequestParam Map<String, String> params) {
        return vnPayService.processIpn(params);
    }
}
