package com.techzone.catalog.interfaces.rest;

import com.techzone.catalog.application.CatalogReviewStatsService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Internal contract used by Engagement to propagate review aggregates. */
@RestController
@RequestMapping("/api/catalog/v1/internal/products")
public class InternalCatalogReviewController {

    private final CatalogReviewStatsService reviewStatsService;

    public InternalCatalogReviewController(CatalogReviewStatsService reviewStatsService) {
        this.reviewStatsService = reviewStatsService;
    }

    @PostMapping("/{id}/review-stats")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void updateReviewStats(
            @PathVariable Long id,
            @RequestBody ReviewStatsRequest request
    ) {
        reviewStatsService.updateReviewStats(
                id,
                request == null ? null : request.rating(),
                request == null ? null : request.reviewCount());
    }

    public record ReviewStatsRequest(Double rating, Integer reviewCount) {
    }
}
