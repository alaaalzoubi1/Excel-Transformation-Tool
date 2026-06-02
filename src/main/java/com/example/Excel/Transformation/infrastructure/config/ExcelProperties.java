package com.example.Excel.Transformation.infrastructure.config;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Typed, validated configuration bound from application.yml / environment variables.
 *
 * Env variable → yml key → field:
 *   APP_EXCEL_MAX_FILE_SIZE_BYTES     → app.excel.max-file-size-bytes      → maxFileSizeBytes
 *   APP_EXCEL_MAX_ROWS                → app.excel.max-rows                 → maxRows
 *   APP_EXCEL_STREAMING_THRESHOLD_BYTES → app.excel.streaming-threshold-bytes → streamingThresholdBytes
 *
 * Spring validates these at startup — wrong values fail fast before serving traffic.
 */
@Validated
@ConfigurationProperties(prefix = "app.excel")
public record ExcelProperties(

        /**
         * Maximum allowed file size in bytes (application-level check).
         * Files larger than this are rejected with 400 LIMIT_EXCEEDED before POI opens them.
         * Default: 200 MB (209_715_200 bytes) — allows large files for SAX streaming.
         */
        @Positive long maxFileSizeBytes,

        /**
         * Maximum number of processable rows across all selected sheets.
         * Enforced before parsing to prevent runaway memory allocation.
         * Default: 1_000_000
         */
        @Min(1) int maxRows,

        /**
         * File size threshold in bytes for switching from DOM to SAX streaming.
         *
         * Below: XSSFWorkbook (DOM) — full in-memory, fast, supports all features.
         * Above: SAX event model  — O(output) memory, sequential, xlsx HORIZONTAL only.
         *
         * Default: 10 MB (10_485_760 bytes).
         * Tune based on your JVM heap: a safe rule is threshold ≤ heap/5.
         */
        @Min(1) long streamingThresholdBytes
) {}
