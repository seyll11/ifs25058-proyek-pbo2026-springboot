package id.seirama.service;

import id.seirama.domain.port.AccountPersistencePort;
import id.seirama.model.UserAccount;
import id.seirama.model.UserRole;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Service akun: registrasi, profil, manajemen pengguna oleh admin, dan
 * pencatatan login. Semua password selalu di-hash dengan BCrypt.
 */
@Service
public class AccountService {
    private static final String[] AVATARS = {"violet", "blue", "pink", "cyan", "amber", "lime"};

    private final AccountPersistencePort accounts;
    private final PasswordEncoder passwordEncoder;

    public AccountService(AccountPersistencePort accounts, PasswordEncoder passwordEncoder) {
        this.accounts = accounts;
        this.passwordEncoder = passwordEncoder;
    }

    public Optional<UserAccount> findByUsername(String username) {
        if (username == null || username.isBlank()) {
            return Optional.empty();
        }
        return accounts.findByUsername(username.trim());
    }

    public UserAccount require(long id) {
        return accounts.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Pengguna tidak ditemukan."));
    }

    public List<UserAccount> all() {
        return accounts.findAllOrdered();
    }

    public List<UserAccount> recent(int limit) {
        return accounts.findRecent(limit);
    }

    public UserAccount register(String username, String password, String displayName, String email) {
        return create(username, password, displayName, email, UserRole.USER);
    }

    public UserAccount createByAdmin(String username, String password, String displayName, String email,
                                     UserRole role) {
        return create(username, password, displayName, email, role == null ? UserRole.USER : role);
    }

    private UserAccount create(String username, String password, String displayName, String email,
                               UserRole role) {
        String normalized = normalizeUsername(username);
        if (accounts.existsByUsername(normalized)) {
            throw new IllegalArgumentException("Username sudah digunakan. Pilih username lain.");
        }
        String safeDisplayName = clean(displayName, 80);
        if (safeDisplayName == null) {
            safeDisplayName = normalized;
        }
        UserAccount account = new UserAccount(normalized,
                passwordEncoder.encode(password),
                new UserAccount.Profile(safeDisplayName, clean(email, 160)),
                new UserAccount.Access(role, true, avatarFor(normalized)),
                new UserAccount.Timeline(LocalDateTime.now(), null));
        return accounts.save(account);
    }

    public UserAccount updateProfile(long id, String displayName, String email) {
        UserAccount account = require(id);
        String safeDisplayName = clean(displayName, 80);
        if (safeDisplayName == null) {
            throw new IllegalArgumentException("Nama tampilan wajib diisi.");
        }
        account.updateProfile(safeDisplayName, clean(email, 160));
        return accounts.save(account);
    }

    public void changePassword(long id, String currentPassword, String newPassword, String confirmation) {
        UserAccount account = require(id);
        if (currentPassword == null || !passwordEncoder.matches(currentPassword, account.getPasswordHash())) {
            throw new IllegalArgumentException("Password saat ini tidak sesuai.");
        }
        validatePassword(newPassword, confirmation);
        account.changePassword(passwordEncoder.encode(newPassword));
        accounts.save(account);
    }

    public UserAccount adminUpdate(long id, String displayName, String email, UserRole role, boolean active,
                                   String newPassword, String confirmation) {
        UserAccount account = require(id);
        String safeDisplayName = clean(displayName, 80);
        if (safeDisplayName == null) {
            throw new IllegalArgumentException("Nama tampilan wajib diisi.");
        }
        UserRole effectiveRole = role == null ? account.getRole() : role;
        boolean losesAdmin = account.isAdmin() && account.isActive()
                && (effectiveRole != UserRole.ADMIN || !active);
        if (losesAdmin && accounts.countActiveAdmins() <= 1) {
            throw new IllegalArgumentException("Minimal harus ada satu admin aktif. Tambahkan admin lain terlebih dahulu.");
        }
        if (newPassword != null && !newPassword.isBlank()) {
            validatePassword(newPassword, confirmation);
            account.changePassword(passwordEncoder.encode(newPassword));
        }
        account.updateAdministration(safeDisplayName, clean(email, 160), effectiveRole, active);
        return accounts.save(account);
    }

    public void toggleActive(long id) {
        UserAccount account = require(id);
        if (account.isAdmin() && account.isActive() && accounts.countActiveAdmins() <= 1) {
            throw new IllegalArgumentException("Admin aktif terakhir tidak dapat dinonaktifkan.");
        }
        account.updateAdministration(account.getDisplayName(), account.getEmail(), account.getRole(),
                !account.isActive());
        accounts.save(account);
    }

    public UserAccount delete(long id, String actingUsername) {
        UserAccount account = require(id);
        if (account.getUsername().equalsIgnoreCase(actingUsername)) {
            throw new IllegalArgumentException("Kamu tidak dapat menghapus akun yang sedang digunakan.");
        }
        if (account.isAdmin() && accounts.countActiveAdmins() <= 1) {
            throw new IllegalArgumentException("Admin aktif terakhir tidak dapat dihapus.");
        }
        accounts.delete(account);
        return account;
    }

    public void recordLogin(String username) {
        findByUsername(username).ifPresent(account -> {
            account.recordLogin(LocalDateTime.now());
            accounts.save(account);
        });
    }

    /**
     * Menyelaraskan password sebuah akun dengan nilai konfigurasi.
     * Dipakai bootstrap admin supaya akun penilaian selalu bisa masuk.
     *
     * @return {@code true} jika password benar-benar diubah.
     */
    public boolean synchronizePassword(String username, String rawPassword) {
        if (rawPassword == null || rawPassword.isBlank()) {
            return false;
        }
        UserAccount account = findByUsername(username)
                .orElseThrow(() -> new IllegalArgumentException("Pengguna tidak ditemukan."));
        if (passwordEncoder.matches(rawPassword, account.getPasswordHash())) {
            return false;
        }
        account.changePassword(passwordEncoder.encode(rawPassword));
        accounts.save(account);
        return true;
    }

    public long count() {
        return accounts.count();
    }

    public long countActive() {
        return accounts.countActive();
    }

    public long countActiveAdmins() {
        return accounts.countActiveAdmins();
    }

    public boolean usernameExists(String username) {
        return username != null && accounts.existsByUsername(username.trim());
    }

    public boolean validatePassword(String password, String confirmation) {
        if (password == null || password.length() < 8) {
            throw new IllegalArgumentException("Password minimal 8 karakter.");
        }
        if (password.length() > 72) {
            throw new IllegalArgumentException("Password maksimal 72 karakter.");
        }
        if (!password.equals(confirmation)) {
            throw new IllegalArgumentException("Konfirmasi password tidak cocok.");
        }
        return true;
    }

    public String normalizeUsername(String username) {
        if (username == null || username.isBlank()) {
            throw new IllegalArgumentException("Username wajib diisi.");
        }
        String normalized = username.trim().toLowerCase(Locale.ROOT);
        if (!normalized.matches("[a-z0-9._-]{3,40}")) {
            throw new IllegalArgumentException(
                    "Username 3-40 karakter, hanya huruf, angka, titik, garis bawah, atau tanda hubung.");
        }
        return normalized;
    }

    private String clean(String value, int max) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.length() > max ? trimmed.substring(0, max) : trimmed;
    }

    private String avatarFor(String username) {
        return AVATARS[Math.floorMod(username.hashCode(), AVATARS.length)];
    }
}
