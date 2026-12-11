package com.chequetrack.organization.web;

import com.chequetrack.common.exception.BusinessException;
import com.chequetrack.common.settings.SettingDef;
import com.chequetrack.common.settings.SettingKeys;
import com.chequetrack.common.settings.SmtpMailSender;
import com.chequetrack.common.settings.SystemSettings;
import com.chequetrack.organization.OrganizationPermissions;
import com.chequetrack.security.service.CurrentUser;
import jakarta.mail.internet.MimeMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Controller
@RequestMapping("/admin/settings")
@PreAuthorize("hasAuthority('" + OrganizationPermissions.SYSTEM_SETTINGS + "')")
public class SystemSettingsController {

    private final SystemSettings settings;
    private final SmtpMailSender mailSender;

    public SystemSettingsController(SystemSettings settings, SmtpMailSender mailSender) {
        this.settings = settings;
        this.mailSender = mailSender;
    }

    /** One setting as the page shows it; {@code value} is the submitted text after a refused save. */
    public record Row(SettingDef def, String value, String defaultValue, boolean overridden) {
        public String id() {
            return def.key().replaceAll("[^A-Za-z0-9]", "-");
        }
    }

    @GetMapping
    public String page(Model model) {
        return show(model, null);
    }

    @PostMapping
    public String save(@RequestParam Map<String, String> params, Model model, RedirectAttributes redirect) {
        try {
            settings.save(params, CurrentUser.get().getUsername());
            redirect.addFlashAttribute("successMessage", "Settings saved. They apply straight away.");
            return "redirect:/admin/settings";
        } catch (BusinessException ex) {
            model.addAttribute("errorMessage", ex.getMessage() + " Nothing was saved.");
            return show(model, params);
        }
    }

    @PostMapping("/reset")
    public String reset(@RequestParam String key, RedirectAttributes redirect) {
        SettingDef def = SettingKeys.BY_KEY.get(key);
        settings.reset(key, CurrentUser.get().getUsername());
        if (def != null) {
            redirect.addFlashAttribute("successMessage", "'" + def.label() + "' is back to the default.");
        }
        return "redirect:/admin/settings#" + anchor(def);
    }

    /** Sends one email through the saved SMTP settings, even while sending is switched off, to check them. */
    @PostMapping("/test-email")
    public String testEmail(@RequestParam String to, RedirectAttributes redirect) {
        String address = to == null ? "" : to.trim();
        if (!address.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")) {
            redirect.addFlashAttribute("errorMessage", "Enter a valid email address for the test.");
            return "redirect:/admin/settings#email";
        }
        JavaMailSender sender = mailSender.current();
        if (sender == null) {
            redirect.addFlashAttribute("errorMessage", "Set the SMTP server and save first.");
            return "redirect:/admin/settings#email";
        }
        try {
            MimeMessage msg = sender.createMimeMessage();
            MimeMessageHelper h = new MimeMessageHelper(msg, false, "UTF-8");
            h.setFrom(settings.mailFrom());
            h.setTo(address);
            h.setSubject("ChequeTrack test email");
            h.setText("<p>This test email shows that ChequeTrack can send through "
                    + settings.text(SettingKeys.SMTP_HOST) + ".</p>", true);
            sender.send(msg);
            redirect.addFlashAttribute("successMessage", "Test email sent to " + address + ". Check that inbox (and spam)."
                    + (settings.mailEnabled() ? "" : " Remember to switch on Send emails."));
        } catch (Exception ex) {
            redirect.addFlashAttribute("errorMessage", "The test email failed: " + ex.getMessage());
        }
        return "redirect:/admin/settings#email";
    }

    private String show(Model model, Map<String, String> submitted) {
        Map<String, List<Row>> groups = new LinkedHashMap<>();
        for (SettingDef def : SettingKeys.ALL) {
            String value = submitted != null && submitted.containsKey(def.key()) && def.type() != SettingDef.Type.SECRET
                    ? submitted.get(def.key()) : settings.display(def);
            if (submitted != null && def.type() == SettingDef.Type.BOOL) {
                value = String.valueOf("true".equals(submitted.get(def.key())));
            }
            groups.computeIfAbsent(def.group(), g -> new ArrayList<>())
                    .add(new Row(def, value, settings.defaultDisplay(def), settings.isOverridden(def.key())));
        }
        Map<String, String> anchors = new LinkedHashMap<>();
        groups.forEach((group, rows) -> anchors.put(group, anchor(rows.get(0).def())));
        model.addAttribute("groups", groups);
        model.addAttribute("anchors", anchors);
        model.addAttribute("sendingProblem", mailSender.whyNotSending());
        return "admin/settings";
    }

    private static String anchor(SettingDef def) {
        return def == null ? "" : def.group().toLowerCase().replaceAll("[^a-z]+", "-").replaceAll("^-|-$", "");
    }
}
