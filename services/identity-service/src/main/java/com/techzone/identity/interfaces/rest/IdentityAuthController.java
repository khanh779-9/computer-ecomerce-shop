package com.techzone.identity.interfaces.rest;

import com.techzone.identity.application.IdentityAuthService;
import com.techzone.identity.interfaces.rest.dto.AuthResponse;
import com.techzone.identity.interfaces.rest.dto.LoginRequest;
import com.techzone.identity.interfaces.rest.dto.RegisterRequest;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping({"/api/identity/v1/auth", "/api/auth"})
public class IdentityAuthController {

    private final IdentityAuthService authService;

    public IdentityAuthController(IdentityAuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request) {
        return ResponseEntity.ok(AuthResponse.from(
                authService.login(request.email(), request.password())));
    }

    @PostMapping("/register")
    public ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest request) {
        return ResponseEntity.ok(AuthResponse.from(
                authService.register(
                        request.email(),
                        request.password(),
                        request.fullName(),
                        request.phone()
                )));
    }
}
