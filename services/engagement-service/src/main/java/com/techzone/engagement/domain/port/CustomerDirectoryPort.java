package com.techzone.engagement.domain.port;

import com.techzone.engagement.domain.model.CustomerSnapshot;

import java.util.Optional;

/** Service-to-service customer directory (Identity service). */
public interface CustomerDirectoryPort {
    Optional<CustomerSnapshot> findById(Long customerId);
    Optional<CustomerSnapshot> findByEmail(String email);
    void awardPoints(Long customerId, int delta);
}
