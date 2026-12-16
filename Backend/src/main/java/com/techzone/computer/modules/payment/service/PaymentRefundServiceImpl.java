package com.techzone.computer.modules.payment.service;

import com.techzone.computer.modules.payment.dto.PaymentRefundRequestResponse;
import com.techzone.computer.modules.payment.entity.PaymentRefundRequest;
import com.techzone.computer.modules.payment.entity.PaymentRefundStatus;
import com.techzone.computer.modules.payment.entity.PaymentTransaction;
import com.techzone.computer.modules.payment.entity.PaymentTransactionEvent;
import com.techzone.computer.modules.payment.entity.PaymentTransactionStatus;
import com.techzone.computer.modules.payment.repository.PaymentRefundRequestRepository;
import com.techzone.computer.modules.payment.repository.PaymentTransactionEventRepository;
import com.techzone.computer.modules.payment.repository.PaymentTransactionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.NoSuchElementException;

@Service
@RequiredArgsConstructor
public class PaymentRefundServiceImpl implements PaymentRefundService {

    private static final int MAX_REASON_LENGTH = 255;

    private final PaymentRefundRequestRepository refundRequestRepository;
    private final PaymentTransactionRepository paymentTransactionRepository;
    private final PaymentTransactionEventRepository transactionEventRepository;

    @Override
    @Transactional
    public PaymentRefundRequestResponse requestRefund(
            Long orderId,
            Long paymentTransactionId,
            String reason
    ) {
        if (orderId == null) {
            throw new IllegalArgumentException("Thiếu orderId để tạo yêu cầu hoàn tiền");
        }

        Long transactionId = paymentTransactionId;
        if (transactionId == null) {
            transactionId = paymentTransactionRepository
                    .findFirstByOrderIdAndStatusInOrderByIdAsc(
                            orderId,
                            List.of(
                                    PaymentTransactionStatus.SUCCEEDED,
                                    PaymentTransactionStatus.REFUND_REQUIRED))
                    .map(PaymentTransaction::getId)
                    .orElseThrow(() -> new NoSuchElementException(
                            "Không tìm thấy giao dịch thành công cho đơn hàng ID: " + orderId));
        }

        // A refund belongs to one captured transaction. Always lock the ledger
        // row before the refund advisory lock. Provider callbacks already hold
        // this transaction row when they request a refund; using the same order
        // here prevents a deadlock with a concurrent operator refund request.
        Long resolvedTransactionId = transactionId;
        PaymentTransaction transaction = paymentTransactionRepository.findByIdForUpdate(resolvedTransactionId)
                .orElseThrow(() -> new NoSuchElementException(
                        "Không tìm thấy giao dịch thanh toán ID: " + resolvedTransactionId));
        if (!orderId.equals(transaction.getOrderId())) {
            throw new IllegalArgumentException("Giao dịch thanh toán không thuộc đơn hàng cần hoàn tiền");
        }

        // The unique transaction index remains the final database-level guard.
        refundRequestRepository.acquireTransactionLock("payment-refund:" + resolvedTransactionId);

        PaymentRefundRequest existing = refundRequestRepository
                .findByPaymentTransactionId(resolvedTransactionId)
                .orElse(null);
        if (existing != null) {
            if (!orderId.equals(existing.getOrderId())) {
                throw new IllegalArgumentException("Giao dịch thanh toán không thuộc đơn hàng cần hoàn tiền");
            }
            return toResponse(existing);
        }

        PaymentTransactionStatus previousStatus = transaction.getStatus();
        if (previousStatus != PaymentTransactionStatus.SUCCEEDED
                && previousStatus != PaymentTransactionStatus.REFUND_REQUIRED) {
            throw new IllegalStateException(
                    "Giao dịch thanh toán chưa thành công nên không thể tạo yêu cầu hoàn tiền");
        }

        if (previousStatus == PaymentTransactionStatus.SUCCEEDED) {
            transaction.setStatus(PaymentTransactionStatus.REFUND_REQUIRED);
            transaction.setUpdatedAt(Instant.now());
            paymentTransactionRepository.save(transaction);
        }

        String normalizedReason = normalizeReason(reason);
        PaymentRefundRequest request = new PaymentRefundRequest();
        request.setOrderId(orderId);
        request.setPaymentTransactionId(transaction.getId());
        request.setProvider(transaction.getProvider());
        request.setProviderReference(transaction.getProviderReference());
        request.setAmount(transaction.getAmount());
        request.setCurrency(transaction.getCurrency());
        request.setReason(normalizedReason);
        request.setStatus(PaymentRefundStatus.PENDING);
        request.setRequestedAt(Instant.now());
        request.setUpdatedAt(Instant.now());
        PaymentRefundRequest saved = refundRequestRepository.save(request);

        PaymentTransactionEvent audit = new PaymentTransactionEvent();
        audit.setPaymentTransactionId(transaction.getId());
        audit.setEventType("REFUND_REQUESTED");
        audit.setFromStatus(previousStatus.name());
        audit.setToStatus(PaymentTransactionStatus.REFUND_REQUIRED.name());
        audit.setDetails(normalizedReason);
        audit.setCreatedAt(Instant.now());
        transactionEventRepository.save(audit);

        return toResponse(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public List<PaymentRefundRequestResponse> listPendingRefunds() {
        return refundRequestRepository
                .findByStatusOrderByRequestedAtAsc(PaymentRefundStatus.PENDING)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    private String normalizeReason(String reason) {
        String normalized = reason == null || reason.isBlank()
                ? "Payment confirmed after order expiry"
                : reason.trim();
        if (normalized.length() > MAX_REASON_LENGTH) {
            throw new IllegalArgumentException("Lý do hoàn tiền không được vượt quá 255 ký tự");
        }
        return normalized;
    }

    private PaymentRefundRequestResponse toResponse(PaymentRefundRequest request) {
        return new PaymentRefundRequestResponse(
                request.getId(),
                request.getOrderId(),
                request.getPaymentTransactionId(),
                request.getProvider(),
                request.getProviderReference(),
                request.getAmount(),
                request.getCurrency(),
                request.getReason(),
                request.getStatus().name(),
                request.getLastError(),
                request.getRequestedAt(),
                request.getUpdatedAt(),
                request.getCompletedAt()
        );
    }
}
