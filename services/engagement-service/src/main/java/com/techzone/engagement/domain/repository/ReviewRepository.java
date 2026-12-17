package com.techzone.engagement.domain.repository;

import com.techzone.engagement.domain.model.Review;

import java.util.List;
import java.util.Optional;

public interface ReviewRepository {
    List<Review> findApprovedByProduct(Long productId);
    List<Review> findByCustomer(Long customerId);
    Optional<Review> findById(Long reviewId);
    long countApprovedByProduct(Long productId);
    Double averageRating(Long productId);
    List<long[]> countRatingsByStar(Long productId);
    Review insert(Review review);
    Review incrementLikes(Long reviewId);
}
