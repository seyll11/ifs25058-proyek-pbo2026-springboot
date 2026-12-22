package id.seirama.model;

import java.time.LocalDateTime;

/**
 * Model domain akun pengguna. Tidak bergantung pada framework atau JPA.
 * Password disimpan sebagai hash BCrypt, bukan teks biasa.
 */
public class UserAccount {
    private final Long id;
    private final String username;
    private String passwordHash;
    private String displayName;
    private String email;
    private UserRole role;
    private boolean active;
    private final String avatarVariant;
    private final LocalDateTime createdAt;
    private LocalDateTime lastLoginAt;

    public record Profile(String displayName, String email) { }

    public record Access(UserRole role, boolean active, String avatarVariant) { }

    public record Timeline(LocalDateTime createdAt, LocalDateTime lastLoginAt) { }

    public UserAccount(String username, String passwordHash, Profile profile, Access access, Timeline activity) {
        this(null, username, passwordHash, profile, access, activity);
    }

    public UserAccount(Long id, String username, String passwordHash, Profile profile, Access access,
                       Timeline activity) {
        this.id = id;
        this.username = username;
        this.passwordHash = passwordHash;
        this.displayName = profile.displayName();
        this.email = profile.email();
        this.role = access.role() == null ? UserRole.USER : access.role();
        this.active = access.active();
        this.avatarVariant = access.avatarVariant() == null ? "violet" : access.avatarVariant();
        this.createdAt = activity.createdAt() == null ? LocalDateTime.now() : activity.createdAt();
        this.lastLoginAt = activity.lastLoginAt();
    }

    public void updateProfile(String displayName, String email) {
        this.displayName = displayName;
        this.email = email;
    }

    public void updateAdministration(String displayName, String email, UserRole role, boolean active) {
        this.displayName = displayName;
        this.email = email;
        this.role = role == null ? UserRole.USER : role;
        this.active = active;
    }

    public void changePassword(String encodedPassword) {
        this.passwordHash = encodedPassword;
    }

    public void recordLogin(LocalDateTime moment) {
        this.lastLoginAt = moment;
    }

    public boolean isAdmin() {
        return role == UserRole.ADMIN;
    }

    public String getInitials() {
        String source = displayName == null || displayName.isBlank() ? username : displayName;
        if (source == null || source.isBlank()) {
            return "M";
        }
        String[] parts = source.trim().split("\\s+");
        if (parts.length == 1) {
            return parts[0].substring(0, 1).toUpperCase();
        }
        return (parts[0].substring(0, 1) + parts[parts.length - 1].substring(0, 1)).toUpperCase();
    }

    public String getFirstName() {
        String source = displayName == null || displayName.isBlank() ? username : displayName;
        if (source == null || source.isBlank()) {
            return "Teman";
        }
        return source.trim().split("\\s+")[0];
    }

    public Long getId() { return id; }
    public String getUsername() { return username; }
    public String getPasswordHash() { return passwordHash; }
    public String getDisplayName() { return displayName; }
    public String getEmail() { return email; }
    public UserRole getRole() { return role; }
    public boolean isActive() { return active; }
    public String getAvatarVariant() { return avatarVariant; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getLastLoginAt() { return lastLoginAt; }
}
