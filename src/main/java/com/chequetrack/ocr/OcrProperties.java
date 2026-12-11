package com.chequetrack.ocr;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

// Where Tesseract is. Kept in the environment on purpose: a web page must never choose which program the server
// runs. On/off, language, timeout and parallel scans are in Admin → System settings.
@Validated
@ConfigurationProperties(prefix = "app.ocr")
public record OcrProperties(@NotBlank String command,
                            // folder with the .traineddata files; blank = Tesseract's own
                            String tessdataDir) {
}
