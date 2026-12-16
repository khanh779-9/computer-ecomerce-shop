package com.techzone.computer.modules.payment.service;

import com.techzone.computer.common.exception.IdempotencyConflictException;
import com.techzone.computer.common.idempotency.IdempotencyKeyPolicy;
import com.techzone.computer.common.security.OrderAccessTokenService;
import com.techzone.computer.modules.order.dto.OrderResponse;
import com.techzone.computer.modules.order.dto.PaymentCaptureCommand;
import com.techzone.computer.modules.order.dto.PaymentCaptureResult;
import com.techzone.computer.modules.order.service.OrderService;
import com.techzone.computer.modules.outbox.service.OutboxService;
import com.techzone.computer.modules.payment.config.VNPayConfig;
import com.techzone.computer.modules.payment.dto.VNPayCallbackResponse;
import com.techzone.computer.modules.payment.dto.VNPayIpnResponse;
import com.techzone.computer.modules.payment.dto.VNPayPaymentRequest;
import com.techzone.computer.modules.payment.dto.VNPayPaymentResponse;
import com.techzone.computer.modules.payment.entity.PaymentTransaction;
import com.techzone.computer.modules.payment.entity.PaymentTransactionEvent;
import com.techzone.computer.modules.payment.entity.PaymentTransactionStatus;
import com.techzone.computer.common.exception.PaymentEventProcessingException;
import com.techzone.computer.common.exception.PaymentProviderConfigurationException;
import com.techzone.computer.common.exception.PaymentSessionExpiredException;
import com.techzone.computer.modules.payment.entity.PaymentWebhookEvent;
import com.techzone.computer.modules.payment.entity.PaymentWebhookStatus;
import com.techzone.computer.modules.payment.repository.PaymentTransactionEventRepository;
import com.techzone.computer.modules.payment.repository.PaymentTransactionRepository;
import com.techzone.computer.modules.payment.repository.PaymentWebhookEventRepository;
import com.techzone.computer.modules.payment.service.PaymentRefundService;
import com.techzone.computer.modules.payment.util.VNPayUtil;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.time.Instant;
import java.util.Calendar;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.TimeZone;
import java.util.TreeMap;

@Slf4j
@Service
@RequiredArgsConstructor
public class VNPayServiceImpl implements VNPayService {

    private static final String PROVIDER = "VNPAY";

    private final VNPayConfig vnPayConfig;
    private final OrderService orderService;
    private final OrderAccessTokenService accessTokenService;
    private final PaymentTransactionRepository paymentTransactionRepository;
    private final PaymentWebhookEventRepository webhookEventRepository;
    private final PaymentTransactionEventRepository transactionEventRepository;
    private final OutboxService outboxService;
    private final PaymentRefundService paymentRefundService;

    @Value("${techzone.orders.payment-timeout-minutes:15}")
    private int paymentTimeoutMinutes = 15;

    @Override
    @Transactional(noRollbackFor = PaymentSessionExpiredException.class)
    public VNPayPaymentResponse createPaymentUrl(
            VNPayPaymentRequest req,
            HttpServletRequest request,
            Long customerId,
            String idempotencyKey
    ) {
        OrderResponse authorizedOrder = loadAuthorizedOrder(req, customerId);
        // Re-read under a row lock so expiration cannot race session creation.
        OrderResponse order = orderService.getOrderForPayment(authorizedOrder.id());
        Instant now = Instant.now();
        if (order.paymentMethod() == null || !order.paymentMethod().toLowerCase().contains("vnpay")) {
            throw new IllegalArgumentException("Đơn hàng không sử dụng phương thức thanh toán VNPay");
        }

        String normalizedKey = normalizeIdempotencyKey(idempotencyKey);
        String requestHash = paymentRequestHash(order, req);
        paymentTransactionRepository.acquireIdempotencyLock(
                "payment:" + order.id() + ":" + normalizedKey);

        java.util.Optional<PaymentTransaction> existingTransaction = paymentTransactionRepository
                .findByOrderIdAndIdempotencyKey(order.id(), normalizedKey);
        PaymentTransaction transaction;
        if (existingTransaction.isPresent()) {
            transaction = existingTransaction.get();
        } else {
            ensureOrderPayable(order, now);
            transaction = createTransaction(order, normalizedKey, requestHash);
        }

        if (transaction.getRequestHash() != null
                && !transaction.getRequestHash().equals(requestHash)) {
            throw new IdempotencyConflictException(
                    "Idempotency-Key đã được dùng với nội dung yêu cầu thanh toán khác");
        }

        if (transaction.getStatus() == PaymentTransactionStatus.SUCCEEDED
                || transaction.getStatus() == PaymentTransactionStatus.FAILED
                || transaction.getStatus() == PaymentTransactionStatus.EXPIRED
                || transaction.getStatus() == PaymentTransactionStatus.REFUND_REQUIRED) {
            if (transaction.getPaymentUrl() == null || transaction.getPaymentUrl().isBlank()) {
                throw new IllegalStateException("Phiên thanh toán này đã kết thúc, vui lòng tạo phiên mới");
            }
            // Exact replay must return the original signed URL even after the
            // attempt became terminal. The request hash above still rejects a
            // different payload under the same key.
            return new VNPayPaymentResponse(
                    "SUCCESS",
                    "Đã trả lại phiên thanh toán trước đó",
                    transaction.getPaymentUrl()
            );
        }

        // A non-terminal retry still requires a payable, unexpired order.
        ensureOrderPayable(order, now);

        if (transaction.getExpiresAt() != null && !transaction.getExpiresAt().isAfter(now)) {
            transaction.setStatus(PaymentTransactionStatus.EXPIRED);
            transaction.setCompletedAt(now);
            transaction.setUpdatedAt(now);
            paymentTransactionRepository.save(transaction);
            throw new PaymentSessionExpiredException(
                    "Phiên thanh toán đã hết hạn, vui lòng tạo phiên mới");
        }

        boolean changed = false;
        if (transaction.getRequestHash() == null) {
            transaction.setRequestHash(requestHash);
            changed = true;
        }
        if (transaction.getStatus() == PaymentTransactionStatus.PENDING
                && transaction.getPaymentUrl() != null
                && !transaction.getPaymentUrl().isBlank()) {
            if (changed) {
                transaction.setUpdatedAt(now);
                paymentTransactionRepository.save(transaction);
            }
            return new VNPayPaymentResponse(
                    "SUCCESS",
                    "Khởi tạo URL thanh toán VNPay thành công",
                    transaction.getPaymentUrl()
            );
        }

        if (transaction.getStatus() == null
                || transaction.getStatus() == PaymentTransactionStatus.CREATED) {
            transaction.setStatus(PaymentTransactionStatus.PENDING);
        }
        if (transaction.getExpiresAt() == null) {
            Instant sessionExpiry = now.plusSeconds(paymentTimeoutMinutes * 60L);
            transaction.setExpiresAt(order.paymentDeadlineAt() == null
                    ? sessionExpiry
                    : earliest(sessionExpiry, order.paymentDeadlineAt()));
        } else if (order.paymentDeadlineAt() != null
                && transaction.getExpiresAt().isAfter(order.paymentDeadlineAt())) {
            transaction.setExpiresAt(order.paymentDeadlineAt());
        }
        if (transaction.getCreatedAt() == null) {
            transaction.setCreatedAt(now);
        }

        String paymentUrl = buildPaymentUrl(order, req, request, transaction);
        transaction.setPaymentUrl(paymentUrl);
        transaction.setRequestHash(requestHash);
        transaction.setUpdatedAt(now);
        paymentTransactionRepository.save(transaction);

        return new VNPayPaymentResponse(
                "SUCCESS",
                "Khởi tạo URL thanh toán VNPay thành công",
                paymentUrl
        );
    }

    @Override
    @Transactional
    public VNPayCallbackResponse processCallback(Map<String, String> params) {
        ProviderEventResult result = processProviderEvent(params);
        return new VNPayCallbackResponse(
                result.status(),
                result.message(),
                result.orderId(),
                result.transactionNo(),
                result.bankCode(),
                result.amount(),
                result.responseCode()
        );
    }

    @Override
    @Transactional
    public VNPayIpnResponse processIpn(Map<String, String> params) {
        ProviderEventResult result = processProviderEvent(params);
        return switch (result.status()) {
            case "INVALID_HASH" -> VNPayIpnResponse.invalidChecksum();
            case "ORDER_NOT_FOUND" -> VNPayIpnResponse.orderNotFound();
            case "AMOUNT_MISMATCH" -> VNPayIpnResponse.amountMismatch();
            case "PAYLOAD_CONFLICT" -> VNPayIpnResponse.invalidData();
            case "SUCCESS" -> result.alreadySucceeded()
                    ? VNPayIpnResponse.alreadyConfirmed()
                    : VNPayIpnResponse.success();
            case "FAILED" -> VNPayIpnResponse.success();
            default -> VNPayIpnResponse.unknownError();
        };
    }

    private ProviderEventResult processProviderEvent(Map<String, String> params) {
        String vnpSecureHash = params.get("vnp_SecureHash");
        if (vnpSecureHash == null || vnpSecureHash.isBlank()) {
            return ProviderEventResult.invalidHash("Thiếu chữ ký bảo mật vnp_SecureHash");
        }

        Map<String, String> hashFields = extractHashFields(params);
        String calculatedHash = VNPayUtil.hashAllFields(hashFields, vnPayConfig.getHashSecret());
        if (!constantTimeEquals(calculatedHash, vnpSecureHash)) {
            log.warn("VNPay event rejected: checksum mismatch for vnp_TxnRef={}",
                    params.get("vnp_TxnRef"));
            return ProviderEventResult.invalidHash("Chữ ký bảo mật không khớp (Invalid Checksum)");
        }

        String providerReference = params.get("vnp_TxnRef");
        String responseCode = params.get("vnp_ResponseCode");
        String transactionNo = params.get("vnp_TransactionNo");
        String bankCode = params.get("vnp_BankCode");
        Long amount = parseVnpAmount(params.get("vnp_Amount"));
        String eventKey = eventKey(providerReference, transactionNo, responseCode);
        String semanticPayload = canonicalSemanticPayload(params);
        String payloadHash = sha256(semanticPayload);

        // Serialize duplicate deliveries of the same provider event. The
        // unique event_key constraint remains the final database guard.
        webhookEventRepository.acquireEventLock("payment-webhook:" + eventKey);
        Optional<PaymentWebhookEvent> existingEvent = webhookEventRepository.findByEventKey(eventKey);
        if (existingEvent.isPresent()) {
            PaymentWebhookEvent existing = existingEvent.get();
            if (!sameSemanticPayload(existing, payloadHash)) {
                log.error("VNPay event rejected: event key {} was reused with a different payload",
                        eventKey);
                return ProviderEventResult.payloadConflict(
                        "Sự kiện thanh toán đã tồn tại với nội dung khác nhau");
            }
            return duplicateResult(existing, transactionNo, bankCode, amount, responseCode);
        }

        PaymentWebhookEvent event = new PaymentWebhookEvent();
        event.setEventKey(eventKey);
        event.setProvider(PROVIDER);
        event.setProviderReference(providerReference);
        event.setProviderTransactionNo(transactionNo);
        event.setEventType(responseCode == null || responseCode.isBlank() ? "UNKNOWN" : responseCode);
        event.setPayloadHash(payloadHash);
        event.setPayload(semanticPayload);
        event.setStatus(PaymentWebhookStatus.PROCESSING);
        event.setReceivedAt(Instant.now());
        webhookEventRepository.save(event);

        try {
            PaymentTransaction transaction = resolveTransaction(providerReference, amount, transactionNo, bankCode);
            if (transaction == null) {
                event.setStatus(PaymentWebhookStatus.REJECTED);
                event.setProcessingResult("ORDER_NOT_FOUND");
                event.setErrorMessage("Không tìm thấy đơn hàng hoặc phiên thanh toán");
                webhookEventRepository.save(event);
                return new ProviderEventResult("ORDER_NOT_FOUND",
                        "Không tìm thấy đơn hàng tương ứng với giao dịch",
                        null, transactionNo, bankCode, amount, responseCode, false);
            }

            if (amount == null || !amount.equals(transaction.getAmount())) {
                event.setStatus(PaymentWebhookStatus.REJECTED);
                event.setProcessingResult("AMOUNT_MISMATCH");
                event.setErrorMessage("Số tiền giao dịch không khớp");
                webhookEventRepository.save(event);
                log.error("VNPay event amount mismatch for transaction {} (expected {}, received {})",
                        transaction.getId(), transaction.getAmount(), amount);
                return new ProviderEventResult("AMOUNT_MISMATCH",
                        "Số tiền giao dịch không khớp với đơn hàng",
                        transaction.getOrderId(), transactionNo, bankCode, amount, responseCode, false);
            }

            boolean providerSucceeded = "00".equals(responseCode);
            if (providerSucceeded) {
                return processSuccessfulCapture(
                        transaction,
                        event,
                        transactionNo,
                        bankCode,
                        amount,
                        responseCode);
            }
            return processFailedCapture(
                    transaction,
                    event,
                    transactionNo,
                    bankCode,
                    amount,
                    responseCode);
        } catch (Exception e) {
            // Do not swallow the failure: the surrounding transaction must
            // roll back so the ledger, order state, refund work item and outbox
            // remain atomic. VNPay can then retry this event.
            log.error("VNPay event processing failed for {}", providerReference, e);
            throw new PaymentEventProcessingException(
                    "Không thể xử lý giao dịch VNPay", e);
        }
    }

    private ProviderEventResult processSuccessfulCapture(
            PaymentTransaction unlockedTransaction,
            PaymentWebhookEvent event,
            String transactionNo,
            String bankCode,
            Long amount,
            String responseCode) {
        PaymentTransactionStatus statusBeforeLock = unlockedTransaction.getStatus();
        Instant providerPaidAt = parseProviderPaidAt(event);

        // The order row is locked before the payment transaction row. Expiry,
        // session creation and callbacks all use this same lock order.
        PaymentCaptureResult capture = orderService.applyPaymentCapture(
                unlockedTransaction.getOrderId(),
                new PaymentCaptureCommand(
                        unlockedTransaction.getId(),
                        providerPaidAt,
                        statusBeforeLock == PaymentTransactionStatus.REFUND_REQUIRED));

        PaymentTransaction transaction = lockTransaction(unlockedTransaction.getId());
        PaymentTransactionStatus previousStatus = transaction.getStatus();
        boolean terminalAlready = previousStatus == PaymentTransactionStatus.SUCCEEDED
                || previousStatus == PaymentTransactionStatus.REFUND_REQUIRED;
        boolean refundRequired = capture.disposition()
                != PaymentCaptureResult.PaymentCaptureDisposition.ACCEPTED
                || previousStatus == PaymentTransactionStatus.REFUND_REQUIRED;
        PaymentTransactionStatus nextStatus = refundRequired
                ? PaymentTransactionStatus.REFUND_REQUIRED
                : PaymentTransactionStatus.SUCCEEDED;

        transaction.setProviderTransactionNo(transactionNo);
        transaction.setBankCode(bankCode);
        transaction.setStatus(nextStatus);
        if (providerPaidAt != null) {
            transaction.setProviderPaidAt(providerPaidAt);
        }
        if (transaction.getCompletedAt() == null) {
            transaction.setCompletedAt(Instant.now());
        }
        transaction.setUpdatedAt(Instant.now());
        paymentTransactionRepository.save(transaction);

        if (refundRequired) {
            // This durable work item is created in the same transaction as the
            // capture. It does not depend on an outbox projection.
            paymentRefundService.requestRefund(
                    transaction.getOrderId(),
                    transaction.getId(),
                    capture.disposition()
                            == PaymentCaptureResult.PaymentCaptureDisposition.DUPLICATE_CAPTURE
                            ? "duplicate-payment-capture"
                            : "payment-confirmed-after-order-expiry");
        }

        audit(transaction, event,
                terminalAlready ? "DUPLICATE_PROVIDER_EVENT" : "PROVIDER_EVENT",
                previousStatus == null ? null : previousStatus.name(),
                nextStatus.name(),
                "vnp_ResponseCode=" + responseCode
                        + "; captureDisposition=" + capture.disposition());

        Map<String, Object> payload = new HashMap<>();
        payload.put("orderId", transaction.getOrderId());
        payload.put("paymentTransactionId", transaction.getId());
        payload.put("providerTransactionNo", transactionNo == null ? "" : transactionNo);
        payload.put("providerPaidAt", providerPaidAt == null ? "" : providerPaidAt.toString());
        payload.put("refundRequired", refundRequired);
        outboxService.enqueue(
                "payment-succeeded-" + transaction.getId(),
                "Order",
                transaction.getOrderId().toString(),
                "payment.succeeded",
                payload);

        event.setStatus(PaymentWebhookStatus.PROCESSED);
        event.setProcessingResult("SUCCESS");
        event.setProcessedAt(Instant.now());
        webhookEventRepository.save(event);

        return new ProviderEventResult("SUCCESS",
                "Giao dịch thanh toán qua VNPay thành công",
                transaction.getOrderId(), transactionNo, bankCode, amount, responseCode,
                terminalAlready);
    }

    private ProviderEventResult processFailedCapture(
            PaymentTransaction unlockedTransaction,
            PaymentWebhookEvent event,
            String transactionNo,
            String bankCode,
            Long amount,
            String responseCode) {
        PaymentTransaction transaction = lockTransaction(unlockedTransaction.getId());
        PaymentTransactionStatus previousStatus = transaction.getStatus();
        boolean capturedAlready = previousStatus == PaymentTransactionStatus.SUCCEEDED
                || previousStatus == PaymentTransactionStatus.REFUND_REQUIRED;
        PaymentTransactionStatus nextStatus = capturedAlready
                ? previousStatus
                : PaymentTransactionStatus.FAILED;

        transaction.setProviderTransactionNo(transactionNo);
        transaction.setBankCode(bankCode);
        transaction.setStatus(nextStatus);
        if (!capturedAlready) {
            transaction.setCompletedAt(Instant.now());
        }
        transaction.setUpdatedAt(Instant.now());
        paymentTransactionRepository.save(transaction);

        audit(transaction, event,
                capturedAlready ? "DUPLICATE_PROVIDER_EVENT" : "PROVIDER_EVENT",
                previousStatus == null ? null : previousStatus.name(),
                nextStatus.name(),
                "vnp_ResponseCode=" + responseCode
                        + (capturedAlready ? "; terminal-status-preserved=true" : ""));

        if (!capturedAlready) {
            Map<String, Object> payload = new HashMap<>();
            payload.put("orderId", transaction.getOrderId());
            payload.put("paymentTransactionId", transaction.getId());
            payload.put("reason", "provider-response-" + responseCode);
            // A failed attempt is not authoritative for the whole order. Another
            // attempt may still be active until the order's own deadline.
            outboxService.enqueue(
                    "payment-failed-" + transaction.getId(),
                    "Order",
                    transaction.getOrderId().toString(),
                    "payment.failed",
                    payload);
        }

        event.setStatus(PaymentWebhookStatus.PROCESSED);
        event.setProcessingResult(capturedAlready ? "SUCCESS" : "FAILED");
        event.setProcessedAt(Instant.now());
        webhookEventRepository.save(event);

        if (capturedAlready) {
            return new ProviderEventResult("SUCCESS",
                    "Giao dịch thanh toán qua VNPay thành công",
                    transaction.getOrderId(), transactionNo, bankCode, amount, responseCode, true);
        }
        return new ProviderEventResult("FAILED",
                "Giao dịch không thành công hoặc bị người dùng hủy bỏ (Mã lỗi: " + responseCode + ")",
                transaction.getOrderId(), transactionNo, bankCode, amount, responseCode, false);
    }

    private PaymentTransaction lockTransaction(Long transactionId) {
        return paymentTransactionRepository.findByIdForUpdate(transactionId)
                .orElseThrow(() -> new NoSuchElementException(
                        "Không tìm thấy giao dịch thanh toán ID: " + transactionId));
    }

    private ProviderEventResult duplicateResult(
            PaymentWebhookEvent event,
            String transactionNo,
            String bankCode,
            Long amount,
            String responseCode
    ) {
        String processingResult = event.getProcessingResult();
        if ("SUCCESS".equals(processingResult)) {
            PaymentTransaction transaction = event.getProviderReference() == null
                    ? null
                    : paymentTransactionRepository.findByProviderAndProviderReference(
                            PROVIDER, event.getProviderReference()).orElse(null);
            return new ProviderEventResult("SUCCESS",
                    "Giao dịch thanh toán qua VNPay thành công",
                    transaction == null ? null : transaction.getOrderId(),
                    transactionNo, bankCode, amount, responseCode,
                    transaction != null && (transaction.getStatus() == PaymentTransactionStatus.SUCCEEDED
                            || transaction.getStatus() == PaymentTransactionStatus.REFUND_REQUIRED));
        }
        if ("FAILED".equals(processingResult)) {
            return new ProviderEventResult("FAILED",
                    "Giao dịch không thành công hoặc bị người dùng hủy bỏ",
                    null, transactionNo, bankCode, amount, responseCode, false);
        }
        if ("AMOUNT_MISMATCH".equals(processingResult)) {
            return new ProviderEventResult("AMOUNT_MISMATCH",
                    "Số tiền giao dịch không khớp với đơn hàng",
                    null, transactionNo, bankCode, amount, responseCode, false);
        }
        if ("ORDER_NOT_FOUND".equals(processingResult)) {
            return new ProviderEventResult("ORDER_NOT_FOUND",
                    "Không tìm thấy đơn hàng tương ứng với giao dịch",
                    null, transactionNo, bankCode, amount, responseCode, false);
        }
        return new ProviderEventResult("UNKNOWN",
                "Giao dịch đang được xử lý hoặc không thể xác định kết quả",
                null, transactionNo, bankCode, amount, responseCode, false);
    }

    private PaymentTransaction resolveTransaction(
            String providerReference,
            Long amount,
            String transactionNo,
            String bankCode
    ) {
        if (providerReference == null || providerReference.isBlank()) {
            return null;
        }
        // A provider reference can receive callbacks with different event
        // keys (for example success and a late failure). Lock the reference
        // and the ledger row so those deliveries cannot overwrite each other.
        paymentTransactionRepository.acquireProviderReferenceLock(
                PROVIDER + ":" + providerReference);
        Optional<PaymentTransaction> existing = paymentTransactionRepository
                .findByProviderAndProviderReference(PROVIDER, providerReference);
        if (existing.isPresent()) {
            return existing.get();
        }

        // Transitional support for references created by the previous version.
        Long orderId = parseTxnRefOrderId(providerReference);
        if (orderId == null) {
            return null;
        }
        OrderResponse order;
        try {
            order = orderService.getOrderById(orderId);
        } catch (NoSuchElementException e) {
            return null;
        }
        if (amount != null && !amount.equals(order.total())) {
            return null;
        }

        PaymentTransaction transaction = new PaymentTransaction();
        transaction.setOrderId(order.id());
        transaction.setProvider(PROVIDER);
        transaction.setProviderReference(providerReference);
        transaction.setProviderTransactionNo(transactionNo);
        transaction.setAmount(order.total());
        transaction.setCurrency("VND");
        transaction.setStatus(PaymentTransactionStatus.CREATED);
        transaction.setBankCode(bankCode);
        transaction.setCreatedAt(Instant.now());
        transaction.setUpdatedAt(Instant.now());
        return paymentTransactionRepository.save(transaction);
    }

    private String buildPaymentUrl(
            OrderResponse order,
            VNPayPaymentRequest req,
            HttpServletRequest request,
            PaymentTransaction transaction
    ) {
        if (vnPayConfig.getTmnCode() == null || vnPayConfig.getTmnCode().isBlank()
                || vnPayConfig.getHashSecret() == null || vnPayConfig.getHashSecret().isBlank()) {
            throw new PaymentProviderConfigurationException(
                    "VNPay chưa được cấu hình tmn-code và hash-secret");
        }

        Map<String, String> vnpParams = new HashMap<>();
        vnpParams.put("vnp_Version", "2.1.0");
        vnpParams.put("vnp_Command", "pay");
        vnpParams.put("vnp_TmnCode", vnPayConfig.getTmnCode());
        long amountInSmallUnits;
        try {
            amountInSmallUnits = Math.multiplyExact(order.total(), 100L);
        } catch (ArithmeticException e) {
            throw new IllegalArgumentException(
                    "Tổng tiền đơn hàng vượt quá giới hạn của cổng thanh toán");
        }
        vnpParams.put("vnp_Amount", String.valueOf(amountInSmallUnits));
        vnpParams.put("vnp_CurrCode", "VND");

        String bankCode = normalizeBankCode(req.bankCode());
        if (!bankCode.isBlank()) {
            vnpParams.put("vnp_BankCode", bankCode);
        }

        vnpParams.put("vnp_TxnRef", transaction.getProviderReference());
        vnpParams.put("vnp_OrderInfo", "Thanh toan don hang #" + order.id() + " tai TechZone Computer");
        vnpParams.put("vnp_OrderType", "other");
        vnpParams.put("vnp_Locale", "vn");
        vnpParams.put("vnp_ReturnUrl", vnPayConfig.getReturnUrl());
        vnpParams.put("vnp_IpAddr", extractIpAddress(request));

        Calendar cld = Calendar.getInstance(TimeZone.getTimeZone("Asia/Ho_Chi_Minh"));
        SimpleDateFormat formatter = new SimpleDateFormat("yyyyMMddHHmmss");
        formatter.setTimeZone(TimeZone.getTimeZone("Asia/Ho_Chi_Minh"));
        cld.setTimeInMillis(transaction.getCreatedAt().toEpochMilli());
        vnpParams.put("vnp_CreateDate", formatter.format(cld.getTime()));
        cld.setTimeInMillis(transaction.getExpiresAt().toEpochMilli());
        vnpParams.put("vnp_ExpireDate", formatter.format(cld.getTime()));

        String queryUrl = VNPayUtil.buildQueryUrl(vnpParams);
        String vnpSecureHash = VNPayUtil.hashAllFields(vnpParams, vnPayConfig.getHashSecret());
        return vnPayConfig.getUrl() + "?" + queryUrl + "&vnp_SecureHash=" + vnpSecureHash;
    }

    private void ensureOrderPayable(OrderResponse order, Instant now) {
        if (!"PENDING".equals(order.status()) && !"CONFIRMED".equals(order.status())) {
            throw new IllegalStateException("Đơn hàng không còn ở trạng thái có thể thanh toán");
        }
        if (order.paymentDeadlineAt() != null && !order.paymentDeadlineAt().isAfter(now)) {
            throw new PaymentSessionExpiredException(
                    "Đơn hàng đã hết thời gian thanh toán, vui lòng tạo đơn hàng mới");
        }
    }

    private String paymentRequestHash(OrderResponse order, VNPayPaymentRequest req) {
        String canonical = order.id()
                + "|" + order.total()
                + "|" + normalizeBankCode(req.bankCode());
        return sha256(canonical);
    }

    private String normalizeBankCode(String bankCode) {
        if (bankCode == null || bankCode.isBlank()) {
            return "";
        }
        String normalized = bankCode.trim().toUpperCase();
        if (!normalized.matches("[A-Z0-9]{1,20}")) {
            throw new IllegalArgumentException("Mã ngân hàng VNPay không hợp lệ");
        }
        return normalized;
    }

    private PaymentTransaction createTransaction(
            OrderResponse order,
            String idempotencyKey,
            String requestHash
    ) {
        PaymentTransaction transaction = new PaymentTransaction();
        transaction.setOrderId(order.id());
        transaction.setProvider(PROVIDER);
        transaction.setIdempotencyKey(idempotencyKey);
        transaction.setRequestHash(requestHash);
        transaction.setProviderReference("TZ" + order.id() + "-" + sha256(idempotencyKey).substring(0, 24));
        transaction.setAmount(order.total());
        transaction.setCurrency("VND");
        transaction.setStatus(PaymentTransactionStatus.CREATED);
        Instant now = Instant.now();
        Instant sessionExpiry = now.plusSeconds(paymentTimeoutMinutes * 60L);
        transaction.setExpiresAt(order.paymentDeadlineAt() == null
                ? sessionExpiry
                : earliest(sessionExpiry, order.paymentDeadlineAt()));
        transaction.setCreatedAt(now);
        transaction.setUpdatedAt(Instant.now());
        return paymentTransactionRepository.save(transaction);
    }

    private OrderResponse loadAuthorizedOrder(VNPayPaymentRequest req, Long customerId) {
        if (customerId != null) {
            return orderService.getOrderById(req.orderId(), customerId, false, null);
        }
        if (accessTokenService.verify(req.accessToken(), req.orderId())) {
            return orderService.getOrderById(req.orderId());
        }
        throw new NoSuchElementException("Không tìm thấy đơn hàng ID: " + req.orderId());
    }

    private void audit(
            PaymentTransaction transaction,
            PaymentWebhookEvent webhook,
            String eventType,
            String fromStatus,
            String toStatus,
            String details
    ) {
        PaymentTransactionEvent event = new PaymentTransactionEvent();
        event.setPaymentTransactionId(transaction.getId());
        event.setWebhookEventId(webhook.getId());
        event.setEventType(eventType);
        event.setFromStatus(fromStatus);
        event.setToStatus(toStatus);
        event.setDetails(details);
        event.setCreatedAt(Instant.now());
        transactionEventRepository.save(event);
    }

    private Map<String, String> extractHashFields(Map<String, String> params) {
        Map<String, String> hashFields = new HashMap<>();
        for (Map.Entry<String, String> entry : params.entrySet()) {
            if (entry.getKey().startsWith("vnp_")
                    && !entry.getKey().equals("vnp_SecureHash")
                    && !entry.getKey().equals("vnp_SecureHashType")
                    && entry.getValue() != null && !entry.getValue().isBlank()) {
                hashFields.put(entry.getKey(), entry.getValue());
            }
        }
        return hashFields;
    }

    private Long parseTxnRefOrderId(String txnRef) {
        if (txnRef == null) {
            return null;
        }
        String legacy = txnRef.split("_")[0];
        String modern = txnRef.startsWith("TZ") ? txnRef.substring(2).split("-")[0] : legacy;
        try {
            return Long.parseLong(modern);
        } catch (NumberFormatException e) {
            log.warn("VNPay: unparseable vnp_TxnRef={}", txnRef);
            return null;
        }
    }

    private Instant earliest(Instant first, Instant second) {
        return first.isBefore(second) ? first : second;
    }

    private Long parseVnpAmount(String vnpAmountStr) {
        if (vnpAmountStr == null) {
            return null;
        }
        try {
            long rawAmount = Long.parseLong(vnpAmountStr);
            if (rawAmount < 0 || rawAmount % 100L != 0L) {
                log.warn("VNPay: invalid vnp_Amount={}", vnpAmountStr);
                return null;
            }
            return rawAmount / 100L;
        } catch (NumberFormatException e) {
            log.warn("VNPay: unparseable vnp_Amount={}", vnpAmountStr);
            return null;
        }
    }

    private String normalizeIdempotencyKey(String idempotencyKey) {
        return IdempotencyKeyPolicy.normalize(idempotencyKey, "phiên thanh toán");
    }

    private String eventKey(String providerReference, String transactionNo, String responseCode) {
        String identity = transactionNo != null && !transactionNo.isBlank()
                ? transactionNo
                : String.valueOf(providerReference);
        String key = PROVIDER + ":" + identity + ":" + String.valueOf(responseCode);
        return key.length() <= 160 ? key : sha256(key);
    }

    private String canonicalSemanticPayload(Map<String, String> params) {
        Map<String, String> sorted = new TreeMap<>(params);
        sorted.remove("vnp_SecureHash");
        sorted.remove("vnp_SecureHashType");
        StringBuilder builder = new StringBuilder();
        sorted.forEach((key, value) -> {
            if (builder.length() > 0) {
                builder.append('&');
            }
            builder.append(key).append('=').append(value == null ? "" : value);
        });
        return builder.toString();
    }

    private boolean sameSemanticPayload(PaymentWebhookEvent existing, String payloadHash) {
        if (existing == null || existing.getPayload() == null) {
            return false;
        }
        if (constantTimeEquals(existing.getPayloadHash(), payloadHash)) {
            return true;
        }
        String storedSemantic = semanticPayloadFromStored(existing.getPayload());
        return !storedSemantic.isBlank()
                && constantTimeEquals(sha256(storedSemantic), payloadHash);
    }

    private String semanticPayloadFromStored(String storedPayload) {
        Map<String, String> fields = new TreeMap<>();
        for (String pair : storedPayload.split("&")) {
            int separator = pair.indexOf('=');
            if (separator <= 0) {
                continue;
            }
            String key = pair.substring(0, separator);
            if ("vnp_SecureHash".equals(key) || "vnp_SecureHashType".equals(key)) {
                continue;
            }
            fields.put(key, pair.substring(separator + 1));
        }
        return canonicalSemanticPayload(fields);
    }

    private Instant parseProviderPaidAt(PaymentWebhookEvent event) {
        String payDate = null;
        for (String pair : event.getPayload().split("&")) {
            int separator = pair.indexOf('=');
            if (separator > 0 && "vnp_PayDate".equals(pair.substring(0, separator))) {
                payDate = pair.substring(separator + 1);
                break;
            }
        }
        if (payDate == null || payDate.isBlank()) {
            return event.getReceivedAt() == null ? Instant.now() : event.getReceivedAt();
        }

        SimpleDateFormat formatter = new SimpleDateFormat("yyyyMMddHHmmss");
        formatter.setLenient(false);
        formatter.setTimeZone(TimeZone.getTimeZone("Asia/Ho_Chi_Minh"));
        try {
            return formatter.parse(payDate).toInstant();
        } catch (java.text.ParseException e) {
            log.warn("VNPay: invalid vnp_PayDate={}", payDate);
            return event.getReceivedAt() == null ? Instant.now() : event.getReceivedAt();
        }
    }

    private String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("Không thể tạo hash SHA-256", e);
        }
    }

    private boolean constantTimeEquals(String expected, String received) {
        if (expected == null || received == null) {
            return false;
        }
        return MessageDigest.isEqual(
                expected.toLowerCase().getBytes(StandardCharsets.UTF_8),
                received.toLowerCase().getBytes(StandardCharsets.UTF_8)
        );
    }

    private String extractIpAddress(HttpServletRequest request) {
        // getRemoteAddr() already reflects trusted proxy hops when Tomcat's
        // RemoteIpValve is enabled. Raw forwarding headers are not trusted.
        String ipAddress = request.getRemoteAddr();
        if (ipAddress == null
                || ipAddress.isBlank()
                || "unknown".equalsIgnoreCase(ipAddress)) {
            return "127.0.0.1";
        }
        return ipAddress;
    }

    private record ProviderEventResult(
            String status,
            String message,
            Long orderId,
            String transactionNo,
            String bankCode,
            Long amount,
            String responseCode,
            boolean alreadySucceeded
    ) {
        private static ProviderEventResult invalidHash(String message) {
            return new ProviderEventResult("INVALID_HASH", message,
                    null, null, null, null, null, false);
        }

        private static ProviderEventResult payloadConflict(String message) {
            return new ProviderEventResult("PAYLOAD_CONFLICT", message,
                    null, null, null, null, null, false);
        }
    }
}
