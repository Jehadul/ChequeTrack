package com.chequetrack.common.settings;

import com.chequetrack.common.settings.SettingDef.Type;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

// The settings changeable from Admin → System settings, in page order. Each key is the application.properties
// key it overrides. Secrets, paths, the database and the server port deliberately stay out of this list.
public final class SettingKeys {

    public static final String PASSWORD_MIN_LENGTH = "app.security.password.min-length";
    public static final String PASSWORD_UPPERCASE = "app.security.password.require-uppercase";
    public static final String PASSWORD_LOWERCASE = "app.security.password.require-lowercase";
    public static final String PASSWORD_DIGIT = "app.security.password.require-digit";
    public static final String PASSWORD_SPECIAL = "app.security.password.require-special";
    public static final String PASSWORD_HISTORY = "app.security.password.history-count";
    public static final String PASSWORD_EXPIRY_DAYS = "app.security.password.expiry-days";

    public static final String LOCKOUT_ATTEMPTS = "app.security.lockout.max-failed-attempts";
    public static final String LOCKOUT_MINUTES = "app.security.lockout.lock-minutes";
    public static final String SESSION_TIMEOUT = "server.servlet.session.timeout";
    public static final String API_TOKEN_MINUTES = "app.security.jwt.expiry-minutes";
    public static final String RESET_LINK_MINUTES = "app.security.password-reset.expiry-minutes";
    public static final String RESET_COOLDOWN_SECONDS = "app.security.password-reset.cooldown-seconds";

    public static final String MAIL_ENABLED = "app.mail.enabled";
    public static final String MAIL_FROM = "app.mail.from";
    public static final String SMTP_HOST = "spring.mail.host";
    public static final String SMTP_PORT = "spring.mail.port";
    public static final String SMTP_USERNAME = "spring.mail.username";
    public static final String SMTP_PASSWORD = "spring.mail.password";
    public static final String SMTP_STARTTLS = "spring.mail.properties.mail.smtp.starttls.enable";
    public static final String BASE_URL = "app.base-url";

    public static final String REMINDER_TIME = "app.reminders.cron";
    public static final String REMINDER_UNCLEARED_DAYS = "app.reminders.uncleared-days";
    public static final String REMINDER_APPROVAL_HOURS = "app.reminders.approval-pending-hours";

    public static final String OCR_ENABLED = "app.ocr.enabled";
    public static final String OCR_LANGUAGE = "app.ocr.language";
    public static final String OCR_TIMEOUT_SECONDS = "app.ocr.timeout-seconds";
    public static final String OCR_MAX_CONCURRENT = "app.ocr.max-concurrent";

    public static final String UPLOAD_MAX_SIZE = "app.attachments.max-size-bytes";

    /** Largest upload the web server accepts (spring.servlet.multipart.max-file-size), so the limit stays below it. */
    public static final int UPLOAD_HARD_LIMIT_MB = 20;

    private static final String PASSWORD = "Password policy";
    private static final String LOGIN = "Sign-in and sessions";
    private static final String EMAIL = "Email";
    private static final String REMINDERS = "Reminders";
    private static final String OCR = "Cheque scan (OCR)";
    private static final String UPLOADS = "Attachments";

    public static final List<SettingDef> ALL = List.of(
            SettingDef.integer(PASSWORD_MIN_LENGTH, PASSWORD, "Minimum length", "Characters a password needs at least.", 8, 64, "8"),
            SettingDef.bool(PASSWORD_UPPERCASE, PASSWORD, "Needs an upper-case letter", null, "true"),
            SettingDef.bool(PASSWORD_LOWERCASE, PASSWORD, "Needs a lower-case letter", null, "true"),
            SettingDef.bool(PASSWORD_DIGIT, PASSWORD, "Needs a digit", null, "true"),
            SettingDef.bool(PASSWORD_SPECIAL, PASSWORD, "Needs a symbol", null, "true"),
            SettingDef.integer(PASSWORD_HISTORY, PASSWORD, "Remembered passwords", "The last N passwords cannot be used again (0 = no rule).", 0, 24, "3"),
            SettingDef.integer(PASSWORD_EXPIRY_DAYS, PASSWORD, "Password expires after (days)", "Users must choose a new password after this many days (0 = never). Applies from their next sign-in.", 0, 365, "90"),

            SettingDef.integer(LOCKOUT_ATTEMPTS, LOGIN, "Wrong passwords before locking", "The account locks after this many failed sign-ins in a row.", 3, 20, "5"),
            SettingDef.integer(LOCKOUT_MINUTES, LOGIN, "Lock for (minutes)", "How long a locked account waits before it can try again. An administrator can unlock it sooner.", 1, 1440, "15"),
            SettingDef.of(Type.MINUTES, SESSION_TIMEOUT, LOGIN, "Sign out after idle (minutes)", "A signed-in user who does nothing for this long is signed out.", 5, 480, "30m"),
            SettingDef.integer(API_TOKEN_MINUTES, LOGIN, "API token lifetime (minutes)", "For the REST API (JWT). New tokens only.", 5, 1440, "60"),
            SettingDef.integer(RESET_LINK_MINUTES, LOGIN, "Password-reset link valid for (minutes)", null, 5, 1440, "30"),
            SettingDef.integer(RESET_COOLDOWN_SECONDS, LOGIN, "Wait between reset emails (seconds)", "Stops someone flooding a user with reset emails.", 0, 3600, "60"),

            SettingDef.bool(MAIL_ENABLED, EMAIL, "Send emails", "Off: emails are kept in the outbox but not sent.", "false"),
            SettingDef.text(MAIL_FROM, EMAIL, "Sender", "e.g. ChequeTrack <no-reply@yourcompany.com>", "ChequeTrack <no-reply@chequetrack.local>"),
            SettingDef.text(SMTP_HOST, EMAIL, "SMTP server", "e.g. smtp.gmail.com. Empty: no server, emails stay in the outbox.", ""),
            SettingDef.integer(SMTP_PORT, EMAIL, "SMTP port", "587 for STARTTLS, 465 for SSL, 25 plain.", 1, 65535, "587"),
            SettingDef.text(SMTP_USERNAME, EMAIL, "SMTP username", null, ""),
            SettingDef.of(Type.SECRET, SMTP_PASSWORD, EMAIL, "SMTP password", "Stored encrypted and never shown again. Leave empty to keep the current one.", 0, 0, ""),
            SettingDef.bool(SMTP_STARTTLS, EMAIL, "Use STARTTLS", "Encrypts the connection on port 587. Most servers need it.", "true"),
            SettingDef.text(BASE_URL, EMAIL, "Address of ChequeTrack", "Used for the links in emails, e.g. https://cheques.yourcompany.com", "http://localhost:8080"),

            SettingDef.of(Type.DAILY_TIME, REMINDER_TIME, REMINDERS, "Daily reminder time", "When the daily digest is sent (Dhaka time).", 0, 0, "0 30 7 * * *"),
            SettingDef.integer(REMINDER_UNCLEARED_DAYS, REMINDERS, "Not cleared after (days)", "Our cheques not cleared this many days after their date are listed.", 1, 90, "7"),
            SettingDef.integer(REMINDER_APPROVAL_HOURS, REMINDERS, "Approval waiting more than (hours)", "Requests waiting longer are listed.", 1, 168, "24"),

            SettingDef.bool(OCR_ENABLED, OCR, "Cheque scanning", "Shows the Scan the cheque card on the receive forms. Needs Tesseract installed on the server.", "false"),
            SettingDef.text(OCR_LANGUAGE, OCR, "Language model", "eng, or a MICR model such as e13b placed in Tesseract's tessdata folder.", "eng"),
            SettingDef.integer(OCR_TIMEOUT_SECONDS, OCR, "Give up after (seconds)", null, 5, 120, "15"),
            SettingDef.integer(OCR_MAX_CONCURRENT, OCR, "Scans at the same time", "More uses more of the server's processor.", 1, 8, "2"),

            SettingDef.of(Type.MEGABYTES, UPLOAD_MAX_SIZE, UPLOADS, "Largest upload (MB)", "For attachments and cheque scans. At most " + UPLOAD_HARD_LIMIT_MB + " MB.", 1, UPLOAD_HARD_LIMIT_MB, "5242880"));

    public static final Map<String, SettingDef> BY_KEY = ALL.stream()
            .collect(Collectors.toUnmodifiableMap(SettingDef::key, Function.identity()));

    private SettingKeys() {
    }
}
