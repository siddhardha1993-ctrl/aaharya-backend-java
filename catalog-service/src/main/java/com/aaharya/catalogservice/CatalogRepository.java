package com.aaharya.catalogservice;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import jakarta.persistence.LockModeType;

interface CatalogRepository extends JpaRepository<CatalogEntry,String> {
    List<CatalogEntry> findByKind(String kind);
    Optional<CatalogEntry> findByIdAndKind(String id,String kind);
    Optional<CatalogEntry> findByKindAndSlug(String kind,String slug);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from CatalogEntry e where e.id = :id and e.kind = 'product'")
    Optional<CatalogEntry> lockProduct(String id);
}
