package com.techzone.identity.interfaces.rest;

import com.techzone.identity.application.IdentityAuthService;
import com.techzone.identity.interfaces.rest.dto.IdentityUserResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Service-to-service customer directory. Guarded by InternalApiKeyFilter. */
@RestController
@RequestMapping("/api/identity/v1/internal/customers")
public class InternalCustomerController {

    private final IdentityAuthService authService;

    public InternalCustomerController(IdentityAuthService authService) {
        this.authService = authService;
    }

    @GetMapping("/{id}")
    public IdentityUserResponse getById(@PathVariable Long id) {
        return IdentityUserResponse.from(authService.lookupCustomer(id));
    }

    @GetMapping("/by-email")
    public IdentityUserResponse getByEmail(@RequestParam String email) {
        return IdentityUserResponse.from(authService.lookupCustomerByEmail(email));
    }

    @PostMapping("/{id}/points")
    public IdentityUserResponse awardPoints(
            @PathVariable Long id,
            @Valid @RequestBody PointsRequest request) {
        return IdentityUserResponse.from(authService.awardCustomerPoints(id, request.delta()));
    }

    public record PointsRequest(@NotNull Integer delta) {
    }
}
