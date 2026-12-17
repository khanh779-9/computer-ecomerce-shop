package com.techzone.engagement.interfaces.rest;

import com.techzone.engagement.application.WarrantyService;
import com.techzone.engagement.interfaces.rest.dto.AdminWarrantyRowResponse;
import com.techzone.engagement.interfaces.rest.dto.ClaimStatusRequest;
import com.techzone.engagement.interfaces.rest.dto.RepairEventRequest;
import com.techzone.engagement.interfaces.rest.dto.SerialRegisterRequest;
import com.techzone.engagement.interfaces.rest.dto.WarrantyClaimRequest;
import com.techzone.engagement.interfaces.rest.dto.WarrantyLookupResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@RestController
@RequestMapping({"/api/engagement/v1/warranty", "/api/warranty"})
public class WarrantyController {

    private final WarrantyService warrantyService;

    public WarrantyController(WarrantyService warrantyService) {
        this.warrantyService = warrantyService;
    }

    @GetMapping("/lookup")
    public ResponseEntity<List<WarrantyLookupResponse>> lookup(
            @RequestParam("q") String query) {
        return ResponseEntity.ok(warrantyService.lookup(query).stream()
                .map(WarrantyLookupResponse::from).toList());
    }

    @GetMapping("/my-warranties")
    public ResponseEntity<List<WarrantyLookupResponse>> myWarranties(
            @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(warrantyService.myWarranties(customerId(jwt)).stream()
                .map(WarrantyLookupResponse::from).toList());
    }

    @PostMapping("/claims")
    @ResponseStatus(HttpStatus.CREATED)
    public WarrantyLookupResponse createClaim(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody WarrantyClaimRequest req) {
        return WarrantyLookupResponse.from(warrantyService.createClaim(
                customerId(jwt), req.serialNumber(), req.issue()));
    }

    @GetMapping("/admin/warranties")
    public ResponseEntity<List<AdminWarrantyRowResponse>> adminList() {
        return ResponseEntity.ok(warrantyService.adminListWarranties().stream()
                .map(AdminWarrantyRowResponse::from).toList());
    }

    @PostMapping("/admin/serials")
    @ResponseStatus(HttpStatus.CREATED)
    public AdminWarrantyRowResponse adminRegisterSerial(
            @Valid @RequestBody SerialRegisterRequest req) {
        return AdminWarrantyRowResponse.from(warrantyService.adminRegisterSerial(
                req.productId(), req.serialNumber(), req.warrantyMonths(),
                req.customerEmail(), req.orderId()));
    }

    @PatchMapping("/admin/claims/{id}/status")
    public AdminWarrantyRowResponse adminUpdateClaimStatus(
            @PathVariable Long id,
            @Valid @RequestBody ClaimStatusRequest req) {
        return AdminWarrantyRowResponse.from(
                warrantyService.adminUpdateClaimStatus(id, req.status()));
    }

    @PostMapping("/admin/claims/{id}/events")
    @ResponseStatus(HttpStatus.CREATED)
    public AdminWarrantyRowResponse adminAddRepairEvent(
            @PathVariable Long id,
            @Valid @RequestBody RepairEventRequest req) {
        return AdminWarrantyRowResponse.from(warrantyService.adminAddRepairEvent(
                id, req.title(), req.description(), req.completed()));
    }

    private Long customerId(Jwt jwt) {
        try {
            return Long.parseLong(jwt.getSubject());
        } catch (RuntimeException e) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                    "Vui lòng đăng nhập bằng tài khoản khách hàng");
        }
    }
}
