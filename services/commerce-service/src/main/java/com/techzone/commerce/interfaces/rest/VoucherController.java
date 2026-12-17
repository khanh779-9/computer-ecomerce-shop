package com.techzone.commerce.interfaces.rest;

import com.techzone.commerce.application.VoucherService;
import com.techzone.commerce.interfaces.rest.dto.VoucherResponse;
import com.techzone.commerce.interfaces.rest.dto.VoucherUpsertRequest;
import com.techzone.commerce.domain.model.VoucherValidation;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping({"/api/commerce/v1/vouchers", "/api/vouchers"})
public class VoucherController {

    private final VoucherService voucherService;

    public VoucherController(VoucherService voucherService) {
        this.voucherService = voucherService;
    }

    @GetMapping
    public ResponseEntity<List<VoucherResponse>> getActiveVouchers() {
        return ResponseEntity.ok(voucherService.getActiveVouchers().stream()
                .map(VoucherResponse::from).toList());
    }

    @GetMapping("/validate")
    public ResponseEntity<VoucherValidation> validateVoucher(
            @RequestParam String code,
            @RequestParam(defaultValue = "0") Long orderAmount) {
        return ResponseEntity.ok(voucherService.validate(code, orderAmount));
    }

    @GetMapping("/admin/all")
    public ResponseEntity<List<VoucherResponse>> getAllVouchers() {
        return ResponseEntity.ok(voucherService.getAllVouchers().stream()
                .map(VoucherResponse::from).toList());
    }

    @PostMapping("/admin")
    @ResponseStatus(HttpStatus.CREATED)
    public VoucherResponse create(@Valid @RequestBody VoucherUpsertRequest req) {
        return VoucherResponse.from(voucherService.create(
                req.code(), req.description(), req.discountAmount(), req.discountPercent(),
                req.minOrderAmount(), req.isFreeShip(), req.isActive(), req.startsAt(),
                req.expiresAt(), req.maxUsage(), req.maxUsagePerCustomer()));
    }

    @PutMapping("/admin/{id}")
    public VoucherResponse update(@PathVariable Long id, @Valid @RequestBody VoucherUpsertRequest req) {
        return VoucherResponse.from(voucherService.update(
                id, req.code(), req.description(), req.discountAmount(), req.discountPercent(),
                req.minOrderAmount(), req.isFreeShip(), req.isActive(), req.startsAt(),
                req.expiresAt(), req.maxUsage(), req.maxUsagePerCustomer()));
    }

    @PatchMapping("/admin/{id}/status")
    public VoucherResponse setActive(@PathVariable Long id, @RequestBody Map<String, Boolean> body) {
        return VoucherResponse.from(voucherService.setActive(id, body.getOrDefault("isActive", true)));
    }

    @DeleteMapping("/admin/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        voucherService.delete(id);
    }
}
