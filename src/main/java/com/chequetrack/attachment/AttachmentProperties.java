package com.chequetrack.attachment;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

// Where uploaded files are stored. The largest upload size is in Admin → System settings.
@Validated
@ConfigurationProperties(prefix = "app.attachments")
public record AttachmentProperties(@NotBlank String dir) {
}
