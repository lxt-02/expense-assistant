package com.expenseassistant.user;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "users")
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String email;

    @Column(nullable = false)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Role role = Role.USER;

    @Column(nullable = false)
    private boolean aiConsent;

    @Column(nullable = false)
    private boolean weeklyReport;

    @Column(nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    /** Null until the user opened the link in the registration email. */
    private Instant emailVerifiedAt;

    protected User() {
        // Required by JPA
    }

    public User(String email, String passwordHash) {
        this.email = email;
        this.passwordHash = passwordHash;
    }

    /** The email belongs to whoever opened the link, so the password of that registration counts. */
    public void verifyEmail(String passwordHash, Instant verifiedAt) {
        this.passwordHash = passwordHash;
        this.emailVerifiedAt = verifiedAt;
    }

    public void changePassword(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    public void changeSettings(boolean aiConsent, boolean weeklyReport) {
        this.aiConsent = aiConsent;
        this.weeklyReport = weeklyReport;
    }

    public void changeAiConsent(boolean aiConsent) {
        this.aiConsent = aiConsent;
    }

    public void makeAdmin() {
        this.role = Role.ADMIN;
    }

    public boolean isEmailVerified() {
        return emailVerifiedAt != null;
    }

    public Long getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public Role getRole() {
        return role;
    }

    public boolean isAiConsent() {
        return aiConsent;
    }

    public boolean isWeeklyReport() {
        return weeklyReport;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
