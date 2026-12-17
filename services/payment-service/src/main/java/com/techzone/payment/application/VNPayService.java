package com.techzone.payment.application;

import com.techzone.payment.domain.exception.PaymentEventProcessingException;
import com.techzone.payment.domain.exception.PaymentIdempotencyConflictException;
import com.techzone.payment.domain.exception.PaymentSessionExpiredException;
import com.techzone.payment.domain.model.OrderPaymentView;
import com.techzone.payment.domain.model.PaymentCaptureOutcome;
import com.techzone.payment.domain.model.PaymentTransaction;
import com.techzone.payment.domain.model.PaymentUrlRequest;
import com.techzone.payment.domain.model.PaymentWebhookEvent;
import com.techzone.payment.domain.model.VNPayCallbackResponse;
import com.techzone.payment.domain.model.VNPayIpnResponse;
import com.techzone.payment.domain.model.VNPayPaymentRequest;
import com.techzone.payment.domain.model.VNPayPaymentResponse;
import com.techzone.payment.domain.port.OrderPaymentPort;
import com.techzone.payment.domain.port.PaymentUrlBuilder;
import com.techzone.payment.domain.port.TransactionRunner;
import com.techzone.payment.domain.repository.PaymentOutboxRepository;
import com.techzone.payment.domain.repository.PaymentRefundRequestRepository;
import com.techzone.payment.domain.repository.PaymentTransactionEventRepository;
import com.techzone.payment.domain.repository.PaymentTransactionRepository;
import com.techzone.payment.domain.repository.PaymentWebhookEventRepository;
import com.techzone.payment.domain.service.VNPaySignature;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.time.Instant;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.TimeZone;
import java.util.TreeMap;
import java.util.regex.Pattern;

/** VNPay payment session, callback and IPN workflow owned by Payment. */
public class VNPayService {

    private static final String PROVIDER = "VNPAY";
    private static final Pattern SAFE_KEY = Pattern.compile("[A-Za-z0-9._:-]{16,128}");

    private final OrderPaymentPort orderPort;
    private final PaymentUrlBuilder urlBuilder;
    private final PaymentTransactionRepository transactionRepository;
    private final PaymentWebhookEventRepository webhookRepository;
    private final PaymentTransactionEventRepository transactionEventRepository;
    private final PaymentRefundRequestRepository refundRepository;
    private final PaymentOutboxRepository outboxRepository;
    private final TransactionRunner transactions;
    private final String hashSecret;
    private final int paymentTimeoutMinutes;

    public VNPayService(
            OrderPaymentPort orderPort,
            PaymentUrlBuilder urlBuilder,
            PaymentTransactionRepository transactionRepository,
            PaymentWebhookEventRepository webhookRepository,
            PaymentTransactionEventRepository transactionEventRepository,
            PaymentRefundRequestRepository refundRepository,
            PaymentOutboxRepository outboxRepository,
            TransactionRunner transactions,
            String hashSecret,
            int paymentTimeoutMinutes
    ) {
        this.orderPort = orderPort;
        this.urlBuilder = urlBuilder;
        this.transactionRepository = transactionRepository;
        this.webhookRepository = webhookRepository;
        this.transactionEventRepository = transactionEventRepository;
        this.refundRepository = refundRepository;
        this.outboxRepository = outboxRepository;
        this.transactions = transactions;
        this.hashSecret = hashSecret == null ? "" : hashSecret;
        this.paymentTimeoutMinutes = paymentTimeoutMinutes;
    }

    public VNPayPaymentResponse createPaymentUrl(
            VNPayPaymentRequest request,
            Long customerId,
            String idempotencyKey,
            String ipAddress
    ) {
        if (request == null || request.orderId() == null) {
            throw new IllegalArgumentException("Thiếu mã đơn hàng");
        }
        CreateOutcome outcome = transactions.inTransaction(() ->
                createInTransaction(request, customerId, idempotencyKey, ipAddress));
        if (outcome.sessionExpired()) {
            throw new PaymentSessionExpiredException(outcome.response().message());
        }
        return outcome.response();
    }

    private CreateOutcome createInTransaction(
            VNPayPaymentRequest request,
            Long customerId,
            String idempotencyKey,
            String ipAddress
    ) {
        boolean hasCustomer = customerId != null;
        boolean hasToken = request.accessToken() != null && !request.accessToken().isBlank();
        if (!hasCustomer && !hasToken) {
            throw new NoSuchElementException("Không tìm thấy đơn hàng ID: " + request.orderId());
        }
        OrderPaymentView authorizedOrder = orderPort
                .findOrderForPayment(request.orderId(), customerId, request.accessToken())
                .orElseThrow(() -> new NoSuchElementException(
                        "Không tìm thấy đơn hàng ID: " + request.orderId()));
        OrderPaymentView order = orderPort.findOrderForPaymentLookup(authorizedOrder.id())
                .orElseThrow(() -> new NoSuchElementException(
                        "Không tìm thấy đơn hàng ID: " + authorizedOrder.id()));
        Instant now = Instant.now();
        if (order.paymentMethod() == null
                || !order.paymentMethod().toLowerCase().contains("vnpay")) {
            throw new IllegalArgumentException("Đơn hàng không sử dụng phương thức thanh toán VNPay");
        }
        if (order.total() == null) {
            throw new IllegalStateException("Đơn hàng chưa có tổng tiền thanh toán");
        }

        String normalizedKey = normalizeIdempotencyKey(idempotencyKey);
        String requestHash = paymentRequestHash(order, request);
        transactionRepository.acquireIdempotencyLock(
                "payment:" + order.id() + ":" + normalizedKey);

        Optional<PaymentTransaction> existing = transactionRepository
                .findByOrderIdAndIdempotencyKey(order.id(), normalizedKey);
        PaymentTransaction transaction;
        if (existing.isPresent()) {
            transaction = existing.get();
        } else {
            ensureOrderPayable(order, now);
            transaction = createTransaction(order, normalizedKey, requestHash, now);
        }

        if (transaction.requestHash() != null && !transaction.requestHash().equals(requestHash)) {
            throw new PaymentIdempotencyConflictException(
                    "Idempotency-Key đã được dùng với nội dung yêu cầu thanh toán khác");
        }

        String status = transaction.status();
        if ("SUCCEEDED".equals(status) || "FAILED".equals(status)
                || "EXPIRED".equals(status) || "REFUND_REQUIRED".equals(status)) {
            if (transaction.paymentUrl() == null || transaction.paymentUrl().isBlank()) {
                throw new IllegalStateException(
                        "Phiên thanh toán này đã kết thúc, vui lòng tạo phiên mới");
            }
            return new CreateOutcome(new VNPayPaymentResponse(
                    "SUCCESS", "Đã trả lại phiên thanh toán trước đó", transaction.paymentUrl()), false);
        }

        ensureOrderPayable(order, now);

        if (transaction.expiresAt() != null && !transaction.expiresAt().isAfter(now)) {
            PaymentTransaction expired = copy(transaction, transaction.requestHash(),
                    transaction.paymentUrl(), transaction.providerTransactionNo(), "EXPIRED",
                    transaction.bankCode(), transaction.expiresAt(), now,
                    transaction.providerPaidAt(), now);
            transactionRepository.update(expired);
            return new CreateOutcome(new VNPayPaymentResponse(
                    "EXPIRED", "Phiên thanh toán đã hết hạn, vui lòng tạo phiên mới", null), true);
        }

        if ("PENDING".equals(status) && transaction.paymentUrl() != null
                && !transaction.paymentUrl().isBlank()) {
            return new CreateOutcome(new VNPayPaymentResponse(
                    "SUCCESS", "Khởi tạo URL thanh toán VNPay thành công",
                    transaction.paymentUrl()), false);
        }

        Instant expiresAt = transaction.expiresAt();
        if (expiresAt == null) {
            Instant sessionExpiry = now.plusSeconds(paymentTimeoutMinutes * 60L);
            expiresAt = order.paymentDeadlineAt() == null
                    ? sessionExpiry
                    : earliest(sessionExpiry, order.paymentDeadlineAt());
        } else if (order.paymentDeadlineAt() != null
                && expiresAt.isAfter(order.paymentDeadlineAt())) {
            expiresAt = order.paymentDeadlineAt();
        }
        Instant createdAt = transaction.createdAt() == null ? now : transaction.createdAt();
        String bankCode = normalizeBankCode(request.bankCode());
        String paymentUrl = urlBuilder.build(new PaymentUrlRequest(
                order.id(), order.total(), transaction.providerReference(), bankCode,
                ipAddress, createdAt, expiresAt));

        PaymentTransaction ready = new PaymentTransaction(
                transaction.id(), transaction.orderId(), transaction.provider(),
                transaction.idempotencyKey(), requestHash, paymentUrl,
                transaction.providerReference(), transaction.providerTransactionNo(),
                transaction.amount(), transaction.currency() == null ? "VND" : transaction.currency(),
                "PENDING", transaction.bankCode(), expiresAt, transaction.completedAt(),
                transaction.providerPaidAt(), createdAt, now);
        transactionRepository.update(ready);

        return new CreateOutcome(new VNPayPaymentResponse(
                "SUCCESS", "Khởi tạo URL thanh toán VNPay thành công", paymentUrl), false);
    }

    public VNPayCallbackResponse processCallback(Map<String, String> params) {
        ProviderEventResult result = transactions.inTransaction(() -> processProviderEvent(params));
        return new VNPayCallbackResponse(
                result.status(), result.message(), result.orderId(),
                result.transactionNo(), result.bankCode(), result.amount(), result.responseCode());
    }

    public VNPayIpnResponse processIpn(Map<String, String> params) {
        ProviderEventResult result;
        try {
            result = transactions.inTransaction(() -> processProviderEvent(params));
        } catch (PaymentEventProcessingException e) {
            return VNPayIpnResponse.unknownError();
        }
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
        String secureHash = params.get("vnp_SecureHash");
        if (secureHash == null || secureHash.isBlank()) {
            return ProviderEventResult.invalidHash("Thiếu chữ ký bảo mật vnp_SecureHash");
        }
        Map<String, String> hashFields = extractHashFields(params);
        String calculatedHash = VNPaySignature.hashAllFields(hashFields, hashSecret);
        if (!constantTimeEquals(calculatedHash, secureHash)) {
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

        webhookRepository.acquireEventLock("payment-webhook:" + eventKey);
        Optional<PaymentWebhookEvent> existingEvent = webhookRepository.findByEventKey(eventKey);
        if (existingEvent.isPresent()) {
            PaymentWebhookEvent existing = existingEvent.get();
            if (!sameSemanticPayload(existing, payloadHash)) {
                return ProviderEventResult.payloadConflict(
                        "Sự kiện thanh toán đã tồn tại với nội dung khác nhau");
            }
            return duplicateResult(existing, transactionNo, bankCode, amount, responseCode);
        }

        Instant now = Instant.now();
        PaymentWebhookEvent event = new PaymentWebhookEvent(
                null, eventKey, PROVIDER, providerReference, transactionNo,
                responseCode == null || responseCode.isBlank() ? "UNKNOWN" : responseCode,
                payloadHash, semanticPayload, "PROCESSING", null, null, now, null);
        event = webhookRepository.insert(event);

        try {
            PaymentTransaction transaction = resolveTransaction(
                    providerReference, amount, transactionNo, bankCode, now);
            if (transaction == null) {
                webhookRepository.update(new PaymentWebhookEvent(
                        event.id(), event.eventKey(), event.provider(), event.providerReference(),
                        event.providerTransactionNo(), event.eventType(), event.payloadHash(),
                        event.payload(), "REJECTED", "ORDER_NOT_FOUND",
                        "Không tìm thấy đơn hàng hoặc phiên thanh toán", event.receivedAt(), null));
                return new ProviderEventResult("ORDER_NOT_FOUND",
                        "Không tìm thấy đơn hàng tương ứng với giao dịch",
                        null, transactionNo, bankCode, amount, responseCode, false);
            }
            if (amount == null || !amount.equals(transaction.amount())) {
                webhookRepository.update(new PaymentWebhookEvent(
                        event.id(), event.eventKey(), event.provider(), event.providerReference(),
                        event.providerTransactionNo(), event.eventType(), event.payloadHash(),
                        event.payload(), "REJECTED", "AMOUNT_MISMATCH",
                        "Số tiền giao dịch không khớp", event.receivedAt(), null));
                return new ProviderEventResult("AMOUNT_MISMATCH",
                        "Số tiền giao dịch không khớp với đơn hàng",
                        transaction.orderId(), transactionNo, bankCode, amount, responseCode, false);
            }
            if ("00".equals(responseCode)) {
                return processSuccessfulCapture(
                        transaction, event, transactionNo, bankCode, amount, responseCode);
            }
            return processFailedCapture(
                    transaction, event, transactionNo, bankCode, amount, responseCode);
        } catch (Exception e) {
            throw new PaymentEventProcessingException("Không thể xử lý giao dịch VNPay", e);
        }
    }

    private ProviderEventResult processSuccessfulCapture(
            PaymentTransaction unlockedTransaction,
            PaymentWebhookEvent event,
            String transactionNo,
            String bankCode,
            Long amount,
            String responseCode
    ) {
        String statusBeforeLock = unlockedTransaction.status();
        Instant providerPaidAt = parseProviderPaidAt(event);

        PaymentCaptureOutcome capture = orderPort.capture(
                unlockedTransaction.orderId(),
                unlockedTransaction.id(),
                providerPaidAt,
                "REFUND_REQUIRED".equals(statusBeforeLock));

        PaymentTransaction transaction = lockTransaction(unlockedTransaction.id());
        String previousStatus = transaction.status();
        boolean terminalAlready = "SUCCEEDED".equals(previousStatus)
                || "REFUND_REQUIRED".equals(previousStatus);
        boolean refundRequired = !capture.accepted()
                || "REFUND_REQUIRED".equals(previousStatus);
        String nextStatus = refundRequired ? "REFUND_REQUIRED" : "SUCCEEDED";
        Instant now = Instant.now();

        PaymentTransaction updated = copy(transaction, transaction.requestHash(),
                transaction.paymentUrl(), transactionNo, nextStatus, bankCode,
                transaction.expiresAt(),
                transaction.completedAt() == null ? now : transaction.completedAt(),
                providerPaidAt == null ? transaction.providerPaidAt() : providerPaidAt,
                now);
        transactionRepository.update(updated);

        if (refundRequired) {
            refundRepository.insertPending(
                    updated.orderId(), updated.id(), PROVIDER, updated.providerReference(),
                    updated.amount(),
                    "DUPLICATE_CAPTURE".equals(capture.disposition())
                            ? "duplicate-payment-capture"
                            : "payment-confirmed-after-order-expiry",
                    now);
        }

        audit(updated, event,
                terminalAlready ? "DUPLICATE_PROVIDER_EVENT" : "PROVIDER_EVENT",
                previousStatus, nextStatus,
                "vnp_ResponseCode=" + responseCode
                        + "; captureDisposition=" + capture.disposition(), now);

        Map<String, Object> payload = new HashMap<>();
        payload.put("orderId", updated.orderId());
        payload.put("paymentTransactionId", updated.id());
        payload.put("providerTransactionNo", transactionNo == null ? "" : transactionNo);
        payload.put("providerPaidAt", providerPaidAt == null ? "" : providerPaidAt.toString());
        payload.put("refundRequired", refundRequired);
        outboxRepository.enqueue(
                "payment-succeeded-" + updated.id(),
                "Order",
                updated.orderId().toString(),
                "payment.succeeded",
                payload,
                null);

        webhookRepository.update(new PaymentWebhookEvent(
                event.id(), event.eventKey(), event.provider(), event.providerReference(),
                event.providerTransactionNo(), event.eventType(), event.payloadHash(),
                event.payload(), "PROCESSED", "SUCCESS", null, event.receivedAt(), now));

        return new ProviderEventResult("SUCCESS",
                "Giao dịch thanh toán qua VNPay thành công",
                updated.orderId(), transactionNo, bankCode, amount, responseCode, terminalAlready);
    }

    private ProviderEventResult processFailedCapture(
            PaymentTransaction unlockedTransaction,
            PaymentWebhookEvent event,
            String transactionNo,
            String bankCode,
            Long amount,
            String responseCode
    ) {
        PaymentTransaction transaction = lockTransaction(unlockedTransaction.id());
        String previousStatus = transaction.status();
        boolean capturedAlready = "SUCCEEDED".equals(previousStatus)
                || "REFUND_REQUIRED".equals(previousStatus);
        String nextStatus = capturedAlready ? previousStatus : "FAILED";
        Instant now = Instant.now();

        PaymentTransaction updated = copy(transaction, transaction.requestHash(),
                transaction.paymentUrl(), transactionNo, nextStatus, bankCode,
                transaction.expiresAt(),
                capturedAlready ? transaction.completedAt() : now,
                transaction.providerPaidAt(), now);
        transactionRepository.update(updated);

        audit(updated, event,
                capturedAlready ? "DUPLICATE_PROVIDER_EVENT" : "PROVIDER_EVENT",
                previousStatus, nextStatus,
                "vnp_ResponseCode=" + responseCode
                        + (capturedAlready ? "; terminal-status-preserved=true" : ""), now);

        if (!capturedAlready) {
            Map<String, Object> payload = new HashMap<>();
            payload.put("orderId", updated.orderId());
            payload.put("paymentTransactionId", updated.id());
            payload.put("reason", "provider-response-" + responseCode);
            outboxRepository.enqueue(
                    "payment-failed-" + updated.id(),
                    "Order",
                    updated.orderId().toString(),
                    "payment.failed",
                    payload,
                    null);
        }

        webhookRepository.update(new PaymentWebhookEvent(
                event.id(), event.eventKey(), event.provider(), event.providerReference(),
                event.providerTransactionNo(), event.eventType(), event.payloadHash(),
                event.payload(), "PROCESSED", capturedAlready ? "SUCCESS" : "FAILED",
                null, event.receivedAt(), now));

        if (capturedAlready) {
            return new ProviderEventResult("SUCCESS",
                    "Giao dịch thanh toán qua VNPay thành công",
                    updated.orderId(), transactionNo, bankCode, amount, responseCode, true);
        }
        return new ProviderEventResult("FAILED",
                "Giao dịch không thành công hoặc bị người dùng hủy bỏ (Mã lỗi: " + responseCode + ")",
                updated.orderId(), transactionNo, bankCode, amount, responseCode, false);
    }

    private PaymentTransaction lockTransaction(Long transactionId) {
        return transactionRepository.findByIdForUpdate(transactionId)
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
        String processingResult = event.processingResult();
        if ("SUCCESS".equals(processingResult)) {
            PaymentTransaction transaction = event.providerReference() == null
                    ? null
                    : transactionRepository.findByProviderAndProviderReference(
                            PROVIDER, event.providerReference()).orElse(null);
            return new ProviderEventResult("SUCCESS",
                    "Giao dịch thanh toán qua VNPay thành công",
                    transaction == null ? null : transaction.orderId(),
                    transactionNo, bankCode, amount, responseCode,
                    transaction != null && ("SUCCEEDED".equals(transaction.status())
                            || "REFUND_REQUIRED".equals(transaction.status())));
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
            String bankCode,
            Instant now
    ) {
        if (providerReference == null || providerReference.isBlank()) {
            return null;
        }
        transactionRepository.acquireProviderReferenceLock(PROVIDER + ":" + providerReference);
        Optional<PaymentTransaction> existing = transactionRepository
                .findByProviderAndProviderReference(PROVIDER, providerReference);
        if (existing.isPresent()) {
            return existing.get();
        }
        Long orderId = parseTxnRefOrderId(providerReference);
        if (orderId == null) {
            return null;
        }
        OrderPaymentView order = orderPort.findOrderForPaymentLookup(orderId).orElse(null);
        if (order == null) {
            return null;
        }
        if (amount != null && !amount.equals(order.total())) {
            return null;
        }
        PaymentTransaction transaction = new PaymentTransaction(
                null, order.id(), PROVIDER, null, null, null,
                providerReference, transactionNo, order.total(), "VND", "CREATED",
                bankCode, null, null, null, now, now);
        return transactionRepository.insert(transaction);
    }

    private void ensureOrderPayable(OrderPaymentView order, Instant now) {
        if (!"PENDING".equals(order.status()) && !"CONFIRMED".equals(order.status())) {
            throw new IllegalStateException("Đơn hàng không còn ở trạng thái có thể thanh toán");
        }
        if (order.paymentDeadlineAt() != null && !order.paymentDeadlineAt().isAfter(now)) {
            throw new PaymentSessionExpiredException(
                    "Đơn hàng đã hết thời gian thanh toán, vui lòng tạo đơn hàng mới");
        }
    }

    private String paymentRequestHash(OrderPaymentView order, VNPayPaymentRequest request) {
        return sha256(order.id() + "|" + order.total() + "|" + normalizeBankCode(request.bankCode()));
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
            OrderPaymentView order,
            String idempotencyKey,
            String requestHash,
            Instant now
    ) {
        Instant sessionExpiry = now.plusSeconds(paymentTimeoutMinutes * 60L);
        Instant expiresAt = order.paymentDeadlineAt() == null
                ? sessionExpiry
                : earliest(sessionExpiry, order.paymentDeadlineAt());
        return transactionRepository.insert(new PaymentTransaction(
                null,
                order.id(),
                PROVIDER,
                idempotencyKey,
                requestHash,
                null,
                "TZ" + order.id() + "-" + sha256(idempotencyKey).substring(0, 24),
                null,
                order.total(),
                "VND",
                "CREATED",
                null,
                expiresAt,
                null,
                null,
                now,
                now
        ));
    }

    private void audit(
            PaymentTransaction transaction,
            PaymentWebhookEvent webhook,
            String eventType,
            String fromStatus,
            String toStatus,
            String details,
            Instant now
    ) {
        transactionEventRepository.insert(
                transaction.id(), webhook.id(), eventType, fromStatus, toStatus, details, now);
    }

    private PaymentTransaction copy(
            PaymentTransaction t,
            String requestHash,
            String paymentUrl,
            String providerTransactionNo,
            String status,
            String bankCode,
            Instant expiresAt,
            Instant completedAt,
            Instant providerPaidAt,
            Instant updatedAt
    ) {
        return new PaymentTransaction(
                t.id(), t.orderId(), t.provider(), t.idempotencyKey(), requestHash, paymentUrl,
                t.providerReference(), providerTransactionNo, t.amount(), t.currency(), status,
                bankCode, expiresAt, completedAt, providerPaidAt, t.createdAt(), updatedAt);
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
            return null;
        }
    }

    private Instant earliest(Instant first, Instant second) {
        return first.isBefore(second) ? first : second;
    }

    private Long parseVnpAmount(String value) {
        if (value == null) {
            return null;
        }
        try {
            long raw = Long.parseLong(value);
            if (raw < 0 || raw % 100L != 0L) {
                return null;
            }
            return raw / 100L;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private String normalizeIdempotencyKey(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Thiếu Idempotency-Key cho phiên thanh toán");
        }
        String normalized = value.trim();
        if (normalized.length() < 16 || normalized.length() > 128) {
            throw new IllegalArgumentException(
                    "Idempotency-Key phải dài từ 16 đến 128 ký tự");
        }
        if (!SAFE_KEY.matcher(normalized).matches()) {
            throw new IllegalArgumentException(
                    "Idempotency-Key chỉ được chứa chữ, số và các ký tự . _ : -");
        }
        return normalized;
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
        if (existing == null || existing.payload() == null) {
            return false;
        }
        if (constantTimeEquals(existing.payloadHash(), payloadHash)) {
            return true;
        }
        String storedSemantic = semanticPayloadFromStored(existing.payload());
        return !storedSemantic.isBlank() && constantTimeEquals(sha256(storedSemantic), payloadHash);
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
        for (String pair : event.payload().split("&")) {
            int separator = pair.indexOf('=');
            if (separator > 0 && "vnp_PayDate".equals(pair.substring(0, separator))) {
                payDate = pair.substring(separator + 1);
                break;
            }
        }
        if (payDate == null || payDate.isBlank()) {
            return event.receivedAt() == null ? Instant.now() : event.receivedAt();
        }
        SimpleDateFormat formatter = new SimpleDateFormat("yyyyMMddHHmmss");
        formatter.setLenient(false);
        formatter.setTimeZone(TimeZone.getTimeZone("Asia/Ho_Chi_Minh"));
        try {
            return formatter.parse(payDate).toInstant();
        } catch (ParseException e) {
            return event.receivedAt() == null ? Instant.now() : event.receivedAt();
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
                received.toLowerCase().getBytes(StandardCharsets.UTF_8));
    }

    private record CreateOutcome(VNPayPaymentResponse response, boolean sessionExpired) {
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
