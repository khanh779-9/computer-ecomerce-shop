package com.techzone.identity.domain.repository;

import com.techzone.identity.domain.model.IdentityAccount;
import com.techzone.identity.domain.model.NewCustomerAccount;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Persistence port owned by the domain/application layers. */
public interface IdentityAccountRepository {

    Optional<IdentityAccount> findInternalByEmail(String email);

    Optional<IdentityAccount> findCustomerByEmail(String email);

    Optional<IdentityAccount> findInternalById(Long id);

    Optional<IdentityAccount> findCustomerById(Long id);

    List<IdentityAccount> listInternal();

    boolean existsByEmail(String email);

    boolean existsInternalById(Long id);

    IdentityAccount createCustomer(NewCustomerAccount account);

    IdentityAccount createInternal(
            String email,
            String passwordHash,
            String fullName,
            String phone,
            String role,
            Instant now
    );

    IdentityAccount updateInternal(
            Long id,
            String email,
            String fullName,
            String phone,
            String role,
            String passwordHashOrNull
    );

    IdentityAccount updateInternalStatus(Long id, String status);

    void deleteInternal(Long id);

    void updateInternalLastLogin(Long id, Instant at);

    void adjustCustomerPoints(Long customerId, int delta);
}
