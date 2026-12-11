package com.chequetrack.security.service;

import com.chequetrack.common.event.UserSecurityEvent;
import com.chequetrack.common.exception.BusinessException;
import com.chequetrack.notification.NotificationProperties;
import com.chequetrack.notification.domain.OutboxEmail;
import com.chequetrack.notification.repository.OutboxEmailRepository;
import com.chequetrack.notification.service.MailRenderer;
import com.chequetrack.security.config.SecurityProperties;
import com.chequetrack.security.domain.AppUser;
import com.chequetrack.security.domain.PasswordResetToken;
import com.chequetrack.security.repository.AppUserRepository;
import com.chequetrack.security.repository.PasswordResetTokenRepository;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;

/**
 * Self-service forgot-password / reset-password workflow.
 * Tokens are 256-bit random values stored only as SHA-256 hashes, single-use,
 * and time-limited.
 */
@Service
public class PasswordResetService {

    private static final Logger log = LoggerFactory.getLogger(PasswordResetService.class);
    private static final String EMAIL_KIND = "PASSWORD_RESET";
    private static final String EMAIL_SUBJECT = "Reset your ChequeTrack password";
    private static final int TOKEN_BYTES = 32;

    private final AppUserRepository userRepository;
    private final PasswordResetTokenRepository tokenRepository;
    private final AccountService accountService;
    private final SecurityProperties securityProperties;
    private final NotificationProperties notificationProperties;
    private final MailRenderer mailRenderer;
    private final OutboxEmailRepository outboxRepository;
    private final ObjectProvider<JavaMailSender> mailSender;
    private final TransactionTemplate requiresNewTx;
    private final Clock clock;
    private final ApplicationEventPublisher events;

    private final SecureRandom random = new SecureRandom();

    public PasswordResetService(AppUserRepository userRepository,
                                PasswordResetTokenRepository tokenRepository,
                                AccountService accountService,
                                SecurityProperties securityProperties,
                                NotificationProperties notificationProperties,
                                MailRenderer mailRenderer,
                                OutboxEmailRepository outboxRepository,
                                ObjectProvider<JavaMailSender> mailSender,
                                PlatformTransactionManager transactionManager,
                                Clock clock,
                                ApplicationEventPublisher events) {
        this.userRepository = userRepository;
        this.tokenRepository = tokenRepository;
        this.accountService = accountService;
        this.securityProperties = securityProperties;
        this.notificationProperties = notificationProperties;
        this.mailRenderer = mailRenderer;
        this.outboxRepository = outboxRepository;
        this.mailSender = mailSender;
        this.requiresNewTx = new TransactionTemplate(transactionManager);
        this.requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.clock = clock;
        this.events = events;
    }

    /**
     * Initiates a password reset for the matching active user(s) by username or email.
     * Always completes silently so callers cannot probe whether an account exists.
     */
    @Transactional
    public void requestReset(String identifier) {
        if (identifier == null || identifier.isBlank()) {
            return;
        }
        String trimmed = identifier.trim();
        List<AppUser> matches = userRepository.findByUsername(trimmed)
                .map(List::of)
                .orElseGet(() -> userRepository.findActiveByEmail(trimmed));

        for (AppUser user : matches) {
            if (user.isEnabled() && user.getEmail() != null && !user.getEmail().isBlank()) {
                issueTokenAndDeliver(user);
            }
        }
    }

    /** Returns true only when the token exists, is unused, not expired, and belongs to an enabled user. */
    @Transactional(readOnly = true)
    public boolean isValidToken(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return false;
        }
        Instant now = clock.instant();
        return tokenRepository.findByTokenHash(sha256Hex(rawToken.trim()))
                .filter(token -> token.isUsableAt(now))
                .flatMap(token -> userRepository.findById(token.getUserId()))
                .filter(AppUser::isEnabled)
                .isPresent();
    }

    /**
     * Resets the user's password using a valid token.
     *
     * @throws InvalidResetTokenException if the token is missing, expired, already used, or the user is disabled
     * @throws BusinessException          if the new password violates policy or password history
     */
    @Transactional
    public void resetPassword(String rawToken, String newPassword) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new InvalidResetTokenException("This password reset link is invalid or has expired.");
        }
        Instant now = clock.instant();
        PasswordResetToken token = tokenRepository.findByTokenHash(sha256Hex(rawToken.trim()))
                .filter(t -> t.isUsableAt(now))
                .orElseThrow(() -> new InvalidResetTokenException(
                        "This password reset link is invalid or has expired. Please request a new one."));

        AppUser user = userRepository.findById(token.getUserId())
                .filter(AppUser::isEnabled)
                .orElseThrow(() -> new InvalidResetTokenException(
                        "This password reset link is invalid or has expired. Please request a new one."));

        accountService.completePasswordReset(user.getId(), newPassword);

        if (tokenRepository.consumeIfUsable(token.getId(), now) == 0) {
            throw new InvalidResetTokenException(
                    "This password reset link has already been used or expired. Please request a new one.");
        }

        events.publishEvent(new UserSecurityEvent(user.getCompanyId(), user.getId(), user.getUsername(),
                "PASSWORD_RESET_SELF", "Reset own password via email reset link"));
    }

    private void issueTokenAndDeliver(AppUser user) {
        Instant now = clock.instant();
        int cooldownSeconds = securityProperties.passwordReset().cooldownSeconds();
        if (cooldownSeconds > 0) {
            Instant cutoff = now.minusSeconds(cooldownSeconds);
            if (tokenRepository.existsByUserIdAndUsedAtIsNullAndCreatedAtAfter(user.getId(), cutoff)) {
                log.debug("Skipping password reset email for '{}' due to cooldown", user.getUsername());
                return;
            }
        }

        tokenRepository.invalidateActiveForUser(user.getId(), now);

        String rawToken = generateRawToken();
        int expiryMinutes = securityProperties.passwordReset().expiryMinutes();
        Instant expiresAt = now.plus(Duration.ofMinutes(expiryMinutes));
        tokenRepository.save(PasswordResetToken.create(user.getId(), sha256Hex(rawToken), now, expiresAt));

        String resetLink = notificationProperties.link("/reset-password?token=" + rawToken);
        String html = mailRenderer.passwordReset(user.getFullName(), user.getUsername(), resetLink, expiryMinutes);

        events.publishEvent(new UserSecurityEvent(user.getCompanyId(), user.getId(), user.getUsername(),
                "PASSWORD_RESET_REQUESTED", "Requested a password reset link by email"));

        deliverEmail(user, html, now);
    }

    private void deliverEmail(AppUser user, String html, Instant now) {
        JavaMailSender sender = mailSender.getIfAvailable();
        if (notificationProperties.mail().enabled() && sender != null) {
            // Redact the raw token from the admin outbox when SMTP delivery is active.
            String redactedHtml = mailRenderer.passwordReset(
                    user.getFullName(), user.getUsername(), "[sent to user]",
                    securityProperties.passwordReset().expiryMinutes());
            OutboxEmail outbox = outboxRepository.save(OutboxEmail.create(
                    user.getCompanyId(), user.getHomeBranchId(), EMAIL_KIND,
                    user.getEmail(), user.getFullName(), EMAIL_SUBJECT, redactedHtml, null, now));

            sendAfterCommit(sender, user.getEmail(), html, outbox.getId());
            return;
        }

        String why = !notificationProperties.mail().enabled()
                ? "Mail is switched off (MAIL_ENABLED=false)"
                : "No mail server configured (spring.mail.host)";
        log.info("Password reset email for '{}' saved to outbox as NOT_SENT: {}", user.getUsername(), why);
        OutboxEmail outbox = OutboxEmail.create(
                user.getCompanyId(), user.getHomeBranchId(), EMAIL_KIND,
                user.getEmail(), user.getFullName(), EMAIL_SUBJECT, html, null, now);
        outbox.notSent(why);
        outboxRepository.save(outbox);
    }

    private void sendAfterCommit(JavaMailSender sender, String toAddress, String html, Long outboxId) {
        Runnable sendTask = () -> {
            try {
                MimeMessage msg = sender.createMimeMessage();
                MimeMessageHelper helper = new MimeMessageHelper(msg, false, "UTF-8");
                helper.setFrom(notificationProperties.mail().from());
                helper.setTo(toAddress);
                helper.setSubject(EMAIL_SUBJECT);
                helper.setText(html, true);
                sender.send(msg);
                requiresNewTx.executeWithoutResult(status -> outboxRepository.findById(outboxId).ifPresent(e -> {
                    e.sent(clock.instant());
                    outboxRepository.save(e);
                }));
            } catch (Exception ex) {
                log.warn("Failed to send password reset email to {}: {}", toAddress, ex.getMessage());
                requiresNewTx.executeWithoutResult(status -> outboxRepository.findById(outboxId).ifPresent(e -> {
                    e.markDeliveryFailed(ex.getClass().getSimpleName() + ": " + ex.getMessage());
                    outboxRepository.save(e);
                }));
            }
        };

        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    sendTask.run();
                }
            });
        } else {
            sendTask.run();
        }
    }

    private String generateRawToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    public static class InvalidResetTokenException extends BusinessException {
        public InvalidResetTokenException(String message) {
            super(message);
        }
    }
}
