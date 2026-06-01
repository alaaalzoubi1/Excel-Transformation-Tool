package com.example.Excel.Transformation.infrastructure.camel.route;

/**
 * Typed constants for Camel Exchange properties used across processors.
 * Avoids magic strings scattered throughout the codebase.
 */
public final class ExchangeProperties {
    private ExchangeProperties() {}

    /** ExcelFile domain object attached to exchange */
    public static final String EXCEL_FILE   = "excelFile";
    /** TransformConfig domain object attached to exchange */
    public static final String TRANSFORM_CONFIG = "transformConfig";
    /** Original filename — for logging */
    public static final String FILENAME     = "filename";
}