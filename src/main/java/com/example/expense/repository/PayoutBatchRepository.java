package com.example.expense.repository;

import com.example.expense.entity.PayoutBatch;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface PayoutBatchRepository extends JpaRepository<PayoutBatch, UUID> {

    Optional<PayoutBatch> findByIdempotencyKey(String idempotencyKey);

    Optional<PayoutBatch> findByReference(String reference);

    boolean existsByReference(String reference);

    @Query("select distinct b from PayoutBatch b "
            + "left join fetch b.items i "
            + "left join fetch i.report r "
            + "where b.id = :id "
            + "order by i.employeeCode asc, r.id asc")
    Optional<PayoutBatch> findWithItemsById(@Param("id") UUID id);

    @Query("select distinct b from PayoutBatch b "
            + "left join fetch b.items i "
            + "left join fetch i.report r "
            + "where b.idempotencyKey = :idempotencyKey "
            + "order by i.employeeCode asc, r.id asc")
    Optional<PayoutBatch> findWithItemsByIdempotencyKey(@Param("idempotencyKey") String idempotencyKey);
}
