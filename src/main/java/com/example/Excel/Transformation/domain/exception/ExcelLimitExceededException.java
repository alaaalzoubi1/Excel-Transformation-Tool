package com.example.Excel.Transformation.domain.exception;
/**
 * Thrown when a file or row count exceeds the configured limits.
 * Maps to HTTP 400 — it is the caller's error, not a server error.
 */
public class ExcelLimitExceededException extends ExcelTransformException {
    public ExcelLimitExceededException(String message) {
        super(message);
    }
}