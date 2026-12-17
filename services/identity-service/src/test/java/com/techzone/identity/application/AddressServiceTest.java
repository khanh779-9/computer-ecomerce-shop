package com.techzone.identity.application;

import com.techzone.identity.application.AddressService.AddressCommand;
import com.techzone.identity.domain.model.AccountType;
import com.techzone.identity.domain.model.Address;
import com.techzone.identity.domain.model.IdentityAccount;
import com.techzone.identity.domain.port.TransactionRunner;
import com.techzone.identity.domain.repository.AddressRepository;
import com.techzone.identity.domain.repository.IdentityAccountRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AddressServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-17T03:00:00Z");

    @Mock
    private AddressRepository repository;
    @Mock
    private IdentityAccountRepository accounts;

    private AddressService service;

    private final TransactionRunner direct = new TransactionRunner() {
        @Override
        public <T> T inTransaction(Supplier<T> action) {
            return action.get();
        }
    };

    @BeforeEach
    void setUp() {
        service = new AddressService(repository, accounts, direct, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void firstAddressBecomesDefault() {
        when(accounts.findCustomerById(11L)).thenReturn(Optional.of(customer(11L)));
        when(repository.countByCustomerId(11L)).thenReturn(0L);
        when(repository.insert(any())).thenAnswer(inv -> {
            Address a = inv.getArgument(0);
            return new Address(1L, a.customerId(), a.label(), a.recipientName(), a.phone(),
                    a.addressLine(), a.province(), a.district(), a.ward(), a.isDefault(),
                    a.createdAt(), a.updatedAt());
        });

        Address created = service.create(11L, command(null, null));

        assertTrue(created.isDefault());
        assertEquals("Nhà riêng", created.label());
        verify(repository).clearDefaultForCustomer(11L, NOW);
    }

    @Test
    void createRejectsUnknownCustomer() {
        when(accounts.findCustomerById(99L)).thenReturn(Optional.empty());
        assertThrows(NoSuchElementException.class, () -> service.create(99L, command(null, null)));
        verify(repository, never()).insert(any());
    }

    @Test
    void updateRejectsAddressOfAnotherCustomer() {
        when(repository.findByIdAndCustomerId(5L, 11L)).thenReturn(Optional.empty());
        assertThrows(NoSuchElementException.class, () -> service.update(11L, 5L, command(null, null)));
        verify(repository, never()).update(any());
    }

    @Test
    void setDefaultClearsPreviousDefault() {
        Address address = address(5L, 11L, false);
        when(repository.findByIdAndCustomerId(5L, 11L)).thenReturn(Optional.of(address));
        when(repository.update(any())).thenAnswer(inv -> inv.getArgument(0));

        Address result = service.setDefault(11L, 5L);

        assertTrue(result.isDefault());
        verify(repository).clearDefaultForCustomer(11L, NOW);
        verify(repository).update(any());
    }

    @Test
    void deleteDefaultPromotesNextAddress() {
        when(repository.findByIdAndCustomerId(5L, 11L)).thenReturn(Optional.of(address(5L, 11L, true)));
        when(repository.findByCustomerId(11L)).thenReturn(List.of(address(6L, 11L, false)));
        when(repository.update(any())).thenAnswer(inv -> inv.getArgument(0));

        service.delete(11L, 5L);

        verify(repository).delete(5L);
        verify(repository).update(any());
    }

    @Test
    void listRejectsMissingCustomerId() {
        assertThrows(IllegalArgumentException.class, () -> service.listMine(null));
    }

    private AddressCommand command(String label, Boolean isDefault) {
        return new AddressCommand("Nguyen Van A", "0900000000", "1 Le Loi", label,
                "HCM", "Quan 1", "Ben Nghe", isDefault);
    }

    private IdentityAccount customer(Long id) {
        return new IdentityAccount(id, "a@example.com", "hash", "Nguyen Van A", "090",
                "Bạc", 0, null, "CUSTOMER", null, null, NOW, AccountType.CUSTOMER);
    }

    private Address address(Long id, Long customerId, boolean isDefault) {
        return new Address(id, customerId, "Nhà riêng", "Nguyen Van A", "090", "1 Le Loi",
                "HCM", "Quan 1", "Ben Nghe", isDefault, NOW, NOW);
    }
}
