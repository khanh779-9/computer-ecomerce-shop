package com.techzone.catalog.domain.repository;

import com.techzone.catalog.domain.model.CatalogProductChangedEvent;
import com.techzone.catalog.domain.model.CatalogProjectionResult;

/** Atomic inbox + read-model projection port. */
public interface CatalogProductProjectionRepository {

    CatalogProjectionResult apply(CatalogProductChangedEvent event);
}
