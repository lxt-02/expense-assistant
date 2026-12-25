package com.expenseassistant.zalo;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** Connects one Zalo account to one web account (BR-02). */
@Entity
@Table(name = "zalo_links")
public class ZaloLink {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false, length = 100)
    private String zaloUserId;

    @Column(nullable = false, updatable = false)
    private Long userId;

    @Column(nullable = false, updatable = false)
    private Instant linkedAt = Instant.now();

    protected ZaloLink() {
        // Required by JPA
    }

    public ZaloLink(String zaloUserId, Long userId) {
        this.zaloUserId = zaloUserId;
        this.userId = userId;
    }

    public Long getId() {
        return id;
    }

    public String getZaloUserId() {
        return zaloUserId;
    }

    public Long getUserId() {
        return userId;
    }

    public Instant getLinkedAt() {
        return linkedAt;
    }
}
