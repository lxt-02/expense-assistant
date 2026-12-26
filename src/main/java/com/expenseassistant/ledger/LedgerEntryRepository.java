package com.expenseassistant.ledger;

import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface LedgerEntryRepository
        extends JpaRepository<LedgerEntry, Long>, JpaSpecificationExecutor<LedgerEntry> {

    @EntityGraph(attributePaths = "category")
    Optional<LedgerEntry> findByIdAndUserId(Long id, Long userId);

    Optional<LedgerEntry> findFirstByUserIdAndEventIdIsNotNullOrderByEventIdDesc(Long userId);

    @EntityGraph(attributePaths = "category")
    List<LedgerEntry> findByUserIdAndEventIdOrderByLineNo(Long userId, Long eventId);

    @Override
    @EntityGraph(attributePaths = "category")
    Page<LedgerEntry> findAll(Specification<LedgerEntry> specification, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = "category")
    List<LedgerEntry> findAll(Specification<LedgerEntry> specification, Sort sort);
}
