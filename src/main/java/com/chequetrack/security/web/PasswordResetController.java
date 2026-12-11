package com.chequetrack.security.web;

import com.chequetrack.common.exception.BusinessException;
import com.chequetrack.security.service.PasswordPolicyService;
import com.chequetrack.security.service.PasswordResetService;
import com.chequetrack.security.service.PasswordResetService.InvalidResetTokenException;
import jakarta.validation.Valid;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/** Public self-service forgot-password and reset-password pages. */
@Controller
public class PasswordResetController {

    private final PasswordResetService resetService;
    private final PasswordPolicyService passwordPolicy;

    public PasswordResetController(PasswordResetService resetService, PasswordPolicyService passwordPolicy) {
        this.resetService = resetService;
        this.passwordPolicy = passwordPolicy;
    }

    @GetMapping("/forgot-password")
    public String forgotPasswordForm(@RequestParam(required = false) String sent,
                                     Authentication authentication,
                                     Model model) {
        if (isAuthenticated(authentication)) {
            return "redirect:/";
        }
        model.addAttribute("form", new ForgotPasswordForm());
        model.addAttribute("sent", sent != null);
        return "account/forgot-password";
    }

    @PostMapping("/forgot-password")
    public String requestReset(@Valid @ModelAttribute("form") ForgotPasswordForm form,
                               BindingResult binding,
                               Authentication authentication) {
        if (isAuthenticated(authentication)) {
            return "redirect:/";
        }
        if (binding.hasErrors()) {
            return "account/forgot-password";
        }
        resetService.requestReset(form.getIdentifier());
        return "redirect:/forgot-password?sent";
    }

    @GetMapping("/reset-password")
    public String resetPasswordForm(@RequestParam(required = false) String token, Model model) {
        model.addAttribute("passwordRules", passwordPolicy.describe());
        if (!resetService.isValidToken(token)) {
            model.addAttribute("invalidToken", true);
            model.addAttribute("tokenError",
                    "This password reset link is invalid or has expired. Please request a new one.");
            return "account/reset-password";
        }
        ResetPasswordForm form = new ResetPasswordForm();
        form.setToken(token);
        model.addAttribute("form", form);
        return "account/reset-password";
    }

    @PostMapping("/reset-password")
    public String resetPassword(@Valid @ModelAttribute("form") ResetPasswordForm form,
                                BindingResult binding,
                                Model model) {
        model.addAttribute("passwordRules", passwordPolicy.describe());
        if (binding.hasFieldErrors("token")) {
            model.addAttribute("invalidToken", true);
            model.addAttribute("tokenError",
                    "This password reset link is invalid or has expired. Please request a new one.");
            return "account/reset-password";
        }
        if (binding.hasErrors()) {
            return "account/reset-password";
        }
        try {
            resetService.resetPassword(form.getToken(), form.getNewPassword());
        } catch (InvalidResetTokenException ex) {
            model.addAttribute("invalidToken", true);
            model.addAttribute("tokenError", ex.getMessage());
            return "account/reset-password";
        } catch (BusinessException ex) {
            binding.reject("password", ex.getMessage());
            return "account/reset-password";
        }
        return "redirect:/login?reset";
    }

    private static boolean isAuthenticated(Authentication authentication) {
        return authentication != null
                && !(authentication instanceof AnonymousAuthenticationToken)
                && authentication.isAuthenticated();
    }
}
