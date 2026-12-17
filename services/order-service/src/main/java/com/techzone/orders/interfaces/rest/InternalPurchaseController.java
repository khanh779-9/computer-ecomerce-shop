package com.techzone.orders.interfaces.rest;

import com.techzone.orders.domain.repository.OrderRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Purchase verification contract consumed by the Engagement service. */
@RestController
@RequestMapping("/api/orders/v1/internal")
public class InternalPurchaseController {

    private final OrderRepository orderRepository;

    public InternalPurchaseController(OrderRepository orderRepository) {
        this.orderRepository = orderRepository;
    }

    @GetMapping("/purchases")
    public PurchaseCheck hasPurchased(
            @RequestParam Long customerId,
            @RequestParam Long productId,
            @RequestParam(required = false) Long orderId
    ) {
        return new PurchaseCheck(orderRepository.hasPurchased(customerId, productId, orderId));
    }

    @GetMapping("/orders/{orderId}/contains")
    public PurchaseCheck orderContains(
            @PathVariable Long orderId,
            @RequestParam Long productId
    ) {
        return new PurchaseCheck(orderRepository.orderContainsProduct(orderId, productId));
    }

    public record PurchaseCheck(boolean verified) {
    }
}
