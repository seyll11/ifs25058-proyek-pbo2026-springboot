package id.seirama.service;

import id.seirama.domain.port.AccountPersistencePort;
import id.seirama.model.UserAccount;
import id.seirama.model.UserRole;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AccountServiceCoverageTest {
    private final AccountPersistencePort port = mock(AccountPersistencePort.class);
    private final PasswordEncoder encoder = mock(PasswordEncoder.class);
    private final AccountService service = new AccountService(port, encoder);

    private UserAccount stored(UserRole role, boolean active) {
        UserAccount account = new UserAccount(1L, "budi", "hash", new UserAccount.Profile(null, null),
                new UserAccount.Access(role, active, null), new UserAccount.Timeline(null, null));
        when(port.findById(1L)).thenReturn(Optional.of(account));
        when(port.findByUsername("budi")).thenReturn(Optional.of(account));
        when(port.save(any())).thenAnswer(call -> call.getArgument(0));
        when(encoder.encode(any())).thenReturn("baru");
        return account;
    }

    @Test
    void protectsLastAdmin() {
        stored(UserRole.ADMIN, true);
        when(port.countActiveAdmins()).thenReturn(1L);

        assertThrows(IllegalArgumentException.class, () -> service.toggleActive(1L));
        assertThrows(IllegalArgumentException.class, () -> service.delete(1L, "lain"));
        assertThrows(IllegalArgumentException.class, () -> service.delete(1L, "BUDI"));
        assertThrows(IllegalArgumentException.class,
                () -> service.adminUpdate(1L, "B", null, UserRole.USER, true, null, null));
        assertThrows(IllegalArgumentException.class,
                () -> service.adminUpdate(1L, "B", null, UserRole.ADMIN, false, null, null));
        assertThrows(IllegalArgumentException.class,
                () -> service.adminUpdate(1L, " ", null, null, true, null, null));
    }

    @Test
    void updatesAndDeletesRegularUser() {
        UserAccount account = stored(UserRole.USER, true);

        assertEquals("B", service.adminUpdate(1L, "B", " ", null, true, "password123", "password123")
                .getDisplayName());
        assertEquals("C", service.adminUpdate(1L, "C", "c@x.id", UserRole.ADMIN, true, " ", null)
                .getDisplayName());
        account.updateAdministration("C", null, null, true);
        service.toggleActive(1L);
        assertFalse(account.isActive());
        assertSame(account, service.delete(1L, "lain"));
        assertThrows(IllegalArgumentException.class, () -> service.updateProfile(1L, " ", null));
    }

    @Test
    void synchronizesPassword() {
        stored(UserRole.USER, true);

        assertFalse(service.synchronizePassword("budi", null));
        assertFalse(service.synchronizePassword("budi", " "));
        assertTrue(service.synchronizePassword("budi", "password123"));
        when(encoder.matches("sama", "baru")).thenReturn(true);
        assertFalse(service.synchronizePassword("budi", "sama"));
        assertThrows(IllegalArgumentException.class, () -> service.synchronizePassword("x", "password123"));
    }

    @Test
    void validatesInput() {
        stored(UserRole.USER, true);

        assertTrue(service.findByUsername(" ").isEmpty());
        assertTrue(service.findByUsername(null).isEmpty());
        assertFalse(service.usernameExists(null));
        assertThrows(IllegalArgumentException.class, () -> service.require(9L));
        assertThrows(IllegalArgumentException.class, () -> service.normalizeUsername(null));
        assertThrows(IllegalArgumentException.class, () -> service.normalizeUsername(" "));
        assertThrows(IllegalArgumentException.class, () -> service.normalizeUsername("a b"));
        assertThrows(IllegalArgumentException.class, () -> service.validatePassword(null, null));
        assertThrows(IllegalArgumentException.class, () -> service.validatePassword("abc", "abc"));
        String tooLong = "a".repeat(73);
        assertThrows(IllegalArgumentException.class, () -> service.validatePassword(tooLong, tooLong));
        assertThrows(IllegalArgumentException.class, () -> service.validatePassword("password1", "password2"));
        assertThrows(IllegalArgumentException.class,
                () -> service.changePassword(1L, null, "password123", "password123"));
        assertThrows(IllegalArgumentException.class,
                () -> service.changePassword(1L, "salah", "password123", "password123"));
        assertEquals("dini", service.createByAdmin("Dini", "password123", " ", null, null).getDisplayName());
        when(port.existsByUsername("dini")).thenReturn(true);
        assertThrows(IllegalArgumentException.class,
                () -> service.register("dini", "password123", "D", null));
    }
}
