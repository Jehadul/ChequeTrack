package com.chequetrack.common.settings;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

// Applies the idle sign-out time from System settings to each session, so a change takes effect without a restart
// (server.servlet.session.timeout is only read when the server starts).
@Component
public class SessionTimeoutFilter extends OncePerRequestFilter {

    private final SystemSettings settings;

    public SessionTimeoutFilter(SystemSettings settings) {
        this.settings = settings;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        HttpSession session = request.getSession(false);
        if (session != null) {
            int seconds = (int) settings.duration(SettingKeys.SESSION_TIMEOUT).toSeconds();
            if (seconds > 0 && session.getMaxInactiveInterval() != seconds) {
                session.setMaxInactiveInterval(seconds);
            }
        }
        chain.doFilter(request, response);
    }
}
