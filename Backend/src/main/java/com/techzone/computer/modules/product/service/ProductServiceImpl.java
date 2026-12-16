package com.techzone.computer.modules.product.service;

import com.techzone.computer.modules.product.dto.ProductResponse;
import com.techzone.computer.modules.product.dto.ProductUpsertRequest;
import com.techzone.computer.modules.product.entity.Product;
import com.techzone.computer.modules.product.event.CatalogProductEventPublisher;
import com.techzone.computer.modules.product.repository.ProductRepository;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Set;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;

@Service
@RequiredArgsConstructor
public class ProductServiceImpl implements ProductService {

    private final ProductRepository repo;
    private final ProductImageService productImageService;
    private final CatalogProductEventPublisher catalogProductEventPublisher;

    @Autowired(required = false)
    private StringRedisTemplate redisTemplate;

    private static final String TRENDING_SEARCH_KEY = "computer-shop:search:trending_keywords";

    private ProductResponse map(Product p) {
        String imgUrl = p.getImageUrl();
        if (imgUrl == null || imgUrl.isBlank()) {
            String art = p.getArt() != null ? p.getArt() : "laptop";
            imgUrl = (art.startsWith("/") || art.startsWith("http")) ? art : "/images/products/" + art + ".svg";
        }

        return new ProductResponse(
            p.getId(),
            p.getSku(),
            p.getName(),
            p.getBrand(),
            p.getCategory(),
            p.getPrice(),
            p.getOldPrice(),
            p.getRating(),
            p.getReviewCount(),
            p.getSold(),
            p.getStock(),
            p.getArt(),
            p.getTint(),
            imgUrl,
            p.getDescription(),
            p.getCreatedAt(),
            p.getBrandId(),
            p.getCategoryId(),
            p.getManufacturerId(),
            p.getSpecifications(),
            p.getWarrantyMonths(),
            p.getActive(),
            p.getPublishedAt()
        );
    }

    @Override
    @Cacheable(value = "products", key = "(#q == null ? '' : #q.trim().toLowerCase()) + '-' + (#category == null ? '' : #category.trim().toLowerCase())", sync = true)
    @Transactional(readOnly = true)
    public List<ProductResponse> find(String q, String category) {
        Specification<Product> s = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.isTrue(root.get("active")));
            if (q != null && !q.isBlank()) {
                predicates.add(cb.like(cb.lower(root.get("name")), "%" + q.toLowerCase().trim() + "%"));
            }
            if (category != null && !category.isBlank() && !category.equalsIgnoreCase("Tất cả")) {
                predicates.add(cb.equal(root.get("category"), category.trim()));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
        if (q != null && !q.isBlank()) {
            recordSearch(q.trim());
        }
        return repo.findAll(s).stream().map(this::map).toList();
    }

    @Override
    @Cacheable(value = "product", key = "#id")
    @Transactional(readOnly = true)
    public ProductResponse get(Long id) {
        Product product = repo.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy sản phẩm ID: " + id));
        if (!Boolean.TRUE.equals(product.getActive())) {
            throw new NoSuchElementException("Không tìm thấy sản phẩm ID: " + id);
        }
        return map(product);
    }

    @Override
    @Transactional
    @CacheEvict(value = {"products", "product", "product_categories", "product_bestsellers", "product_latest"}, allEntries = true)
    public ProductResponse create(ProductUpsertRequest req) {
        String art = req.art() != null ? req.art() : "laptop";
        String img = req.imageUrl();
        if (img == null || img.isBlank()) {
            img = (art.startsWith("/") || art.startsWith("http")) ? art : "/images/products/" + art + ".svg";
        }

        Product p = Product.builder()
                .sku(req.sku() != null && !req.sku().isBlank() ? req.sku() : "SKU-" + System.currentTimeMillis())
                .name(req.name())
                .brand(req.brand() != null ? req.brand() : "Khác")
                .category(req.category())
                .price(req.price())
                .oldPrice(req.oldPrice() != null ? req.oldPrice() : req.price())
                .rating(req.rating() != null ? req.rating() : 5.0)
                .reviewCount(nonNegative(req.reviewCount(), "reviewCount"))
                .sold(nonNegative(req.sold(), "sold"))
                .stock(req.stock() != null ? nonNegative(req.stock(), "stock") : 10)
                .art(art)
                .tint(req.tint() != null ? req.tint() : "#c7d2fe")
                .imageUrl(img)
                .description(req.description())
                .brandId(req.brandId())
                .categoryId(req.categoryId())
                .manufacturerId(req.manufacturerId())
                .specifications(req.specifications())
                .warrantyMonths(req.warrantyMonths())
                .active(req.active() != null ? req.active() : true)
                .publishedAt(req.publishedAt())
                .build();

        p.advanceCatalogVersion();
        Product saved = repo.save(p);
        productImageService.syncPrimaryImage(saved, saved.getImageUrl());
        catalogProductEventPublisher.publish(saved, "UPSERT");
        return map(saved);
    }

    @Override
    @Transactional
    @CacheEvict(value = {"products", "product", "product_categories", "product_bestsellers", "product_latest"}, allEntries = true)
    public ProductResponse update(Long id, ProductUpsertRequest req) {
        Product p = repo.findByIdWithLock(id)
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy sản phẩm ID: " + id));

        if (req.sku() != null && !req.sku().isBlank()) p.setSku(req.sku());
        p.setName(req.name());
        if (req.brand() != null) p.setBrand(req.brand());
        p.setCategory(req.category());
        p.setPrice(req.price());
        if (req.oldPrice() != null) p.setOldPrice(req.oldPrice());
        if (req.rating() != null) p.setRating(req.rating());
        if (req.reviewCount() != null) p.setReviewCount(nonNegative(req.reviewCount(), "reviewCount"));
        if (req.sold() != null) p.setSold(nonNegative(req.sold(), "sold"));
        if (req.stock() != null) p.setStock(nonNegative(req.stock(), "stock"));
        if (req.art() != null) p.setArt(req.art());
        if (req.tint() != null) p.setTint(req.tint());
        if (req.imageUrl() != null) p.setImageUrl(req.imageUrl());
        if (req.description() != null) p.setDescription(req.description());
        if (req.brandId() != null) p.setBrandId(req.brandId());
        if (req.categoryId() != null) p.setCategoryId(req.categoryId());
        if (req.manufacturerId() != null) p.setManufacturerId(req.manufacturerId());
        if (req.specifications() != null) p.setSpecifications(req.specifications());
        if (req.warrantyMonths() != null) p.setWarrantyMonths(req.warrantyMonths());
        if (req.active() != null) p.setActive(req.active());
        if (req.publishedAt() != null) p.setPublishedAt(req.publishedAt());
        p.advanceCatalogVersion();
        Product saved = repo.save(p);
        productImageService.syncPrimaryImage(saved, saved.getImageUrl());
        catalogProductEventPublisher.publish(saved, "UPSERT");
        return map(saved);
    }

    @Override
    @Transactional
    @CacheEvict(value = {"products", "product", "product_categories", "product_bestsellers", "product_latest"}, allEntries = true)
    public void delete(Long id) {
        Product product = repo.findByIdWithLock(id)
                .orElseThrow(() -> new NoSuchElementException(
                        "Không tìm thấy sản phẩm ID: " + id));
        // Preserve the product row because order items and financial audit
        // records reference it. Deactivation is the safe catalog deletion.
        product.setActive(false);
        product.advanceCatalogVersion();
        Product saved = repo.save(product);
        catalogProductEventPublisher.publish(saved, "DEACTIVATE");
    }

    @Override
    @Transactional
    @CacheEvict(value = {"products", "product", "product_categories", "product_bestsellers", "product_latest"}, allEntries = true)
    public ProductResponse deductStock(Long id, Integer quantity) {
        Product product = repo.findByIdWithLock(id)
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy sản phẩm có ID: " + id));
        if (!Boolean.TRUE.equals(product.getActive())) {
            throw new IllegalStateException("Sản phẩm không còn khả dụng để đặt hàng");
        }

        int currentStock = product.getStock() != null ? product.getStock() : 0;
        int qtyToDeduct = quantity != null ? quantity : 0;
        if (qtyToDeduct <= 0) {
            throw new IllegalArgumentException("Số lượng tồn kho phải lớn hơn 0");
        }

        if (currentStock < qtyToDeduct) {
            throw new IllegalStateException("Sản phẩm '" + product.getName() + "' không đủ số lượng tồn kho (còn " + currentStock + ")");
        }

        product.setStock(currentStock - qtyToDeduct);
        try {
            product.setSold(Math.addExact(
                    product.getSold() != null ? product.getSold() : 0,
                    qtyToDeduct));
        } catch (ArithmeticException e) {
            throw new IllegalArgumentException("Số lượng đã bán vượt quá giới hạn cho phép");
        }
        product.advanceCatalogVersion();
        Product saved = repo.save(product);
        catalogProductEventPublisher.publish(saved, "STOCK_CHANGED");
        return map(saved);
    }

    @Override
    @Transactional
    @CacheEvict(value = {"products", "product", "product_categories", "product_bestsellers", "product_latest"}, allEntries = true)
    public ProductResponse restoreStock(Long id, Integer quantity) {
        if (quantity == null || quantity <= 0) {
            throw new IllegalArgumentException("Số lượng hoàn tồn kho phải lớn hơn 0");
        }
        Product product = repo.findByIdWithLock(id)
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy sản phẩm có ID: " + id));
        int currentStock = product.getStock() != null ? product.getStock() : 0;
        int currentSold = product.getSold() != null ? product.getSold() : 0;
        try {
            product.setStock(Math.addExact(currentStock, quantity));
        } catch (ArithmeticException e) {
            throw new IllegalArgumentException("Tổng tồn kho vượt quá giới hạn cho phép");
        }
        product.setSold(Math.max(0, currentSold - quantity));
        product.advanceCatalogVersion();
        Product saved = repo.save(product);
        catalogProductEventPublisher.publish(saved, "STOCK_CHANGED");
        return map(saved);
    }

    private int nonNegative(Integer value, String field) {
        if (value != null && value < 0) {
            throw new IllegalArgumentException(field + " không được âm");
        }
        return value != null ? value : 0;
    }

    @Override
    public void recordSearch(String query) {
        if (query == null || redisTemplate == null) return;
        String term = query.trim().toLowerCase();
        if (term.length() < 2 || term.length() > 50) return;
        try {
            redisTemplate.opsForZSet().incrementScore(TRENDING_SEARCH_KEY, term, 1);
            redisTemplate.expire(TRENDING_SEARCH_KEY, Duration.ofDays(7));
            // Prune ZSet: Keep only top 100 keywords to avoid unbounded memory growth
            Long size = redisTemplate.opsForZSet().size(TRENDING_SEARCH_KEY);
            if (size != null && size > 150) {
                redisTemplate.opsForZSet().removeRange(TRENDING_SEARCH_KEY, 0, size - 101);
            }
        } catch (Exception ignored) {}
    }

    @Override
    public List<String> getTrendingSearches() {
        if (redisTemplate != null) {
            try {
                Set<String> top = redisTemplate.opsForZSet().reverseRange(TRENDING_SEARCH_KEY, 0, 7);
                if (top != null && !top.isEmpty()) {
                    return new ArrayList<>(top);
                }
            } catch (Exception ignored) {}
        }

        List<String> defaults = List.of(
            "Laptop Gaming",
            "RTX 4060",
            "Bàn phím cơ",
            "Màn hình 2K",
            "Logitech G304",
            "Tai nghe chụp tai",
            "Core i7 14700K",
            "RAM 16GB"
        );

        if (redisTemplate != null) {
            try {
                for (int i = 0; i < defaults.size(); i++) {
                    redisTemplate.opsForZSet().add(TRENDING_SEARCH_KEY, defaults.get(i), defaults.size() - i);
                }
                redisTemplate.expire(TRENDING_SEARCH_KEY, Duration.ofDays(7));
            } catch (Exception ignored) {}
        }

        return defaults;
    }

    @Override
    @Cacheable(value = "product_categories", sync = true)
    @Transactional(readOnly = true)
    public List<String> getCategories() {
        return repo.findDistinctCategories();
    }

    @Override
    @Cacheable(value = "product_bestsellers", sync = true)
    @Transactional(readOnly = true)
    public List<ProductResponse> getBestSellers() {
        return repo.findTop10ByActiveTrueOrderBySoldDesc().stream()
                .map(this::map)
                .toList();
    }

    @Override
    @Cacheable(value = "product_latest", sync = true)
    @Transactional(readOnly = true)
    public List<ProductResponse> getLatestProducts() {
        return repo.findTop10ByActiveTrueOrderByCreatedAtDesc().stream()
                .map(this::map)
                .toList();
    }
}
