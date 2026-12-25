package com.expenseassistant.category;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CategoryRepository extends JpaRepository<Category, Long> {

    List<Category> findByUserIdOrderById(Long userId);

    Optional<Category> findByIdAndUserId(Long id, Long userId);

    boolean existsByUserId(Long userId);
}
