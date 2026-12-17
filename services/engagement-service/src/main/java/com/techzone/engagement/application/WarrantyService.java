package com.techzone.engagement.application;

import com.techzone.engagement.domain.model.AdminWarrantyRow;
import com.techzone.engagement.domain.model.CustomerSnapshot;
import com.techzone.engagement.domain.model.ProductSnapshot;
import com.techzone.engagement.domain.model.RepairEvent;
import com.techzone.engagement.domain.model.RepairStep;
import com.techzone.engagement.domain.model.SerialView;
import com.techzone.engagement.domain.model.Warranty;
import com.techzone.engagement.domain.model.WarrantyClaim;
import com.techzone.engagement.domain.model.WarrantyLookupItem;
import com.techzone.engagement.domain.port.TransactionRunner;
import com.techzone.engagement.domain.repository.SnapshotRepository;
import com.techzone.engagement.domain.repository.WarrantyRepository;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;

public class WarrantyService {

    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ISO_LOCAL_DATE;

    private final WarrantyRepository repository;
    private final SnapshotRepository snapshots;
    private final TransactionRunner transactions;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    public WarrantyService(
            WarrantyRepository repository,
            SnapshotRepository snapshots,
            TransactionRunner transactions,
            Clock clock
    ) {
        this.repository = repository;
        this.snapshots = snapshots;
        this.transactions = transactions;
        this.clock = clock;
    }

    public List<WarrantyLookupItem> lookup(String query) {
        String q = query == null ? "" : query.trim();
        if (q.isEmpty()) {
            return List.of();
        }
        return assemble(repository.searchSerials(q));
    }

    public List<WarrantyLookupItem> myWarranties(Long customerId) {
        if (customerId == null) {
            throw new IllegalArgumentException("Thiếu định danh khách hàng");
        }
        return assemble(repository.findSerialsByCustomer(customerId));
    }

    public WarrantyLookupItem createClaim(Long customerId, String serialNumber, String issue) {
        String normalizedSerial = serialNumber == null ? "" : serialNumber.trim();
        String normalizedIssue = issue == null ? "" : issue.trim();
        if (normalizedIssue.isEmpty()) {
            throw new IllegalArgumentException("Mô tả lỗi không được để trống");
        }
        return transactions.inTransaction(() -> {
            SerialView serial = repository.findSerialByNumber(normalizedSerial)
                    .orElseThrow(() -> new NoSuchElementException(
                            "Không tìm thấy số serial '" + normalizedSerial + "' trong hệ thống"));
            snapshots.findCustomerById(customerId)
                    .orElseThrow(() -> new NoSuchElementException(
                            "Không tìm thấy tài khoản khách hàng"));

            if (serial.customerId() == null || !customerId.equals(serial.customerId())) {
                throw new IllegalArgumentException(
                        "Serial này không thuộc tài khoản của bạn. Vui lòng liên hệ hotline để được hỗ trợ.");
            }
            Warranty warranty = repository.findWarrantyBySerialId(serial.id())
                    .orElseThrow(() -> new NoSuchElementException(
                            "Serial này chưa được kích hoạt bảo hành trong hệ thống"));

            Instant now = clock.instant();
            if (Warranty.STATUS_EXPIRED.equals(warranty.effectiveStatus(now))) {
                throw new IllegalStateException("Sản phẩm đã hết hạn bảo hành (đến "
                        + warranty.expiresAt()
                        + "). Vui lòng liên hệ hotline để được hỗ trợ trả phí.");
            }
            List<WarrantyClaim> claims = repository.findClaimsByWarrantyIds(List.of(warranty.id()));
            boolean hasOpenClaim = claims.stream()
                    .anyMatch(c -> !WarrantyClaim.STATUS_RESOLVED.equals(c.status()));
            if (hasOpenClaim) {
                throw new IllegalStateException(
                        "Serial này đang có một yêu cầu bảo hành chưa hoàn tất (RMA đang xử lý).");
            }

            String rmaCode = generateRmaCode();
            Long claimId = repository.insertClaim(
                    warranty.id(), rmaCode, normalizedIssue, WarrantyClaim.STATUS_RECEIVED, now);
            repository.insertRepairEvent(
                    claimId,
                    1,
                    "Tiếp nhận thiết bị",
                    "Yêu cầu bảo hành đã được ghi nhận. Vui lòng mang thiết bị tới Showroom TechZone gần nhất hoặc gửi qua chuyển phát nhanh.",
                    now,
                    false);
            repository.updateWarrantyStatus(warranty.id(), Warranty.STATUS_IN_REPAIR, now);

            Warranty updatedWarranty = new Warranty(
                    warranty.id(), warranty.serialId(), warranty.warrantyMonths(),
                    warranty.startsAt(), warranty.expiresAt(), Warranty.STATUS_IN_REPAIR,
                    warranty.createdAt(), now);
            WarrantyClaim claim = new WarrantyClaim(
                    claimId, warranty.id(), rmaCode, normalizedIssue,
                    WarrantyClaim.STATUS_RECEIVED, now, null);
            Map<Long, List<RepairEvent>> events = loadEvents(List.of(claimId));
            return toLookupItem(serial, updatedWarranty, claim, events);
        });
    }

    public List<AdminWarrantyRow> adminListWarranties() {
        List<SerialView> serials = repository.findAllSerials();
        if (serials.isEmpty()) {
            return List.of();
        }
        Map<Long, Warranty> warrantyBySerial = loadWarranties(serials);
        Map<Long, List<WarrantyClaim>> claimsByWarranty = loadClaims(warrantyBySerial.values());
        Map<Long, List<RepairEvent>> eventsByClaim = loadEvents(
                claimsByWarranty.values().stream().flatMap(List::stream)
                        .map(WarrantyClaim::id).toList());
        return serials.stream()
                .map(serial -> toAdminRow(
                        serial,
                        warrantyBySerial.get(serial.id()),
                        latestClaim(claimsByWarranty.get(
                                warrantyBySerial.get(serial.id()) == null
                                        ? null : warrantyBySerial.get(serial.id()).id())),
                        eventsByClaim))
                .toList();
    }

    public AdminWarrantyRow adminRegisterSerial(
            Long productId,
            String serialNumber,
            Integer warrantyMonths,
            String customerEmail,
            Long orderId
    ) {
        String normalizedSerial = serialNumber == null ? "" : serialNumber.trim();
        if (normalizedSerial.isEmpty()) {
            throw new IllegalArgumentException("Nhập số serial");
        }
        return transactions.inTransaction(() -> {
            if (repository.existsBySerialNumber(normalizedSerial)) {
                throw new IllegalStateException(
                        "Số serial '" + normalizedSerial + "' đã tồn tại trong hệ thống");
            }
            ProductSnapshot product = snapshots.findProduct(productId)
                    .orElseThrow(() -> new NoSuchElementException(
                            "Không tìm thấy sản phẩm ID: " + productId));
            CustomerSnapshot customer = null;
            if (customerEmail != null && !customerEmail.isBlank()) {
                customer = snapshots.findCustomerByEmail(customerEmail.trim()).orElse(null);
            }
            Instant now = clock.instant();
            Long customerId = customer != null ? customer.id() : null;
            Long serialId = repository.insertSerial(
                    productId, normalizedSerial, orderId, customerId, now, now);

            int months = warrantyMonths != null && warrantyMonths > 0 ? warrantyMonths : 12;
            Instant expiresAt = now.plus(Duration.ofDays(months * 30L));
            Long warrantyId = repository.insertWarranty(
                    serialId, months, now, expiresAt, Warranty.STATUS_ACTIVE, now);

            SerialView serial = new SerialView(
                    serialId, normalizedSerial, productId, product.name(), product.brand(),
                    product.category(), customerId,
                    customer != null ? customer.fullName() : null,
                    customer != null ? customer.email() : null,
                    customer != null ? customer.phone() : null,
                    orderId, now, now);
            Warranty warranty = new Warranty(
                    warrantyId, serialId, months, now, expiresAt, Warranty.STATUS_ACTIVE,
                    now, now);
            return toAdminRow(serial, warranty, null, Map.of());
        });
    }

    public AdminWarrantyRow adminUpdateClaimStatus(Long claimId, String status) {
        String normalized = status == null ? "" : status.trim().toUpperCase();
        validateClaimStatus(normalized);
        return transactions.inTransaction(() -> {
            WarrantyClaim claim = repository.findClaimById(claimId)
                    .orElseThrow(() -> new NoSuchElementException(
                            "Không tìm thấy yêu cầu bảo hành ID: " + claimId));
            Instant now = clock.instant();
            Instant resolvedAt = WarrantyClaim.STATUS_RESOLVED.equals(normalized)
                    ? now : claim.resolvedAt();
            repository.updateClaimStatus(claimId, normalized, resolvedAt);

            Warranty warranty = repository.findWarrantyById(claim.warrantyId())
                    .orElseThrow(() -> new NoSuchElementException(
                            "Không tìm thấy bảo hành của yêu cầu ID: " + claimId));
            String warrantyStatus = WarrantyClaim.STATUS_RESOLVED.equals(normalized)
                    ? Warranty.STATUS_READY_FOR_PICKUP : Warranty.STATUS_IN_REPAIR;
            repository.updateWarrantyStatus(warranty.id(), warrantyStatus, now);

            SerialView serial = repository.findSerialById(warranty.serialId())
                    .orElseThrow(() -> new NoSuchElementException(
                            "Không tìm thấy serial của bảo hành ID: " + warranty.id()));
            Warranty updatedWarranty = new Warranty(
                    warranty.id(), warranty.serialId(), warranty.warrantyMonths(),
                    warranty.startsAt(), warranty.expiresAt(), warrantyStatus,
                    warranty.createdAt(), now);
            WarrantyClaim updatedClaim = new WarrantyClaim(
                    claim.id(), claim.warrantyId(), claim.rmaCode(), claim.issue(),
                    normalized, claim.receivedAt(), resolvedAt);
            Map<Long, List<RepairEvent>> events = loadEvents(List.of(claimId));
            return toAdminRow(serial, updatedWarranty, updatedClaim, events);
        });
    }

    public AdminWarrantyRow adminAddRepairEvent(
            Long claimId,
            String title,
            String description,
            Boolean completed
    ) {
        String normalizedTitle = title == null ? "" : title.trim();
        if (normalizedTitle.isEmpty()) {
            throw new IllegalArgumentException("Nhập tiêu đề bước xử lý");
        }
        return transactions.inTransaction(() -> {
            WarrantyClaim claim = repository.findClaimById(claimId)
                    .orElseThrow(() -> new NoSuchElementException(
                            "Không tìm thấy yêu cầu bảo hành ID: " + claimId));
            int nextStep = repository.maxStepOrder(claimId) + 1;
            repository.insertRepairEvent(
                    claimId, nextStep, normalizedTitle, description, clock.instant(),
                    Boolean.TRUE.equals(completed));

            Warranty warranty = repository.findWarrantyById(claim.warrantyId())
                    .orElseThrow(() -> new NoSuchElementException(
                            "Không tìm thấy bảo hành của yêu cầu ID: " + claimId));
            SerialView serial = repository.findSerialById(warranty.serialId())
                    .orElseThrow(() -> new NoSuchElementException(
                            "Không tìm thấy serial của bảo hành ID: " + warranty.id()));
            Map<Long, List<RepairEvent>> events = loadEvents(List.of(claimId));
            return toAdminRow(serial, warranty, claim, events);
        });
    }

    private List<WarrantyLookupItem> assemble(List<SerialView> serials) {
        if (serials.isEmpty()) {
            return List.of();
        }
        Map<Long, Warranty> warrantyBySerial = loadWarranties(serials);
        Map<Long, List<WarrantyClaim>> claimsByWarranty = loadClaims(warrantyBySerial.values());
        Map<Long, List<RepairEvent>> eventsByClaim = loadEvents(
                claimsByWarranty.values().stream().flatMap(List::stream)
                        .map(WarrantyClaim::id).toList());

        List<WarrantyLookupItem> items = new ArrayList<>();
        for (SerialView serial : serials) {
            Warranty warranty = warrantyBySerial.get(serial.id());
            if (warranty == null) {
                continue;
            }
            WarrantyClaim latest = latestClaim(claimsByWarranty.get(warranty.id()));
            items.add(toLookupItem(serial, warranty, latest, eventsByClaim));
        }
        return items;
    }

    private Map<Long, Warranty> loadWarranties(Collection<SerialView> serials) {
        List<Long> ids = serials.stream().map(SerialView::id).filter(Objects::nonNull).toList();
        Map<Long, Warranty> result = new LinkedHashMap<>();
        for (Warranty warranty : repository.findWarrantiesBySerialIds(ids)) {
            result.put(warranty.serialId(), warranty);
        }
        return result;
    }

    private Map<Long, List<WarrantyClaim>> loadClaims(Collection<Warranty> warranties) {
        List<Long> ids = warranties.stream().map(Warranty::id).filter(Objects::nonNull).toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        Map<Long, List<WarrantyClaim>> result = new LinkedHashMap<>();
        for (WarrantyClaim claim : repository.findClaimsByWarrantyIds(ids)) {
            result.computeIfAbsent(claim.warrantyId(), key -> new ArrayList<>()).add(claim);
        }
        return result;
    }

    private Map<Long, List<RepairEvent>> loadEvents(Collection<Long> claimIds) {
        List<Long> ids = claimIds.stream().filter(Objects::nonNull).distinct().toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        Map<Long, List<RepairEvent>> result = new LinkedHashMap<>();
        for (RepairEvent event : repository.findEventsByClaimIds(ids)) {
            result.computeIfAbsent(event.claimId(), key -> new ArrayList<>()).add(event);
        }
        return result;
    }

    private WarrantyClaim latestClaim(List<WarrantyClaim> claims) {
        if (claims == null || claims.isEmpty()) {
            return null;
        }
        return claims.stream()
                .max(Comparator.comparing(WarrantyClaim::receivedAt,
                        Comparator.nullsFirst(Comparator.naturalOrder())))
                .orElse(null);
    }

    private WarrantyLookupItem toLookupItem(
            SerialView serial,
            Warranty warranty,
            WarrantyClaim claim,
            Map<Long, List<RepairEvent>> eventsByClaim
    ) {
        List<RepairStep> timeline = null;
        String repairIssue = null;
        String claimStatus = null;
        if (claim != null) {
            repairIssue = claim.issue();
            claimStatus = claim.status();
            timeline = toTimeline(eventsByClaim.getOrDefault(claim.id(), List.of()));
        }
        return new WarrantyLookupItem(
                serial.serialNumber(),
                serial.customerId() != null
                        ? serial.customerName()
                        : "Khách vãng lai",
                serial.customerId() != null ? serial.customerPhone() : null,
                serial.productName(),
                serial.productBrand(),
                serial.productCategory(),
                formatDate(serial.soldAt()),
                warranty.warrantyMonths(),
                formatDate(warranty.expiresAt()),
                warranty.effectiveStatus(clock.instant()),
                claim != null ? claim.rmaCode() : null,
                repairIssue,
                claimStatus,
                timeline
        );
    }

    private AdminWarrantyRow toAdminRow(
            SerialView serial,
            Warranty warranty,
            WarrantyClaim claim,
            Map<Long, List<RepairEvent>> eventsByClaim
    ) {
        List<RepairStep> timeline = claim == null
                ? List.of()
                : toTimeline(eventsByClaim.getOrDefault(claim.id(), List.of()));
        return new AdminWarrantyRow(
                warranty != null ? warranty.id() : null,
                serial.id(),
                serial.serialNumber(),
                serial.productId(),
                serial.productName(),
                serial.productBrand(),
                serial.customerId(),
                serial.customerId() != null ? serial.customerName() : null,
                serial.customerId() != null ? serial.customerEmail() : null,
                serial.customerId() != null ? serial.customerPhone() : null,
                warranty != null ? warranty.startsAt() : null,
                warranty != null ? warranty.expiresAt() : null,
                warranty != null ? warranty.warrantyMonths() : null,
                warranty != null ? warranty.effectiveStatus(clock.instant()) : null,
                claim != null ? claim.id() : null,
                claim != null ? claim.rmaCode() : null,
                claim != null ? claim.issue() : null,
                claim != null ? claim.status() : null,
                claim != null ? claim.receivedAt() : null,
                claim != null ? claim.resolvedAt() : null,
                timeline
        );
    }

    private List<RepairStep> toTimeline(List<RepairEvent> events) {
        return events.stream()
                .sorted(Comparator.comparing(RepairEvent::stepOrder))
                .map(e -> new RepairStep(
                        String.valueOf(e.stepOrder()),
                        e.title(),
                        e.description(),
                        e.completed(),
                        e.eventAt()))
                .toList();
    }

    private String formatDate(Instant instant) {
        return instant == null
                ? null
                : instant.atZone(ZoneOffset.UTC).toLocalDate().format(DATE_FORMAT);
    }

    private String generateRmaCode() {
        int year = LocalDate.now(clock).getYear();
        for (int attempt = 0; attempt < 20; attempt++) {
            String code = "RMA-" + year + "-" + String.format("%04d", random.nextInt(10000));
            if (!repository.existsByRmaCode(code)) {
                return code;
            }
        }
        return "RMA-" + year + "-" + System.currentTimeMillis() % 1000000;
    }

    private void validateClaimStatus(String status) {
        boolean valid = WarrantyClaim.STATUS_RECEIVED.equals(status)
                || WarrantyClaim.STATUS_DIAGNOSED.equals(status)
                || WarrantyClaim.STATUS_REPAIRING.equals(status)
                || WarrantyClaim.STATUS_TESTING.equals(status)
                || WarrantyClaim.STATUS_RESOLVED.equals(status);
        if (!valid) {
            throw new IllegalArgumentException("Trạng thái claim không hợp lệ: " + status
                    + " (cho phép: RECEIVED, DIAGNOSED, REPAIRING, TESTING, RESOLVED)");
        }
    }
}
