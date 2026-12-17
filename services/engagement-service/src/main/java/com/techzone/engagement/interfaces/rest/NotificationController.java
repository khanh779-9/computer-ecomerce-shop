package com.techzone.engagement.interfaces.rest;

import com.techzone.engagement.application.NotificationService;
import com.techzone.engagement.interfaces.rest.dto.NotificationResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping({"/api/engagement/v1/notifications", "/api/notifications"})
public class NotificationController {

    private final NotificationService notificationService;

    public NotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @GetMapping
    public List<NotificationResponse> list(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "false") boolean unreadOnly) {
        return notificationService.listForCustomer(customerId(jwt), unreadOnly).stream()
                .map(NotificationResponse::from)
                .toList();
    }

    @PatchMapping("/{id}/read")
    public NotificationResponse markRead(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long id) {
        return NotificationResponse.from(
                notificationService.markRead(customerId(jwt), id));
    }

    @PostMapping("/read-all")
    public ResponseEntity<Map<String, Integer>> markAllRead(
            @AuthenticationPrincipal Jwt jwt) {
        int updated = notificationService.markAllRead(customerId(jwt));
        return ResponseEntity.ok(Map.of("updated", updated));
    }

    @GetMapping("/admin")
    public List<NotificationResponse> listRecent(
            @RequestParam(defaultValue = "50") int limit) {
        return notificationService.listRecent(limit).stream()
                .map(NotificationResponse::from)
                .toList();
    }

    private Long customerId(Jwt jwt) {
        try {
            return Long.parseLong(jwt.getSubject());
        } catch (RuntimeException e) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                    "Vui lòng đăng nhập bằng tài khoản khách hàng");
        }
    }
}
