package com.techzone.identity.application;

import com.techzone.identity.domain.model.Address;
import com.techzone.identity.domain.port.TransactionRunner;
import com.techzone.identity.domain.repository.AddressRepository;
import com.techzone.identity.domain.repository.IdentityAccountRepository;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.NoSuchElementException;

/** Address book use cases; no Spring annotations so it stays in the application ring. */
public final class AddressService {

    private static final String DEFAULT_LABEL = "Nhà riêng";

    private final AddressRepository repository;
    private final IdentityAccountRepository accounts;
    private final TransactionRunner transactions;
    private final Clock clock;

    public AddressService(
            AddressRepository repository,
            IdentityAccountRepository accounts,
            TransactionRunner transactions,
            Clock clock
    ) {
        this.repository = repository;
        this.accounts = accounts;
        this.transactions = transactions;
        this.clock = clock;
    }

    public List<Address> listMine(Long customerId) {
        requireCustomer(customerId);
        return repository.findByCustomerId(customerId);
    }

    public Address create(Long customerId, AddressCommand command) {
        return transactions.inTransaction(() -> {
            accounts.findCustomerById(customerId)
                    .orElseThrow(() -> new NoSuchElementException(
                            "Không tìm thấy khách hàng ID: " + customerId));
            Instant now = clock.instant();
            boolean first = repository.countByCustomerId(customerId) == 0;
            boolean makeDefault = Boolean.TRUE.equals(command.isDefault()) || first;
            if (makeDefault) {
                repository.clearDefaultForCustomer(customerId, now);
            }
            Address toInsert = new Address(
                    null,
                    customerId,
                    normalizeLabel(command.label()),
                    command.recipientName().trim(),
                    command.phone().trim(),
                    command.addressLine().trim(),
                    command.province(),
                    command.district(),
                    command.ward(),
                    makeDefault,
                    now,
                    now
            );
            return repository.insert(toInsert);
        });
    }

    public Address update(Long customerId, Long addressId, AddressCommand command) {
        return transactions.inTransaction(() -> {
            Address current = owned(customerId, addressId);
            Instant now = clock.instant();
            boolean makeDefault = Boolean.TRUE.equals(command.isDefault()) && !current.isDefault();
            if (makeDefault) {
                repository.clearDefaultForCustomer(customerId, now);
            }
            Address updated = new Address(
                    current.id(),
                    customerId,
                    command.label() != null && !command.label().isBlank()
                            ? command.label().trim() : current.label(),
                    command.recipientName().trim(),
                    command.phone().trim(),
                    command.addressLine().trim(),
                    command.province(),
                    command.district(),
                    command.ward(),
                    current.isDefault() || makeDefault,
                    current.createdAt(),
                    now
            );
            return repository.update(updated);
        });
    }

    public void delete(Long customerId, Long addressId) {
        transactions.inTransaction(() -> {
            Address current = owned(customerId, addressId);
            repository.delete(current.id());
            if (current.isDefault()) {
                List<Address> remaining = repository.findByCustomerId(customerId);
                if (!remaining.isEmpty()) {
                    Address next = remaining.get(0);
                    Instant now = clock.instant();
                    repository.update(new Address(
                            next.id(), next.customerId(), next.label(), next.recipientName(),
                            next.phone(), next.addressLine(), next.province(), next.district(),
                            next.ward(), true, next.createdAt(), now));
                }
            }
            return null;
        });
    }

    public Address setDefault(Long customerId, Long addressId) {
        return transactions.inTransaction(() -> {
            Address current = owned(customerId, addressId);
            if (current.isDefault()) {
                return current;
            }
            Instant now = clock.instant();
            repository.clearDefaultForCustomer(customerId, now);
            return repository.update(new Address(
                    current.id(), current.customerId(), current.label(), current.recipientName(),
                    current.phone(), current.addressLine(), current.province(), current.district(),
                    current.ward(), true, current.createdAt(), now));
        });
    }

    private Address owned(Long customerId, Long addressId) {
        requireCustomer(customerId);
        return repository.findByIdAndCustomerId(addressId, customerId)
                .orElseThrow(() -> new NoSuchElementException(
                        "Không tìm thấy địa chỉ ID: " + addressId + " thuộc tài khoản của bạn"));
    }

    private void requireCustomer(Long customerId) {
        if (customerId == null) {
            throw new IllegalArgumentException("Thiếu định danh khách hàng");
        }
    }

    private String normalizeLabel(String label) {
        return label != null && !label.isBlank() ? label.trim() : DEFAULT_LABEL;
    }

    public record AddressCommand(
            String recipientName,
            String phone,
            String addressLine,
            String label,
            String province,
            String district,
            String ward,
            Boolean isDefault
    ) {
    }
}
