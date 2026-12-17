package com.techzone.identity.application;

import com.techzone.identity.domain.exception.AccountLockedException;
import com.techzone.identity.domain.exception.EmailAlreadyRegisteredException;
import com.techzone.identity.domain.exception.InvalidCredentialsException;
import com.techzone.identity.domain.model.AccountType;
import com.techzone.identity.domain.model.IdentityAccount;
import com.techzone.identity.domain.model.NewCustomerAccount;
import com.techzone.identity.domain.port.PasswordHasher;
import com.techzone.identity.domain.port.TokenIssuer;
import com.techzone.identity.domain.repository.IdentityAccountRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class IdentityAuthServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-16T03:00:00Z");

    @Mock
    private IdentityAccountRepository repository;
    @Mock
    private PasswordHasher passwordHasher;
    @Mock
    private TokenIssuer tokenIssuer;

    private IdentityAuthService service;

    @BeforeEach
    void setUp() {
        service = new IdentityAuthService(
                repository,
                passwordHasher,
                tokenIssuer,
                Clock.fixed(NOW, ZoneOffset.UTC)
        );
    }

    @Test
    void customerLoginIssuesExternalTokenAndCustomerRole() {
        IdentityAccount customer = customer(11L, "customer@techzone.vn", "hash");
        when(repository.findInternalByEmail("customer@techzone.vn")).thenReturn(Optional.empty());
        when(repository.findCustomerByEmail("customer@techzone.vn")).thenReturn(Optional.of(customer));
        when(passwordHasher.matches("secret", "hash")).thenReturn(true);
        when(tokenIssuer.issue(11L, "customer@techzone.vn", "CUSTOMER", "external"))
                .thenReturn("customer-token");

        AuthResult result = service.login("customer@techzone.vn", "secret");

        assertEquals("customer-token", result.token());
        assertEquals("CUSTOMER", result.profile().role());
        assertEquals("Bạc", result.profile().membershipTier());
        assertNull(result.profile().status());
        assertNull(result.profile().lastLoginAt());
    }

    @Test
    void internalLoginUpdatesLastLoginAndIssuesInternalToken() {
        IdentityAccount admin = internal(1L, "admin@techzone.vn", "hash", "ADMIN", "ACTIVE");
        when(repository.findInternalByEmail("admin@techzone.vn")).thenReturn(Optional.of(admin));
        when(passwordHasher.matches("secret", "hash")).thenReturn(true);
        when(tokenIssuer.issue(1L, "admin@techzone.vn", "ADMIN", "internal"))
                .thenReturn("admin-token");

        AuthResult result = service.login("admin@techzone.vn", "secret");

        verify(repository).updateInternalLastLogin(1L, NOW);
        assertEquals("admin-token", result.token());
        assertEquals("ADMIN", result.profile().role());
        assertEquals(NOW, result.profile().lastLoginAt());
        assertEquals("ACTIVE", result.profile().status());
    }

    @Test
    void lockedInternalAccountIsRejectedBeforePasswordCheck() {
        IdentityAccount admin = internal(1L, "admin@techzone.vn", "hash", "ADMIN", "LOCKED");
        when(repository.findInternalByEmail("admin@techzone.vn")).thenReturn(Optional.of(admin));

        assertThrows(AccountLockedException.class,
                () -> service.login("admin@techzone.vn", "secret"));
        verify(passwordHasher, never()).matches(any(), any());
    }

    @Test
    void wrongPasswordIsRejectedWithoutToken() {
        IdentityAccount customer = customer(11L, "customer@techzone.vn", "hash");
        when(repository.findInternalByEmail("customer@techzone.vn")).thenReturn(Optional.empty());
        when(repository.findCustomerByEmail("customer@techzone.vn")).thenReturn(Optional.of(customer));
        when(passwordHasher.matches("wrong", "hash")).thenReturn(false);

        assertThrows(InvalidCredentialsException.class,
                () -> service.login("customer@techzone.vn", "wrong"));
        verify(tokenIssuer, never()).issue(any(), any(), any(), any());
    }

    @Test
    void registerRejectsExistingEmail() {
        when(repository.existsByEmail("taken@techzone.vn")).thenReturn(true);

        assertThrows(EmailAlreadyRegisteredException.class,
                () -> service.register("taken@techzone.vn", "secret", "Taken", "0900000000"));
        verify(repository, never()).createCustomer(any());
    }

    @Test
    void registerCreatesCustomerWithWelcomeDefaults() {
        when(repository.existsByEmail("new@techzone.vn")).thenReturn(false);
        when(passwordHasher.encode("secret")).thenReturn("encoded");
        IdentityAccount saved = customer(22L, "new@techzone.vn", "encoded");
        when(repository.createCustomer(any(NewCustomerAccount.class))).thenReturn(saved);
        when(tokenIssuer.issue(22L, "new@techzone.vn", "CUSTOMER", "external"))
                .thenReturn("new-token");

        AuthResult result = service.register("new@techzone.vn", "secret", "New Customer", "0911111111");

        ArgumentCaptor<NewCustomerAccount> captor = ArgumentCaptor.forClass(NewCustomerAccount.class);
        verify(repository).createCustomer(captor.capture());
        NewCustomerAccount created = captor.getValue();
        assertEquals("new@techzone.vn", created.email());
        assertEquals("encoded", created.passwordHash());
        assertEquals("Bạc", created.membershipTier());
        assertEquals(100, created.points());
        assertEquals(NOW, created.createdAt());
        assertEquals("new-token", result.token());
        assertEquals(22L, result.profile().id());
        assertEquals("CUSTOMER", result.profile().role());
    }

    @Test
    void profileHonoursTokenScope() {
        IdentityAccount admin = internal(1L, "admin@techzone.vn", "hash", "STAFF", "ACTIVE");
        when(repository.findInternalById(1L)).thenReturn(Optional.of(admin));

        AccountProfile profile = service.getProfile(1L, "internal");

        assertEquals("STAFF", profile.role());
        verify(repository, never()).findCustomerById(any());
    }

    @Test
    void unknownScopeFallsBackToInternalThenCustomer() {
        IdentityAccount customer = customer(9L, "c@techzone.vn", "hash");
        when(repository.findInternalById(eq(9L))).thenReturn(Optional.empty());
        when(repository.findCustomerById(9L)).thenReturn(Optional.of(customer));

        AccountProfile profile = service.getProfile(9L, null);

        assertEquals("c@techzone.vn", profile.email());
    }

    private IdentityAccount internal(Long id, String email, String hash, String role, String status) {
        return new IdentityAccount(
                id, email, hash, "Admin", "0900000000", "Bạc", 0, null,
                role, status, null, Instant.parse("2026-01-01T00:00:00Z"), AccountType.INTERNAL
        );
    }

    private IdentityAccount customer(Long id, String email, String hash) {
        return new IdentityAccount(
                id, email, hash, "Customer", "0911111111", "Bạc", 100, null,
                "CUSTOMER", null, null, Instant.parse("2026-01-01T00:00:00Z"), AccountType.CUSTOMER
        );
    }
}
