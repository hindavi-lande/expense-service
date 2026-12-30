package com.example.expense.repository;

import com.example.expense.entity.ExpenseItem;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface ExpenseItemRepository extends JpaRepository<ExpenseItem, UUID> {
}
