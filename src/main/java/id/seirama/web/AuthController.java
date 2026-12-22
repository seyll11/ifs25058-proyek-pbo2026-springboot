package id.seirama.web;

import id.seirama.service.AccountService;
import id.seirama.web.form.RegisterForm;
import jakarta.validation.Valid;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class AuthController {
    private static final String REGISTER = "register";
    private final AccountService accounts;

    public AuthController(AccountService accounts) {
        this.accounts = accounts;
    }

    @GetMapping("/login")
    public String login(Authentication authentication) {
        if (isLoggedIn(authentication)) {
            return "redirect:/";
        }
        return "login";
    }

    @GetMapping("/register")
    public String registerPage(Model model, Authentication authentication) {
        if (isLoggedIn(authentication)) {
            return "redirect:/";
        }
        if (!model.containsAttribute("form")) {
            model.addAttribute("form", new RegisterForm());
        }
        return REGISTER;
    }

    @PostMapping("/register")
    public String register(@Valid @ModelAttribute("form") RegisterForm form, BindingResult result,
                           RedirectAttributes redirect) {
        if (form.getPassword() != null && !form.getPassword().equals(form.getConfirmPassword())) {
            result.rejectValue("confirmPassword", "password.mismatch",
                    "Konfirmasi password tidak cocok.");
        }
        if (!result.hasFieldErrors("username") && accounts.usernameExists(form.getUsername())) {
            result.rejectValue("username", "username.exists",
                    "Username sudah digunakan. Pilih username lain.");
        }
        if (result.hasErrors()) {
            return REGISTER;
        }
        try {
            accounts.register(form.getUsername(), form.getPassword(), form.getDisplayName(), form.getEmail());
            redirect.addFlashAttribute("notice", "Akun berhasil dibuat. Silakan masuk ke Seirama.");
            return "redirect:/login?registered";
        } catch (IllegalArgumentException exception) {
            result.reject("register.failed", exception.getMessage());
            return REGISTER;
        }
    }

    private boolean isLoggedIn(Authentication authentication) {
        return authentication != null && authentication.isAuthenticated()
                && !(authentication instanceof AnonymousAuthenticationToken);
    }
}
