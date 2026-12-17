package com.techzone.engagement.application;

import com.techzone.engagement.application.ReviewService.ReviewCommand;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReviewServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-17T03:00:00Z");

    @Mock
    private ReviewRepository reviews;
    @Mock
    private SnapshotRepository snapshots;
    @Mock
    private CustomerDirectoryPort customers;
    @Mock
    private PurchaseVerificationPort purchases;
    @Mock
    private CatalogReviewStatsPort catalogStats;

    private ReviewService service;

    private final TransactionRunner direct = new TransactionRunner() {
        @Override
        public <T> T inTransaction(Supplier<T> action) {
            return action.get();
        }
    };

    @BeforeEach
    void setUp() {
        service = new ReviewService(reviews, snapshots, customers, purchases, catalogStats,
                direct, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void summaryRoundsAverageAndFillsMissingStars() {
        when(reviews.countApprovedByProduct(7L)).thenReturn(3L);
        when(reviews.averageRating(7L)).thenReturn(4.3333);
        when(reviews.countRatingsByStar(7L)).thenReturn(List.of(new long[]{5, 2}, new long[]{4, 1}));

        ReviewSummary summary = service.getProductReviewSummary(7L);

        assertEquals(4.3, summary.averageRating());
        assertEquals(3L, summary.totalReviews());
        assertEquals(2L, summary.ratingCounts().get(5));
        assertEquals(1L, summary.ratingCounts().get(4));
        assertEquals(0L, summary.ratingCounts().get(1));
    }

    @Test
    void summaryDefaultsToFiveWhenNoReviews() {
        when(reviews.countApprovedByProduct(7L)).thenReturn(0L);
        when(reviews.averageRating(7L)).thenReturn(null);
        when(reviews.countRatingsByStar(7L)).thenReturn(List.of());

        ReviewSummary summary = service.getProductReviewSummary(7L);

        assertEquals(5.0, summary.averageRating());
        assertEquals(0L, summary.totalReviews());
        assertEquals(5, summary.ratingCounts().size());
    }

    @Test
    void createReviewRejectsUnknownProduct() {
        when(snapshots.findProduct(7L)).thenReturn(Optional.empty());

        assertThrows(NoSuchElementException.class,
                () -> service.createReview(null, new ReviewCommand(7L, null, 5, "Tốt", "Rất hài lòng", null)));
        verify(reviews, never()).insert(any());
    }

    @Test
    void guestReviewDefaultsAuthorAndSkipsRewards() {
        when(snapshots.findProduct(7L)).thenReturn(Optional.of(product(7L)));
        when(reviews.insert(any())).thenAnswer(inv -> {
            Review r = inv.getArgument(0);
            return new Review(1L, r.productId(), r.customerId(), r.orderId(), r.userName(), r.userAvatar(),
                    r.rating(), r.title(), r.content(), r.verifiedPurchase(), r.likesCount(), r.status(), r.createdAt());
        });
        when(reviews.countApprovedByProduct(7L)).thenReturn(1L);
        when(reviews.averageRating(7L)).thenReturn(4.0);

        Review saved = service.createReview(null, new ReviewCommand(7L, null, 4, " Ổn ", "Máy chạy êm", "  "));

        assertEquals("Khách hàng TechZone", saved.userName());
        assertEquals("Ổn", saved.title());
        verify(customers, never()).awardPoints(anyLong(), anyInt());
        verify(catalogStats).updateReviewStats(7L, 4.0, 1);
    }

    @Test
    void authenticatedReviewAwardsPointsAndUsesCustomerProfile() {
        when(snapshots.findProduct(7L)).thenReturn(Optional.of(product(7L)));
        when(snapshots.findCustomerById(11L)).thenReturn(Optional.of(
                new CustomerSnapshot(11L, "Nguyen Van A", "a@example.com", "090", "/a.png", 10)));
        when(purchases.hasPurchased(11L, 7L, 100L)).thenReturn(true);
        when(reviews.insert(any())).thenAnswer(inv -> {
            Review r = inv.getArgument(0);
            return new Review(2L, r.productId(), r.customerId(), r.orderId(), r.userName(), r.userAvatar(),
                    r.rating(), r.title(), r.content(), r.verifiedPurchase(), r.likesCount(), r.status(), r.createdAt());
        });
        when(reviews.countApprovedByProduct(7L)).thenReturn(1L);
        when(reviews.averageRating(7L)).thenReturn(5.0);

        Review saved = service.createReview(11L, new ReviewCommand(7L, 100L, 5, null, "Tuyệt vời", "ignored"));

        assertEquals("Nguyen Van A", saved.userName());
        assertEquals("/a.png", saved.userAvatar());
        assertTrue(saved.verifiedPurchase());
        verify(customers).awardPoints(11L, 50);
        verify(snapshots, never()).saveCustomer(any());
    }

    @Test
    void customerProfileIsFetchedFromIdentityWhenNotCached() {
        when(snapshots.findProduct(7L)).thenReturn(Optional.of(product(7L)));
        when(snapshots.findCustomerById(12L)).thenReturn(Optional.empty());
        CustomerSnapshot remote = new CustomerSnapshot(12L, "Tran B", "b@example.com", "091", null, 0);
        when(customers.findById(12L)).thenReturn(Optional.of(remote));
        when(purchases.hasPurchased(12L, 7L, null)).thenReturn(false);
        when(reviews.insert(any())).thenAnswer(inv -> {
            Review r = inv.getArgument(0);
            return new Review(3L, r.productId(), r.customerId(), r.orderId(), r.userName(), r.userAvatar(),
                    r.rating(), r.title(), r.content(), r.verifiedPurchase(), r.likesCount(), r.status(), r.createdAt());
        });
        when(reviews.countApprovedByProduct(7L)).thenReturn(1L);
        when(reviews.averageRating(7L)).thenReturn(4.0);

        Review saved = service.createReview(12L, new ReviewCommand(7L, null, 4, null, "Khá tốt", null));

        assertEquals("Tran B", saved.userName());
        verify(snapshots).saveCustomer(remote);
        verify(customers).awardPoints(12L, 50);
    }

    @Test
    void likeIncrementsExistingReview() {
        when(reviews.findById(5L)).thenReturn(Optional.of(new Review(5L, 7L, 11L, null, "A", null,
                5, null, "Hay", false, 2, "APPROVED", NOW)));
        when(reviews.incrementLikes(5L)).thenReturn(new Review(5L, 7L, 11L, null, "A", null,
                5, null, "Hay", false, 3, "APPROVED", NOW));

        assertEquals(3, service.likeReview(5L).likesCount());
    }

    @Test
    void likeRejectsMissingReview() {
        when(reviews.findById(99L)).thenReturn(Optional.empty());
        assertThrows(NoSuchElementException.class, () -> service.likeReview(99L));
    }

    @Test
    void myReviewsRequiresCustomerId() {
        assertThrows(IllegalArgumentException.class, () -> service.getCustomerReviews(null));
    }

    private ProductSnapshot product(Long id) {
        return new ProductSnapshot(id, "SKU-7", "Laptop 7", "Dell", "Laptop", 1000L, null,
                5.0, 0, 0, 10, "laptop", null, null, "Mô tả", true);
    }
}
