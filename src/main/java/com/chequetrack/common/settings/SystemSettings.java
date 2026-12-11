package com.chequetrack.common.settings;

import com.chequetrack.common.event.AuditEvent;
import com.chequetrack.common.event.Changes;
import com.chequetrack.common.exception.BusinessException;
import com.chequetrack.common.settings.SettingDef.Type;
import org.springframework.boot.convert.DurationStyle;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// Settings changed from Admin → System settings, falling back to application.properties. Read on every use,
// so a change takes effect at once without a restart. Values are cached in memory and reloaded after a save.
@Service
public class SystemSettings {

    private static final Pattern DAILY_CRON = Pattern.compile("0 (\\d{1,2}) (\\d{1,2}) \\* \\* \\*");
    private static final Pattern TIME = Pattern.compile("([01]?\\d|2[0-3]):([0-5]\\d)");
    private static final Pattern HOST = Pattern.compile("[A-Za-z0-9]([A-Za-z0-9.-]{0,253})");
    private static final Pattern LANGUAGE = Pattern.compile("[a-z0-9_]{2,30}(\\+[a-z0-9_]{2,30}){0,3}");

    private final JdbcTemplate jdbc;
    private final Environment env;
    private final ApplicationEventPublisher events;
    private final Clock clock;
    private final SecretKeySpec key;
    private final SecureRandom random = new SecureRandom();
    private volatile Map<String, String> overrides;

    public SystemSettings(JdbcTemplate jdbc, Environment env, ApplicationEventPublisher events, Clock clock) {
        this.jdbc = jdbc;
        this.env = env;
        this.events = events;
        this.clock = clock;
        this.key = new SecretKeySpec(keyBytes(env), "AES");
    }

    // ---- reading -------------------------------------------------------------------------------

    /** The value in storage form: the saved override, else application.properties, else the built-in default. */
    public String raw(String key) {
        String saved = overrides().get(key);
        if (saved != null) {
            return saved;
        }
        String fromFile = env.getProperty(key);
        if (fromFile != null) {
            return fromFile;
        }
        SettingDef def = SettingKeys.BY_KEY.get(key);
        return def == null ? null : def.fallback();
    }

    public String text(String key) {
        String v = raw(key);
        return v == null ? "" : v.trim();
    }

    public int integer(String key) {
        try {
            return Integer.parseInt(text(key));
        } catch (NumberFormatException ex) {
            return Integer.parseInt(SettingKeys.BY_KEY.get(key).fallback());
        }
    }

    public boolean bool(String key) {
        return Boolean.parseBoolean(text(key));
    }

    public Duration duration(String key) {
        return DurationStyle.detectAndParse(text(key));
    }

    public long maxUploadBytes() {
        return Math.min(Long.parseLong(text(SettingKeys.UPLOAD_MAX_SIZE)), SettingKeys.UPLOAD_HARD_LIMIT_MB * 1024L * 1024L);
    }

    public long maxUploadMb() {
        return maxUploadBytes() / (1024 * 1024);
    }

    /** Absolute link for emails, e.g. link("/received/5"). */
    public String link(String path) {
        return text(SettingKeys.BASE_URL).replaceAll("/+$", "") + path;
    }

    public boolean mailEnabled() {
        return bool(SettingKeys.MAIL_ENABLED);
    }

    public String mailFrom() {
        return text(SettingKeys.MAIL_FROM);
    }

    public boolean isOverridden(String key) {
        return overrides().containsKey(key);
    }

    /** The value as the settings page shows it (minutes, MB, HH:MM; a secret only says whether it is set). */
    public String display(SettingDef def) {
        return toDisplay(def, raw(def.key()));
    }

    /** The application.properties value (or built-in default) in display form, for "default: …" hints. */
    public String defaultDisplay(SettingDef def) {
        String fromFile = env.getProperty(def.key());
        return toDisplay(def, fromFile != null ? fromFile : def.fallback());
    }

    // ---- changing ------------------------------------------------------------------------------

    /**
     * Saves the submitted values of the whole page. A value equal to the file default is removed rather than
     * stored, so the table only holds real changes. A blank secret keeps the current secret.
     */
    @Transactional
    public void save(Map<String, String> input, String username) {
        Changes changes = new Changes();
        for (SettingDef def : SettingKeys.ALL) {
            String submitted = def.type() == Type.BOOL ? String.valueOf("true".equals(input.get(def.key()))) : input.get(def.key());
            if (submitted == null || def.type() == Type.SECRET && submitted.isBlank()) {
                continue;
            }
            String value = normalise(def, submitted.trim());
            String before = raw(def.key());
            if (value.equals(before)) {
                continue;
            }
            String fileDefault = env.getProperty(def.key(), def.fallback());
            if (value.equals(fileDefault) && def.type() != Type.SECRET) {
                jdbc.update("DELETE FROM system_setting WHERE setting_key = ?", def.key());
            } else {
                boolean secret = def.type() == Type.SECRET;
                String stored = secret ? encrypt(value) : value;
                jdbc.update("""
                        INSERT INTO system_setting (setting_key, value, encrypted, updated_at, updated_by) VALUES (?, ?, ?, ?, ?)
                        ON CONFLICT (setting_key) DO UPDATE SET value = EXCLUDED.value, encrypted = EXCLUDED.encrypted,
                            updated_at = EXCLUDED.updated_at, updated_by = EXCLUDED.updated_by""",
                        def.key(), stored, secret, java.sql.Timestamp.from(clock.instant()), username);
            }
            changes.add(def.label(), def.type() == Type.SECRET ? "(hidden)" : toDisplay(def, before),
                    def.type() == Type.SECRET ? "(changed)" : toDisplay(def, value));
        }
        reload();
        if (!changes.isEmpty()) {
            events.publishEvent(AuditEvent.of("SYSTEM_SETTINGS_CHANGED", "SystemSetting", "system",
                    "Changed system settings", changes));
        }
    }

    /** Back to the application.properties value. */
    @Transactional
    public void reset(String key, String username) {
        SettingDef def = SettingKeys.BY_KEY.get(key);
        if (def == null || !isOverridden(key)) {
            return;
        }
        String before = display(def);
        jdbc.update("DELETE FROM system_setting WHERE setting_key = ?", key);
        reload();
        events.publishEvent(AuditEvent.of("SYSTEM_SETTINGS_CHANGED", "SystemSetting", "system",
                "Reset '" + def.label() + "' to the default", new Changes().add(def.label(), before, display(def))));
    }

    // ---- conversions ---------------------------------------------------------------------------

    private String normalise(SettingDef def, String v) {
        String label = "'" + def.label() + "'";
        switch (def.type()) {
            case BOOL:
                return v;
            case INT: {
                int n = parse(v, label);
                check(n, def, label);
                return String.valueOf(n);
            }
            case MINUTES: {
                int n = parse(v, label);
                check(n, def, label);
                return n + "m";
            }
            case MEGABYTES: {
                int n = parse(v, label);
                check(n, def, label);
                return String.valueOf(n * 1024L * 1024L);
            }
            case DAILY_TIME: {
                Matcher m = TIME.matcher(v);
                if (!m.matches()) {
                    throw new BusinessException(label + " must be a time like 07:30.");
                }
                String cron = "0 " + Integer.parseInt(m.group(2)) + " " + Integer.parseInt(m.group(1)) + " * * *";
                CronExpression.parse(cron);
                return cron;
            }
            case SECRET:
                if (v.length() > 200) {
                    throw new BusinessException(label + " is too long.");
                }
                return v;
            default:
                return text(def, v, label);
        }
    }

    // free-text settings, checked per key
    private static String text(SettingDef def, String v, String label) {
        if (v.length() > 300) {
            throw new BusinessException(label + " is too long.");
        }
        switch (def.key()) {
            case SettingKeys.MAIL_FROM -> {
                if (!v.matches("(?s)[^<>@]*<?[^\\s<>@]+@[^\\s<>@]+\\.[^\\s<>@]+>?")) {
                    throw new BusinessException(label + " must be an email address, e.g. ChequeTrack <no-reply@yourcompany.com>.");
                }
            }
            case SettingKeys.SMTP_HOST -> {
                if (!v.isEmpty() && !HOST.matcher(v).matches()) {
                    throw new BusinessException(label + " must be a server name like smtp.gmail.com.");
                }
            }
            case SettingKeys.BASE_URL -> {
                if (!v.matches("https?://[^\\s]+")) {
                    throw new BusinessException(label + " must start with http:// or https://.");
                }
                return v.replaceAll("/+$", "");
            }
            case SettingKeys.OCR_LANGUAGE -> {
                if (!LANGUAGE.matcher(v).matches()) {
                    throw new BusinessException(label + " must be a Tesseract language name such as eng or e13b.");
                }
            }
            default -> {
            }
        }
        return v;
    }

    private static String toDisplay(SettingDef def, String stored) {
        if (stored == null) {
            return "";
        }
        try {
            return switch (def.type()) {
                case MINUTES -> String.valueOf(DurationStyle.detectAndParse(stored).toMinutes());
                case MEGABYTES -> String.valueOf(Long.parseLong(stored) / (1024 * 1024));
                case DAILY_TIME -> {
                    Matcher m = DAILY_CRON.matcher(stored.trim());
                    yield m.matches() ? String.format("%02d:%02d", Integer.parseInt(m.group(2)), Integer.parseInt(m.group(1))) : stored;
                }
                case SECRET -> stored.isEmpty() ? "" : "set";
                default -> stored;
            };
        } catch (RuntimeException ex) {
            return stored;
        }
    }

    private static int parse(String v, String label) {
        try {
            return Integer.parseInt(v);
        } catch (NumberFormatException ex) {
            throw new BusinessException(label + " must be a whole number.");
        }
    }

    private static void check(int n, SettingDef def, String label) {
        if (n < def.min() || n > def.max()) {
            throw new BusinessException(label + " must be between " + def.min() + " and " + def.max() + ".");
        }
    }

    // ---- storage -------------------------------------------------------------------------------

    private Map<String, String> overrides() {
        Map<String, String> o = overrides;
        if (o == null) {
            o = reload();
        }
        return o;
    }

    private synchronized Map<String, String> reload() {
        Map<String, String> fresh = new ConcurrentHashMap<>();
        jdbc.query("SELECT setting_key, value, encrypted FROM system_setting", rs -> {
            String v = rs.getString("value");
            fresh.put(rs.getString("setting_key"), rs.getBoolean("encrypted") ? decrypt(v) : v);
        });
        overrides = fresh;
        return fresh;
    }

    // AES-GCM. The key comes from SETTINGS_KEY (Base64, 16 or 32 bytes); without it, from the JWT secret.
    private static byte[] keyBytes(Environment env) {
        try {
            String configured = env.getProperty("app.settings.key", "");
            if (!configured.isBlank()) {
                byte[] k = Base64.getDecoder().decode(configured.trim());
                if (k.length == 16 || k.length == 32) {
                    return k;
                }
            }
            String fallback = env.getProperty("app.security.jwt.secret", "chequetrack");
            return MessageDigest.getInstance("SHA-256").digest(("settings:" + fallback).getBytes(StandardCharsets.UTF_8));
        } catch (Exception ex) {
            throw new IllegalStateException("Cannot set up the settings encryption key", ex);
        }
    }

    private String encrypt(String plain) {
        try {
            byte[] iv = new byte[12];
            random.nextBytes(iv);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(128, iv));
            byte[] ct = c.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(ByteBuffer.allocate(iv.length + ct.length).put(iv).put(ct).array());
        } catch (Exception ex) {
            throw new IllegalStateException("Cannot encrypt the setting", ex);
        }
    }

    private String decrypt(String stored) {
        try {
            byte[] all = Base64.getDecoder().decode(stored);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, all, 0, 12));
            return new String(c.doFinal(all, 12, all.length - 12), StandardCharsets.UTF_8);
        } catch (Exception ex) {
            // the key changed (e.g. a new JWT secret): treat the secret as not set rather than failing every page
            return "";
        }
    }
}
