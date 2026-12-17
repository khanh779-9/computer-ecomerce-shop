package com.techzone.engagement.infrastructure.config;

import com.techzone.engagement.application.NotificationService;
import com.techzone.engagement.application.ReviewService;
import com.techzone.engagement.application.WarrantyService;
import com.techzone.engagement.application.WishlistService;
import com.techzone.engagement.domain.port.CatalogReviewStatsPort;
import com.techzone.engagement.domain.port.CustomerDirectoryPort;
import com.techzone.engagement.domain.port.PurchaseVerificationPort;
import com.techzone.engagement.domain.port.TransactionRunner;
import com.techzone.engagement.domain.repository.NotificationRepository;
import com.techzone.engagement.domain.repository.ReviewRepository;
import com.techzone.engagement.domain.repository.SnapshotRepository;
import com.techzone.engagement.domain.repository.WarrantyRepository;
import com.techzone.engagement.domain.repository.WishlistRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration
public class EngagementConfiguration {

    @Bean
    Clock engagementClock() {
        return Clock.systemUTC();
    }

    @Bean
    WarrantyService warrantyService(
            WarrantyRepository warrantyRepository,
            SnapshotRepository snapshotRepository,
            TransactionRunner transactions,
            Clock clock
    ) {
        return new WarrantyService(warrantyRepository, snapshotRepository, transactions, clock);
    }

    @Bean
    NotificationService notificationService(
            NotificationRepository notificationRepository,
            Clock clock
    ) {
        return new NotificationService(notificationRepository, clock);
    }

    @Bean
    ReviewService reviewService(
            ReviewRepository reviewRepository,
            SnapshotRepository snapshotRepository,
            CustomerDirectoryPort customerDirectory,
            PurchaseVerificationPort purchaseVerification,
            CatalogReviewStatsPort catalogReviewStats,
            TransactionRunner transactions,
            Clock clock
    ) {
        return new ReviewService(reviewRepository, snapshotRepository, customerDirectory,
                purchaseVerification, catalogReviewStats, transactions, clock);
    }

    @Bean
    WishlistService wishlistService(
            WishlistRepository wishlistRepository,
            SnapshotRepository snapshotRepository,
            TransactionRunner transactions,
            Clock clock
    ) {
        return new WishlistService(wishlistRepository, snapshotRepository, transactions, clock);
    }
}
