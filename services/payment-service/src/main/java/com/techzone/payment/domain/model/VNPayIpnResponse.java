package com.techzone.payment.domain.model;

public record VNPayIpnResponse(String RspCode, String Message) {
    public static VNPayIpnResponse success() {
        return new VNPayIpnResponse("00", "Confirm Success");
    }
    public static VNPayIpnResponse orderNotFound() {
        return new VNPayIpnResponse("01", "Order not found");
    }
    public static VNPayIpnResponse alreadyConfirmed() {
        return new VNPayIpnResponse("02", "Order already confirmed");
    }
    public static VNPayIpnResponse amountMismatch() {
        return new VNPayIpnResponse("04", "Invalid amount");
    }
    public static VNPayIpnResponse invalidChecksum() {
        return new VNPayIpnResponse("97", "Invalid checksum");
    }
    public static VNPayIpnResponse invalidData() {
        return new VNPayIpnResponse("04", "Invalid event data");
    }
    public static VNPayIpnResponse unknownError() {
        return new VNPayIpnResponse("99", "Unknown error");
    }
}
