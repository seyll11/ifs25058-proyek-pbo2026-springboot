package id.seirama.web;

import id.seirama.model.UserAccount;
import id.seirama.service.AccountService;
import id.seirama.usecase.PlayHistoryService;
import id.seirama.web.form.PasswordForm;
import id.seirama.web.form.ProfileForm;
import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class ProfileController {
    private static final String PROFILE_FORM = "profileForm";
    private static final String PASSWORD_FORM = "passwordForm";
    private static final String PROFILE = "profile";
    private final AccountService accounts;
    private final PlayHistoryService history;

    public ProfileController(AccountService accounts, PlayHistoryService history) {
        this.accounts = accounts;
        this.history = history;
    }

    @GetMapping("/profile")
    public String profile(Authentication authentication, Model model) {
        UserAccount account = current(authentication);
        if (!model.containsAttribute(PROFILE_FORM)) {
            model.addAttribute(PROFILE_FORM, new ProfileForm(account));
        }
        if (!model.containsAttribute(PASSWORD_FORM)) {
            model.addAttribute(PASSWORD_FORM, new PasswordForm());
        }
        populate(model, account);
        return PROFILE;
    }

    @PostMapping("/profile")
    public String updateProfile(@Valid @ModelAttribute(PROFILE_FORM) ProfileForm form, BindingResult result,
                                Authentication authentication, Model model, RedirectAttributes redirect) {
        UserAccount account = current(authentication);
        if (result.hasErrors()) {
            model.addAttribute(PASSWORD_FORM, new PasswordForm());
            populate(model, account);
            return PROFILE;
        }
        try {
            accounts.updateProfile(account.getId(), form.getDisplayName(), form.getEmail());
            redirect.addFlashAttribute("notice", "Profil berhasil diperbarui.");
            return "redirect:/profile";
        } catch (IllegalArgumentException exception) {
            result.reject("profile.failed", exception.getMessage());
            model.addAttribute(PASSWORD_FORM, new PasswordForm());
            populate(model, account);
            return PROFILE;
        }
    }

    @PostMapping("/profile/password")
    public String changePassword(@Valid @ModelAttribute(PASSWORD_FORM) PasswordForm form, BindingResult result,
                                 Authentication authentication, Model model, RedirectAttributes redirect) {
        UserAccount account = current(authentication);
        if (result.hasErrors()) {
            model.addAttribute(PROFILE_FORM, new ProfileForm(account));
            populate(model, account);
            return PROFILE;
        }
        try {
            accounts.changePassword(account.getId(), form.getCurrentPassword(), form.getNewPassword(),
                    form.getConfirmPassword());
            redirect.addFlashAttribute("notice", "Password berhasil diganti.");
            return "redirect:/profile";
        } catch (IllegalArgumentException exception) {
            result.reject("password.failed", exception.getMessage());
            model.addAttribute(PROFILE_FORM, new ProfileForm(account));
            populate(model, account);
            return PROFILE;
        }
    }

    private void populate(Model model, UserAccount account) {
        model.addAttribute("activeTab", PROFILE);
        model.addAttribute("playCount", history.countForUser(account.getUsername()));
        model.addAttribute("recentPlays", history.recent(account.getUsername(), 5));
    }

    private UserAccount current(Authentication authentication) {
        return accounts.findByUsername(authentication.getName())
                .orElseThrow(() -> new IllegalArgumentException("Akun tidak ditemukan."));
    }
}
