package com.expenseassistant.zalo;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ZaloLinkRepository extends JpaRepository<ZaloLink, Long> {

    Optional<ZaloLink> findByZaloUserId(String zaloUserId);

    Optional<ZaloLink> findByUserId(Long userId);

    boolean existsByUserId(Long userId);
}
