package com.techzone.engagement.application;

import com.techzone.engagement.domain.model.CustomerSnapshot;
import com.techzone.engagement.domain.model.ProductSnapshot;
import com.techzone.engagement.domain.model.Review;
import com.techzone.engagement.domain.model.ReviewSummary;
import com.techzone.engagement.domain.port.CatalogReviewStatsPort;
import com.techzone.engagement.domain.port.CustomerDirectoryPort;
import com.techzone.engagement.domain.port.PurchaseVerificationPort;
import com.techzone.engagement.domain.port.TransactionRunner;
import com.techzone.engagement.domain.repository.ReviewRepository;
import com.techzone.engagement.domain.repository.SnapshotRepository;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;

public class ReviewService {

    public static final String DEFAULT_AUTHOR = "Khách hàng TechZone";
    private static final int REVIEW_POINTS = 50;

    private final ReviewRepository reviews;
    private final SnapshotRepository snapshots;
    private final CustomerDirectoryPort customers;
    private final PurchaseVerificationPort purchases;
    private final CatalogReviewStatsPort catalogStats;
    private final TransactionRunner transactions;
    private final Clock clock;

    public ReviewService(
            ReviewRepository reviews,
            SnapshotRepository snapshots,
            CustomerDirectoryPort customers,
            PurchaseVerificationPort purchases,
            CatalogReviewStatsPort catalogStats,
            TransactionRunner transactions,
            Clock clock
    ) {
        this.reviews = reviews;
        this.snapshots = snapshots;
        this.customers = customers;
        this.purchases = purchases;
        this.catalogStats = catalogStats;
        this.transactions = transactions;
        this.clock = clock;
    }

    public List<Review> getReviewsByProduct(Long productId) {
        return reviews.findApprovedByProduct(productId);
    }

    public ReviewSummary getProductReviewSummary(Long productId) {
        long total = reviews.countApprovedByProduct(productId);
        Double avg = reviews.averageRating(productId);
        double rounded = avg != null ? Math.round(avg * 10.0) / 10.0 : 5.0;
        Map<Integer, Long> counts = new LinkedHashMap<>();
        for (int star = 1; star <= 5; star++) {
            counts.put(star, 0L);
        }
        for (long[] row : reviews.countRatingsByStar(productId)) {
            if (row.length >= 2 && row[0] >= 1 && row[0] <= 5) {
                counts.put((int) row[0], row[1]);
            }
        }
        return new ReviewSummary(rounded, total, counts);
    }

    public List<Review> getCustomerReviews(Long customerId) {
        requireCustomer(customerId);
        return reviews.findByCustomer(customerId);
    }

    public Review createReview(Long optionalCustomerId, ReviewCommand command) {
        if (command.productId() == null) {
            throw new IllegalArgumentException("Mã sản phẩm không được để trống");
        }
        return transactions.inTransaction(() -> {
            ProductSnapshot product = snapshots.findProduct(command.productId())
                    .orElseThrow(() -> new NoSuchElementException(
                            "Không tìm thấy sản phẩm #" + command.productId()));

            String authorName = command.userName() != null && !command.userName().isBlank()
                    ? command.userName().trim() : DEFAULT_AUTHOR;
            String authorAvatar = null;
            boolean verified = false;

            if (optionalCustomerId != null) {
                Optional<CustomerSnapshot> customer = resolveCustomer(optionalCustomerId);
                if (customer.isPresent()) {
                    CustomerSnapshot snapshot = customer.get();
                    if (snapshot.fullName() != null && !snapshot.fullName().isBlank()) {
                        authorName = snapshot.fullName();
                    }
                    authorAvatar = snapshot.avatar();
                    try {
                        verified = command.orderId() != null
                                ? purchases.hasPurchased(optionalCustomerId, command.productId(), command.orderId())
                                : purchases.hasPurchased(optionalCustomerId, command.productId(), null);
                    } catch (RuntimeException ignored) {
                        verified = false;
                    }
                    try {
                        customers.awardPoints(optionalCustomerId, REVIEW_POINTS);
                    } catch (RuntimeException ignored) {
                        // Points are a bonus; a directory outage must not lose the review.
                    }
                }
            } else if (command.orderId() != null) {
                try {
                    verified = purchases.orderContainsProduct(command.orderId(), command.productId());
                } catch (RuntimeException ignored) {
                    verified = false;
                }
            }

            Instant now = clock.instant();
            Review toInsert = new Review(
                    null,
                    product.id(),
                    optionalCustomerId,
                    command.orderId(),
                    authorName,
                    authorAvatar,
                    command.rating(),
                    command.title() != null ? command.title().trim() : null,
                    command.content().trim(),
                    verified,
                    0,
                    Review.STATUS_APPROVED,
                    now);
            Review saved = reviews.insert(toInsert);

            long total = reviews.countApprovedByProduct(product.id());
            Double avg = reviews.averageRating(product.id());
            double rounded = avg != null
                    ? Math.round(avg * 10.0) / 10.0
                    : command.rating().doubleValue();
            snapshots.updateProductReviewStats(product.id(), rounded, (int) total);
            try {
                catalogStats.updateReviewStats(product.id(), rounded, (int) total);
            } catch (RuntimeException ignored) {
                // The catalog projection is eventually consistent; outbox/event sync catches up.
            }
            return saved;
        });
    }

    public Review likeReview(Long reviewId) {
        return transactions.inTransaction(() -> {
            reviews.findById(reviewId)
                    .orElseThrow(() -> new NoSuchElementException(
                            "Không tìm thấy đánh giá #" + reviewId));
            return reviews.incrementLikes(reviewId);
        });
    }

    private Optional<CustomerSnapshot> resolveCustomer(Long customerId) {
        Optional<CustomerSnapshot> cached = snapshots.findCustomerById(customerId);
        if (cached.isPresent()) {
            return cached;
        }
        Optional<CustomerSnapshot> fetched = customers.findById(customerId);
        fetched.ifPresent(snapshots::saveCustomer);
        return fetched;
    }

    private void requireCustomer(Long customerId) {
        if (customerId == null) {
            throw new IllegalArgumentException("Thiếu định danh khách hàng");
        }
    }

    public record ReviewCommand(
            Long productId,
            Long orderId,
            Integer rating,
            String title,
            String content,
            String userName
    ) {
    }
}
