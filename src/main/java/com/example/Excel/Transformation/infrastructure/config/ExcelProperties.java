package com.example.Excel.Transformation.infrastructure.config;


import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Typed, validated configuration bound from application.yml / environment variables.
 *
 * Env variable → yml key → field:
 *   APP_EXCEL_MAX_FILE_SIZE_BYTES → app.excel.max-file-size-bytes → maxFileSizeBytes
 *   APP_EXCEL_MAX_ROWS            → app.excel.max-rows            → maxRows
 *   APP_EXCEL_STREAMING_THRESHOLD → app.excel.streaming-threshold → streamingThreshold
 *
 * Spring validates these at startup — wrong values fail fast before serving traffic.
 */
@Validated
@ConfigurationProperties(prefix = "app.excel")
public record ExcelProperties(

        /**
         * Maximum allowed file size in bytes.
         * Files larger than this are rejected with 400 before POI opens them.
         * Default: 50 MB (52_428_800 bytes)
         */
        @Positive long maxFileSizeBytes,

        /**
         * Maximum number of data rows allowed across the entire file (all sheets combined).
         * Requests exceeding this are rejected with 400 before parsing starts.
         * Default: 100_000
         */
        @Min(1) int maxRows,

        /**
         * Row count threshold for switching to SXSSF streaming mode.
         * Below this: XSSFWorkbook (full in-memory, fast random access).
         * Above this: SAX-based streaming (low memory, sequential only).
         * Default: 10_000
         */
        @Min(1) int streamingThreshold
) {}
