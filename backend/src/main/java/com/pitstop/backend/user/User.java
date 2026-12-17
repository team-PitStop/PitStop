package com.pitstop.backend.user;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;

/**
 * A registered PitStop user. Mirrors the {@code users} table created by
 * {@code V1__create_users_table.sql}. Kept intentionally minimal so it reconciles
 * cleanly when the registration story (US-1) merges its own changes to this table.
 */
@Entity
@Table(name = "users")
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String email;

    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    // Set by the database default (now()); never written by the app.
    @Column(name = "created_at", nullable = false, insertable = false, updatable = false)
    private OffsetDateTime createdAt;

    // specs/001-guest-garage: a visitor trying Pit Stop with no account.
    @Column(nullable = false)
    private boolean guest = false;

    @Column(name = "guest_expires_at")
    private OffsetDateTime guestExpiresAt;

    protected User() {
        // Required by JPA.
    }

    public User(String email, String passwordHash) {
        this.email = email;
        this.passwordHash = passwordHash;
    }

    public Long getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public void setPasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public boolean isGuest() {
        return guest;
    }

    public void setGuest(boolean guest) {
        this.guest = guest;
    }

    public OffsetDateTime getGuestExpiresAt() {
        return guestExpiresAt;
    }

    public void setGuestExpiresAt(OffsetDateTime guestExpiresAt) {
        this.guestExpiresAt = guestExpiresAt;
    }
}
