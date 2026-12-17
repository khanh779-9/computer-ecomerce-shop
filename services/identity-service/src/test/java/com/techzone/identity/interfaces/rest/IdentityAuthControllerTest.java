package com.techzone.identity.interfaces.rest;

import com.techzone.identity.application.AccountProfile;
import com.techzone.identity.application.AuthResult;
import com.techzone.identity.application.IdentityAuthService;
import com.techzone.identity.domain.exception.AccountNotFoundException;
import com.techzone.identity.domain.exception.InvalidCredentialsException;
import com.techzone.identity.interfaces.web.CorrelationIdFilter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;

import static org.hamcrest.Matchers.emptyOrNullString;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class IdentityAuthControllerTest {

    private IdentityAuthService authService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        authService = mock(IdentityAuthService.class);
        mockMvc = MockMvcBuilders
                .standaloneSetup(new IdentityAuthController(authService))
                .setControllerAdvice(new ApiExceptionHandler())
                .addFilters(new CorrelationIdFilter())
                .build();
    }

    @Test
    void loginReturnsAuthContractAndCorrelationId() throws Exception {
        when(authService.login("customer@techzone.vn", "secret")).thenReturn(
                new AuthResult("jwt-token", new AccountProfile(
                        11L, "customer@techzone.vn", "Customer", "0911111111",
                        "Bạc", 100, null, "CUSTOMER", null, null,
                        Instant.parse("2026-01-01T00:00:00Z")
                )));

        mockMvc.perform(post("/api/identity/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Correlation-ID", "identity-contract-123")
                        .content("""
                                {"email":"customer@techzone.vn","password":"secret"}
                                """))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Correlation-ID", "identity-contract-123"))
                .andExpect(jsonPath("$.token").value("jwt-token"))
                .andExpect(jsonPath("$.user.id").value(11))
                .andExpect(jsonPath("$.user.email").value("customer@techzone.vn"))
                .andExpect(jsonPath("$.user.role").value("CUSTOMER"))
                .andExpect(jsonPath("$.user.membershipTier").value("Bạc"));

        verify(authService).login("customer@techzone.vn", "secret");
    }

    @Test
    void invalidLoginMapsToBadRequestWithCorrelationId() throws Exception {
        when(authService.login("customer@techzone.vn", "wrong"))
                .thenThrow(new InvalidCredentialsException("Email hoặc mật khẩu không chính xác"));

        mockMvc.perform(post("/api/identity/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Correlation-ID", "identity-bad-123")
                        .content("""
                                {"email":"customer@techzone.vn","password":"wrong"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(header().string("X-Correlation-ID", "identity-bad-123"))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"))
                .andExpect(jsonPath("$.correlationId").value("identity-bad-123"));
    }

    @Test
    void validationFailureMapsToBadRequest() throws Exception {
        mockMvc.perform(post("/api/identity/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Correlation-ID", "identity-validate-123")
                        .content("""
                                {"email":"not-an-email","password":"secret","fullName":"Name"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void unsafeCorrelationIdIsReplaced() throws Exception {
        when(authService.login("customer@techzone.vn", "secret"))
                .thenThrow(new AccountNotFoundException("missing"));

        mockMvc.perform(post("/api/identity/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Correlation-ID", "unsafe correlation id")
                        .content("""
                                {"email":"customer@techzone.vn","password":"secret"}
                                """))
                .andExpect(status().isNotFound())
                .andExpect(header().string("X-Correlation-ID", not(emptyOrNullString())));
    }
}
