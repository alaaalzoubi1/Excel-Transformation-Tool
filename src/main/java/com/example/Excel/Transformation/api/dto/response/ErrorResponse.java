package com.example.Excel.Transformation.api.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

@Schema(description = "Error response")
public record ErrorResponse(
        @Schema(description = "HTTP status code") int status,
        @Schema(description = "Error category") String error,
        @Schema(description = "Human-readable message") String message,
        @Schema(description = "Request path") String path,
        @Schema(description = "Timestamp") Instant timestamp
) {
    public static ErrorResponse of(int status, String error, String message, String path) {
        return new ErrorResponse(status, error, message, path, Instant.now());
    }
}
