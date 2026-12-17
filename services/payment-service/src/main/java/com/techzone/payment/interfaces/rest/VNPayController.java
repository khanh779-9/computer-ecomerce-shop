package com.techzone.payment.interfaces.rest;

import com.techzone.payment.application.VNPayService;
import com.techzone.payment.domain.model.VNPayCallbackResponse;
import com.techzone.payment.domain.model.VNPayIpnResponse;
import com.techzone.payment.domain.model.VNPayPaymentRequest;
import com.techzone.payment.domain.model.VNPayPaymentResponse;
import com.techzone.payment.interfaces.rest.dto.VNPayPaymentRequestDto;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** VNPay session creation, browser callback and IPN endpoints. */
@RestController
@RequestMapping({"/api/payment/v1/vnpay", "/api/payment/vnpay"})
public class VNPayController {

    private final VNPayService vnPayService;

    public VNPayController(VNPayService vnPayService) {
        this.vnPayService = vnPayService;
    }

    @PostMapping("/create-payment")
    public VNPayPaymentResponse createPayment(
            @Valid @RequestBody VNPayPaymentRequestDto req,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @AuthenticationPrincipal Jwt jwt,
            HttpServletRequest request
    ) {
        return vnPayService.createPaymentUrl(
                new VNPayPaymentRequest(req.orderId(), req.bankCode(), req.accessToken()),
                externalCustomerId(jwt), idempotencyKey, request.getRemoteAddr());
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
        return vnPayService.createPaymentUrl(
                new VNPayPaymentRequest(orderId, bankCode, accessToken),
                externalCustomerId(jwt), idempotencyKey, request.getRemoteAddr());
    }

    @GetMapping("/callback")
    public VNPayCallbackResponse handleCallback(@RequestParam Map<String, String> params) {
        return vnPayService.processCallback(params);
    }

    @GetMapping({"/ipn", "/vnpay-ipn"})
    public VNPayIpnResponse handleIpn(@RequestParam Map<String, String> params) {
        return vnPayService.processIpn(params);
    }

    private Long externalCustomerId(Jwt jwt) {
        if (jwt == null || !"external".equals(jwt.getClaimAsString("scope"))) {
            return null;
        }
        try {
            return Long.parseLong(jwt.getSubject());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
