package com.chequetrack.security.service;

import com.chequetrack.common.event.AuditEvent;
import com.chequetrack.common.settings.SettingKeys;
import com.chequetrack.common.settings.SystemSettings;
import com.chequetrack.security.repository.AppUserRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.authentication.event.AuthenticationFailureBadCredentialsEvent;
import org.springframework.security.authentication.event.AuthenticationSuccessEvent;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

@Slf4j
@Component
public class LoginAttemptListener {

    private final AppUserRepository userRepository;
    private final SystemSettings properties;
    private final Clock clock;
    private final ApplicationEventPublisher events;

    public LoginAttemptListener(AppUserRepository userRepository,
            SystemSettings properties,
            Clock clock,
            ApplicationEventPublisher events) {
        this.userRepository = userRepository;
        this.properties = properties;
        this.clock = clock;
        this.events = events;
    }

    @Transactional
    @EventListener
    public void onFailure(AuthenticationFailureBadCredentialsEvent event) {
        String username = String.valueOf(event.getAuthentication().getPrincipal());
        Instant lockUntil = clock.instant().plus(Duration.ofMinutes(properties.integer(SettingKeys.LOCKOUT_MINUTES)));
        userRepository.registerFailedLogin(username, properties.integer(SettingKeys.LOCKOUT_ATTEMPTS), lockUntil);
        log.info("Failed login for '{}'", username);

        // The counter restarts at 0 when the lock is applied, so "locked and 0
        // attempts" means "just locked"
        userRepository.findByUsername(username)
                .filter(u -> u.isLockedAt(clock.instant()) && u.getFailedLoginAttempts() == 0)
                .ifPresent(u -> events.publishEvent(AuditEvent.of("ACCOUNT_LOCKED", "User", u.getId(),
                        "Account '" + u.getUsername() + "' locked for " + properties.integer(SettingKeys.LOCKOUT_MINUTES)
                                + " minutes after " + properties.integer(SettingKeys.LOCKOUT_ATTEMPTS) + " failed logins")));
    }

    @Transactional
    @EventListener
    public void onSuccess(AuthenticationSuccessEvent event) {
        if (event.getAuthentication() instanceof UsernamePasswordAuthenticationToken
                && event.getAuthentication().getPrincipal() instanceof AppUserPrincipal user) {
            userRepository.registerSuccessfulLogin(user.getId(), clock.instant());
            log.info("User '{}' logged in", user.getUsername());
        }
    }
}
