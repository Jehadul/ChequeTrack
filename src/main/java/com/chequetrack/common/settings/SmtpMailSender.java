package com.chequetrack.common.settings;

import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.stereotype.Component;

import java.util.Objects;
import java.util.Properties;

// The mail server from Admin → System settings (falling back to spring.mail.* in the environment). Rebuilt when
// the settings change, so a new server or password is used at once.
@Component
public class SmtpMailSender {

    private final SystemSettings settings;
    private JavaMailSenderImpl cached;
    private int cachedFor;

    public SmtpMailSender(SystemSettings settings) {
        this.settings = settings;
    }

    /** The sender for the current settings, or null when no SMTP server is set. */
    public synchronized JavaMailSender current() {
        String host = settings.text(SettingKeys.SMTP_HOST);
        if (host.isEmpty()) {
            return null;
        }
        int port = settings.integer(SettingKeys.SMTP_PORT);
        String username = settings.text(SettingKeys.SMTP_USERNAME);
        String password = settings.text(SettingKeys.SMTP_PASSWORD);
        boolean startTls = settings.bool(SettingKeys.SMTP_STARTTLS);
        int fingerprint = Objects.hash(host, port, username, password, startTls);
        if (cached == null || cachedFor != fingerprint) {
            JavaMailSenderImpl s = new JavaMailSenderImpl();
            s.setHost(host);
            s.setPort(port);
            s.setDefaultEncoding("UTF-8");
            Properties p = s.getJavaMailProperties();
            if (!username.isEmpty()) {
                s.setUsername(username);
                s.setPassword(password);
                p.put("mail.smtp.auth", "true");
            }
            p.put("mail.smtp.starttls.enable", String.valueOf(startTls));
            if (port == 465) {
                p.put("mail.smtp.ssl.enable", "true");
            }
            p.put("mail.smtp.connectiontimeout", "10000");
            p.put("mail.smtp.timeout", "10000");
            p.put("mail.smtp.writetimeout", "10000");
            cached = s;
            cachedFor = fingerprint;
        }
        return cached;
    }

    /** Why emails cannot be sent right now, or null when they can. */
    public String whyNotSending() {
        if (!settings.mailEnabled()) {
            return "Sending emails is switched off (Admin → System settings)";
        }
        if (settings.text(SettingKeys.SMTP_HOST).isEmpty()) {
            return "No SMTP server is set (Admin → System settings)";
        }
        return null;
    }
}
