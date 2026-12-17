package com.techzone.identity.interfaces.rest;

import com.techzone.identity.application.EmployeeCommand;
import com.techzone.identity.application.IdentityAuthService;
import com.techzone.identity.interfaces.rest.dto.EmployeeRequest;
import com.techzone.identity.interfaces.rest.dto.IdentityUserResponse;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping({"/api/identity/v1/users", "/api/users"})
public class IdentityUserController {

    private final IdentityAuthService authService;

    public IdentityUserController(IdentityAuthService authService) {
        this.authService = authService;
    }

    @GetMapping("/me")
    public IdentityUserResponse me(@AuthenticationPrincipal Jwt jwt) {
        Long accountId = Long.parseLong(jwt.getSubject());
        return IdentityUserResponse.from(
                authService.getProfile(accountId, jwt.getClaimAsString("scope")));
    }

    @GetMapping("/{id}")
    public IdentityUserResponse getProfile(@PathVariable Long id) {
        return IdentityUserResponse.from(authService.getProfile(id));
    }

    @GetMapping("/by-email")
    public IdentityUserResponse getProfileByEmail(@RequestParam String email) {
        return IdentityUserResponse.from(authService.getProfileByEmail(email));
    }

    @GetMapping
    public List<IdentityUserResponse> listEmployees() {
        return authService.listEmployees().stream()
                .map(IdentityUserResponse::from)
                .toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public IdentityUserResponse createEmployee(@Valid @RequestBody EmployeeRequest request) {
        return IdentityUserResponse.from(authService.createEmployee(command(request)));
    }

    @PutMapping("/{id}")
    public IdentityUserResponse updateEmployee(
            @PathVariable Long id,
            @Valid @RequestBody EmployeeRequest request
    ) {
        return IdentityUserResponse.from(authService.updateEmployee(id, command(request)));
    }

    @PatchMapping("/{id}/status")
    public IdentityUserResponse setEmployeeStatus(
            @PathVariable Long id,
            @RequestBody Map<String, String> body
    ) {
        String status = body == null ? "" : body.getOrDefault("status", "");
        return IdentityUserResponse.from(authService.setEmployeeStatus(id, status));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteEmployee(@PathVariable Long id) {
        authService.deleteEmployee(id);
    }

    private EmployeeCommand command(EmployeeRequest request) {
        return new EmployeeCommand(
                request.email(),
                request.fullName(),
                request.phone(),
                request.password(),
                request.role());
    }
}
