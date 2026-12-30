package com.example.expense.repository;

import com.example.expense.entity.PayoutBatchItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface PayoutBatchItemRepository extends JpaRepository<PayoutBatchItem, UUID> {

    boolean existsByReportId(UUID reportId);

    long countByBatchId(UUID batchId);

    List<PayoutBatchItem> findByBatchIdOrderByEmployeeCodeAscReportIdAsc(UUID batchId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from PayoutBatchItem i where i.batch.id = :batchId")
    void deleteAllByBatchId(@Param("batchId") UUID batchId);
}
