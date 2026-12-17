package com.techzone.identity.interfaces.rest;

import com.techzone.identity.application.AddressService;
import com.techzone.identity.application.AddressService.AddressCommand;
import com.techzone.identity.interfaces.rest.dto.AddressRequest;
import com.techzone.identity.interfaces.rest.dto.AddressResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@RestController
@RequestMapping({"/api/identity/v1/addresses", "/api/users/me/addresses"})
public class AddressController {

    private final AddressService addressService;

    public AddressController(AddressService addressService) {
        this.addressService = addressService;
    }

    @GetMapping
    public ResponseEntity<List<AddressResponse>> list(@AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(addressService.listMine(customerId(jwt)).stream()
                .map(AddressResponse::from).toList());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AddressResponse create(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody AddressRequest req) {
        return AddressResponse.from(addressService.create(customerId(jwt), command(req)));
    }

    @PutMapping("/{id}")
    public AddressResponse update(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long id,
            @Valid @RequestBody AddressRequest req) {
        return AddressResponse.from(addressService.update(customerId(jwt), id, command(req)));
    }

    @PatchMapping("/{id}/default")
    public AddressResponse setDefault(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long id) {
        return AddressResponse.from(addressService.setDefault(customerId(jwt), id));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        addressService.delete(customerId(jwt), id);
    }

    private AddressCommand command(AddressRequest req) {
        return new AddressCommand(
                req.recipientName(), req.phone(), req.addressLine(), req.label(),
                req.province(), req.district(), req.ward(), req.isDefault());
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
