package com.techzone.payment.infrastructure.vnpay;

import com.techzone.payment.domain.exception.PaymentProviderConfigurationException;
import com.techzone.payment.domain.model.PaymentUrlRequest;
import com.techzone.payment.domain.port.PaymentUrlBuilder;
import com.techzone.payment.domain.service.VNPaySignature;
import com.techzone.payment.infrastructure.config.VNPayProperties;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.HashMap;
import java.util.Map;
import java.util.TimeZone;

public class VNPayUrlBuilder implements PaymentUrlBuilder {

    private final VNPayProperties properties;

    public VNPayUrlBuilder(VNPayProperties properties) {
        this.properties = properties;
    }

    @Override
    public String build(PaymentUrlRequest request) {
        if (properties.getTmnCode() == null || properties.getTmnCode().isBlank()
                || properties.getHashSecret() == null || properties.getHashSecret().isBlank()) {
            throw new PaymentProviderConfigurationException(
                    "VNPay chưa được cấu hình tmn-code và hash-secret");
        }

        Map<String, String> vnpParams = new HashMap<>();
        vnpParams.put("vnp_Version", "2.1.0");
        vnpParams.put("vnp_Command", "pay");
        vnpParams.put("vnp_TmnCode", properties.getTmnCode());
        long amountInSmallUnits;
        try {
            amountInSmallUnits = Math.multiplyExact(request.total(), 100L);
        } catch (ArithmeticException e) {
            throw new IllegalArgumentException(
                    "Tổng tiền đơn hàng vượt quá giới hạn của cổng thanh toán");
        }
        vnpParams.put("vnp_Amount", String.valueOf(amountInSmallUnits));
        vnpParams.put("vnp_CurrCode", "VND");
        if (request.bankCode() != null && !request.bankCode().isBlank()) {
            vnpParams.put("vnp_BankCode", request.bankCode());
        }
        vnpParams.put("vnp_TxnRef", request.providerReference());
        vnpParams.put("vnp_OrderInfo", "Thanh toan don hang #" + request.orderId() + " tai TechZone Computer");
        vnpParams.put("vnp_OrderType", "other");
        vnpParams.put("vnp_Locale", "vn");
        vnpParams.put("vnp_ReturnUrl", properties.getReturnUrl());
        vnpParams.put("vnp_IpAddr", request.ipAddress());

        Calendar cld = Calendar.getInstance(TimeZone.getTimeZone("Asia/Ho_Chi_Minh"));
        SimpleDateFormat formatter = new SimpleDateFormat("yyyyMMddHHmmss");
        formatter.setTimeZone(TimeZone.getTimeZone("Asia/Ho_Chi_Minh"));
        cld.setTimeInMillis(request.createdAt().toEpochMilli());
        vnpParams.put("vnp_CreateDate", formatter.format(cld.getTime()));
        cld.setTimeInMillis(request.expiresAt().toEpochMilli());
        vnpParams.put("vnp_ExpireDate", formatter.format(cld.getTime()));

        String queryUrl = VNPayUtil.buildQueryUrl(vnpParams);
        String secureHash = VNPayUtil.hashAllFields(vnpParams, properties.getHashSecret());
        return properties.getUrl() + "?" + queryUrl + "&vnp_SecureHash=" + secureHash;
    }
}
