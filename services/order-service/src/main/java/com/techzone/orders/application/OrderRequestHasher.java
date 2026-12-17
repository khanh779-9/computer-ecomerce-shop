package com.techzone.orders.application;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Comparator;
import java.util.HexFormat;

public final class OrderRequestHasher {

    private OrderRequestHasher() {
    }

    public static String hash(CreateOrderCommand request) {
        String items = request.items().stream()
                .sorted(Comparator
                        .comparingLong(CreateOrderCommand.OrderItemCommand::productId)
                        .thenComparingInt(CreateOrderCommand.OrderItemCommand::quantity))
                .map(item -> item.productId() + ":" + item.quantity())
                .reduce((left, right) -> left + "|" + right)
                .orElse("");

        String canonical = String.join("\u001f",
                normalize(request.recipientName()),
                normalize(request.phone()),
                normalize(request.address()),
                normalize(request.note()),
                normalize(request.voucherCode()).toUpperCase(),
                normalize(request.paymentMethod()).toLowerCase(),
                items
        );
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Không hỗ trợ thuật toán SHA-256", e);
        }
    }

    private static String normalize(String value) {
        return value == null ? "" : value.trim();
    }
}
