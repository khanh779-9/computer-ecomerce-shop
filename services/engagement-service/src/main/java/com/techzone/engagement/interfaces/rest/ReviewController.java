package com.techzone.engagement.interfaces.rest;

import com.techzone.engagement.application.ReviewService;
import com.techzone.engagement.application.ReviewService.ReviewCommand;
import com.techzone.engagement.interfaces.rest.dto.ReviewCreateRequest;
import com.techzone.engagement.interfaces.rest.dto.ReviewResponse;
import com.techzone.engagement.interfaces.rest.dto.ReviewSummaryResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@RestController
@RequestMapping({"/api/engagement/v1", "/api"})
public class ReviewController {

    private final ReviewService reviewService;

    public ReviewController(ReviewService reviewService) {
        this.reviewService = reviewService;
    }

    @GetMapping("/products/{productId}/reviews")
    public ResponseEntity<List<ReviewResponse>> getReviewsByProduct(@PathVariable Long productId) {
        return ResponseEntity.ok(reviewService.getReviewsByProduct(productId).stream()
                .map(ReviewResponse::from).toList());
    }

    @GetMapping("/products/{productId}/reviews/summary")
    public ReviewSummaryResponse getProductReviewSummary(@PathVariable Long productId) {
        return ReviewSummaryResponse.from(reviewService.getProductReviewSummary(productId));
    }

    @PostMapping("/reviews")
    @ResponseStatus(HttpStatus.CREATED)
    public ReviewResponse createReview(
            @Valid @RequestBody ReviewCreateRequest req,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return ReviewResponse.from(reviewService.createReview(optionalCustomerId(jwt),
                new ReviewCommand(req.productId(), req.orderId(), req.rating(),
                        req.title(), req.content(), req.userName())));
    }

    @GetMapping("/reviews/my-reviews")
    public ResponseEntity<List<ReviewResponse>> getMyReviews(@AuthenticationPrincipal Jwt jwt) {
        Long customerId = optionalCustomerId(jwt);
        if (customerId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                    "Vui lòng đăng nhập tài khoản khách hàng để xem đánh giá cá nhân");
        }
        return ResponseEntity.ok(reviewService.getCustomerReviews(customerId).stream()
                .map(ReviewResponse::from).toList());
    }

    @PostMapping("/reviews/{id}/like")
    public ReviewResponse likeReview(@PathVariable Long id) {
        return ReviewResponse.from(reviewService.likeReview(id));
    }

    private Long optionalCustomerId(Jwt jwt) {
        if (jwt == null || jwt.getSubject() == null) {
            return null;
        }
        try {
            return Long.parseLong(jwt.getSubject());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
