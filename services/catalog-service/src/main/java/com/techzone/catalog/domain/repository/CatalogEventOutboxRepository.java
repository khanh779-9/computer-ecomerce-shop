package com.techzone.catalog.domain.repository;

import com.techzone.catalog.domain.model.CatalogOutboxEvent;

/** Transactional outbox port for catalog.product.changed events. */
public interface CatalogEventOutboxRepository {

    void enqueue(CatalogOutboxEvent event);
}
