package com.chequetrack.common.event;

/**
 * Security audit event emitted when there is no authenticated session (such as
 * forgot-password requests and self-service password resets), carrying the target
 * user's company and identity explicitly.
 */
public record UserSecurityEvent(Long companyId, Long userId, String username, String action, String summary) {
}
