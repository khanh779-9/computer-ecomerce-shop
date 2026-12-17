package com.techzone.identity.domain.repository;

import com.techzone.identity.domain.model.Address;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface AddressRepository {
    List<Address> findByCustomerId(Long customerId);
    Optional<Address> findByIdAndCustomerId(Long id, Long customerId);
    long countByCustomerId(Long customerId);
    void clearDefaultForCustomer(Long customerId, Instant now);
    Address insert(Address address);
    Address update(Address address);
    void delete(Long id);
}
