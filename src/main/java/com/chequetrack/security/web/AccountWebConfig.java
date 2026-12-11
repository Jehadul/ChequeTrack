package com.chequetrack.security.web;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class AccountWebConfig implements WebMvcConfigurer {

    private final PasswordChangeRequiredInterceptor passwordChangeRequiredInterceptor;

    public AccountWebConfig(PasswordChangeRequiredInterceptor passwordChangeRequiredInterceptor) {
        this.passwordChangeRequiredInterceptor = passwordChangeRequiredInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(passwordChangeRequiredInterceptor)
                .addPathPatterns("/**")
                .excludePathPatterns(PasswordChangeRequiredInterceptor.CHANGE_PASSWORD_URL,
                        "/login", "/logout", "/forgot-password", "/reset-password", "/error", "/api/**",
                        "/css/**", "/js/**", "/images/**", "/webjars/**", "/favicon.ico");
    }
}
