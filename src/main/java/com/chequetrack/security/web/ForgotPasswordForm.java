package com.chequetrack.security.web;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class ForgotPasswordForm {

    @NotBlank(message = "Enter your username or email address.")
    private String identifier;
}
