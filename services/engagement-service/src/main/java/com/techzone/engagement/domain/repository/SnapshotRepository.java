package com.techzone.engagement.domain.repository;

import com.techzone.engagement.domain.model.CustomerSnapshot;
import com.techzone.engagement.domain.model.ProductSnapshot;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public interface SnapshotRepository {
    Optional<ProductSnapshot> findProduct(Long productId);
    Map<Long, ProductSnapshot> findProductsByIds(Collection<Long> productIds);
    Optional<CustomerSnapshot> findCustomerById(Long customerId);
    Optional<CustomerSnapshot> findCustomerByEmail(String email);
    CustomerSnapshot saveCustomer(CustomerSnapshot customer);
    void upsertProduct(ProductSnapshot product);
    void updateProductReviewStats(Long productId, double rating, int reviewCount);
}
