package id.seirama.web;

import id.seirama.model.UserAccount;
import id.seirama.model.UserRole;
import id.seirama.service.AccountService;
import id.seirama.usecase.MusicService;
import id.seirama.usecase.PlayHistoryService;
import id.seirama.web.form.UserCreateForm;
import id.seirama.web.form.UserEditForm;
import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;

@Controller
@RequestMapping("/admin")
public class AdminController {
    private static final String ADMIN = "admin";
    private static final String ACTIVE_TAB = "activeTab";
    private static final String ADMIN_SECTION = "adminSection";
    private static final String PLAYLISTS = "playlists";
    private static final String USERS = "users";
    private static final String ROLES = "roles";
    private static final String ADMIN_USER_FORM = "admin/user-form";
    private static final String NOTICE = "notice";
    private static final String REDIRECT_ADMIN_USERS = "redirect:/admin/users";
    private final AccountService accounts;
    private final MusicService music;
    private final PlayHistoryService history;

    public AdminController(AccountService accounts, MusicService music, PlayHistoryService history) {
        this.accounts = accounts;
        this.music = music;
        this.history = history;
    }

    @GetMapping
    public String dashboard(Model model) {
        var songs = music.songs();
        var playlists = music.playlists();
        var insights = music.insights();
        List<UserAccount> users = accounts.all();
        model.addAttribute(ACTIVE_TAB, ADMIN);
        model.addAttribute(ADMIN_SECTION, "dashboard");
        model.addAttribute("totalUsers", users.size());
        model.addAttribute("activeUsers", accounts.countActive());
        model.addAttribute("adminUsers", accounts.countActiveAdmins());
        model.addAttribute("newUsersThisMonth", users.stream()
                .filter(user -> user.getCreatedAt() != null
                        && user.getCreatedAt().getMonth() == java.time.LocalDate.now().getMonth()
                        && user.getCreatedAt().getYear() == java.time.LocalDate.now().getYear())
                .count());
        model.addAttribute("insights", insights);
        model.addAttribute("songs", songs);
        model.addAttribute(PLAYLISTS, playlists);
        model.addAttribute("totalPlays", history.count());
        model.addAttribute("recentPlays", history.recentAll(8));
        model.addAttribute("recentUsers", accounts.recent(5));
        model.addAttribute("activity", history.lastSevenDays());
        model.addAttribute("popularPlaylists", playlists.stream()
                .sorted((left, right) -> Integer.compare(right.getTracks().size(), left.getTracks().size()))
                .limit(5).toList());
        return "admin/dashboard";
    }

    @GetMapping("/users")
    public String users(@RequestParam(required = false) String q, Model model) {
        List<UserAccount> users = accounts.all();
        if (q != null && !q.isBlank()) {
            String needle = q.trim().toLowerCase();
            users = users.stream()
                    .filter(user -> contains(user.getUsername(), needle)
                            || contains(user.getDisplayName(), needle)
                            || contains(user.getEmail(), needle))
                    .toList();
        }
        model.addAttribute(ACTIVE_TAB, ADMIN);
        model.addAttribute(ADMIN_SECTION, USERS);
        model.addAttribute(USERS, users);
        model.addAttribute("q", q == null ? "" : q);
        model.addAttribute("totalUsers", accounts.count());
        model.addAttribute("activeUsers", accounts.countActive());
        model.addAttribute("totalAdmins", accounts.countActiveAdmins());
        return "admin/users";
    }

    @GetMapping("/users/new")
    public String newUser(Model model) {
        model.addAttribute(ACTIVE_TAB, ADMIN);
        model.addAttribute(ADMIN_SECTION, USERS);
        model.addAttribute("form", new UserCreateForm());
        model.addAttribute(ROLES, UserRole.values());
        return ADMIN_USER_FORM;
    }

    @PostMapping("/users")
    public String createUser(@Valid @ModelAttribute("form") UserCreateForm form, BindingResult result,
                             Model model, RedirectAttributes redirect) {
        if (form.getPassword() != null && !form.getPassword().equals(form.getConfirmPassword())) {
            result.rejectValue("confirmPassword", "password.mismatch", "Konfirmasi password tidak cocok.");
        }
        if (!result.hasFieldErrors("username") && accounts.usernameExists(form.getUsername())) {
            result.rejectValue("username", "username.exists", "Username sudah digunakan.");
        }
        if (result.hasErrors()) {
            model.addAttribute(ACTIVE_TAB, ADMIN);
            model.addAttribute(ADMIN_SECTION, USERS);
            model.addAttribute(ROLES, UserRole.values());
            return ADMIN_USER_FORM;
        }
        try {
            accounts.createByAdmin(form.getUsername(), form.getPassword(), form.getDisplayName(),
                    form.getEmail(), form.getRole());
            redirect.addFlashAttribute(NOTICE, "Pengguna baru berhasil dibuat.");
            return REDIRECT_ADMIN_USERS;
        } catch (IllegalArgumentException exception) {
            result.reject("user.failed", exception.getMessage());
            model.addAttribute(ACTIVE_TAB, ADMIN);
            model.addAttribute(ADMIN_SECTION, USERS);
            model.addAttribute(ROLES, UserRole.values());
            return ADMIN_USER_FORM;
        }
    }

    @GetMapping("/users/{id}/edit")
    public String editUser(@PathVariable long id, Model model) {
        UserAccount account = accounts.require(id);
        model.addAttribute(ACTIVE_TAB, ADMIN);
        model.addAttribute(ADMIN_SECTION, USERS);
        model.addAttribute("form", new UserEditForm(account));
        model.addAttribute("user", account);
        model.addAttribute(ROLES, UserRole.values());
        return ADMIN_USER_FORM;
    }

    @PostMapping("/users/{id}")
    public String updateUser(@PathVariable long id, @Valid @ModelAttribute("form") UserEditForm form,
                             BindingResult result, Model model, RedirectAttributes redirect) {
        if (form.getNewPassword() != null && !form.getNewPassword().isBlank()
                && !form.getNewPassword().equals(form.getConfirmPassword())) {
            result.rejectValue("confirmPassword", "password.mismatch", "Konfirmasi password tidak cocok.");
        }
        if (result.hasErrors()) {
            model.addAttribute(ACTIVE_TAB, ADMIN);
            model.addAttribute(ADMIN_SECTION, USERS);
            model.addAttribute("user", accounts.require(id));
            model.addAttribute(ROLES, UserRole.values());
            return ADMIN_USER_FORM;
        }
        try {
            accounts.adminUpdate(id, form.getDisplayName(), form.getEmail(), form.getRole(), form.isActive(),
                    form.getNewPassword(), form.getConfirmPassword());
            redirect.addFlashAttribute(NOTICE, "Data pengguna berhasil diperbarui.");
            return REDIRECT_ADMIN_USERS;
        } catch (IllegalArgumentException exception) {
            result.reject("user.failed", exception.getMessage());
            model.addAttribute(ACTIVE_TAB, ADMIN);
            model.addAttribute(ADMIN_SECTION, USERS);
            model.addAttribute("user", accounts.require(id));
            model.addAttribute(ROLES, UserRole.values());
            return ADMIN_USER_FORM;
        }
    }

    @PostMapping("/users/{id}/toggle")
    public String toggleUser(@PathVariable long id, RedirectAttributes redirect) {
        try {
            accounts.toggleActive(id);
            redirect.addFlashAttribute(NOTICE, "Status pengguna diperbarui.");
        } catch (IllegalArgumentException exception) {
            redirect.addFlashAttribute("error", exception.getMessage());
        }
        return REDIRECT_ADMIN_USERS;
    }

    @PostMapping("/users/{id}/delete")
    public String deleteUser(@PathVariable long id, Authentication authentication, RedirectAttributes redirect) {
        try {
            UserAccount removed = accounts.delete(id, authentication.getName());
            history.deleteForUser(removed.getUsername());
            redirect.addFlashAttribute(NOTICE, "Pengguna berhasil dihapus.");
        } catch (IllegalArgumentException exception) {
            redirect.addFlashAttribute("error", exception.getMessage());
        }
        return REDIRECT_ADMIN_USERS;
    }

    @GetMapping("/music")
    public String music(@RequestParam(required = false) String q, Model model) {
        var songs = music.songs();
        if (q != null && !q.isBlank()) {
            String needle = q.trim().toLowerCase();
            songs = songs.stream()
                    .filter(song -> contains(song.getTitle(), needle)
                            || contains(song.getArtist(), needle)
                            || contains(song.getGenre(), needle))
                    .toList();
        }
        model.addAttribute(ACTIVE_TAB, ADMIN);
        model.addAttribute(ADMIN_SECTION, "music");
        model.addAttribute("songs", songs);
        model.addAttribute("q", q == null ? "" : q);
        return "admin/music";
    }

    @GetMapping("/playlists")
    public String playlists(@RequestParam(required = false) String q, Model model) {
        var playlists = music.playlists();
        if (q != null && !q.isBlank()) {
            String needle = q.trim().toLowerCase();
            playlists = playlists.stream()
                    .filter(playlist -> contains(playlist.getName(), needle)
                            || contains(playlist.getActivityTag(), needle))
                    .toList();
        }
        model.addAttribute(ACTIVE_TAB, ADMIN);
        model.addAttribute(ADMIN_SECTION, PLAYLISTS);
        model.addAttribute(PLAYLISTS, playlists);
        model.addAttribute("q", q == null ? "" : q);
        return "admin/playlists";
    }

    private boolean contains(String value, String needle) {
        return value != null && value.toLowerCase().contains(needle);
    }
}
