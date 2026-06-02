package com.example.Excel.Transformation.api.exception;



import com.example.Excel.Transformation.api.dto.response.ErrorResponse;
import com.example.Excel.Transformation.domain.exception.ExcelLimitExceededException;
import com.example.Excel.Transformation.domain.exception.ExcelTransformException;
import com.example.Excel.Transformation.domain.exception.InvalidExcelFileException;
import com.example.Excel.Transformation.domain.exception.SheetNotFoundException;
import com.fasterxml.jackson.core.JsonProcessingException;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.util.stream.Collectors;



/**
 * Centralised exception → HTTP response mapping.
 * All domain exceptions are translated here — controllers stay clean.
 *
 * Priority order (Spring picks the most-specific handler first):
 *   ExcelLimitExceededException  → 400 LIMIT_EXCEEDED
 *   InvalidExcelFileException    → 400 INVALID_INPUT
 *   SheetNotFoundException       → 422 SHEET_NOT_FOUND
 *   ExcelTransformException      → 422 TRANSFORM_ERROR  (parent of all above, must be last)
 *   MaxUploadSizeExceededException → 413 FILE_TOO_LARGE
 *   Exception                    → 500 INTERNAL_ERROR
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(ExcelLimitExceededException.class)
    public ResponseEntity<ErrorResponse> handleLimitExceeded(
            ExcelLimitExceededException ex, HttpServletRequest req) {
        log.warn("Limit exceeded: {}", ex.getMessage());
        return ResponseEntity
                .badRequest()
                .body(ErrorResponse.of(400, "LIMIT_EXCEEDED", ex.getMessage(), req.getRequestURI()));
    }

    @ExceptionHandler(InvalidExcelFileException.class)
    public ResponseEntity<ErrorResponse> handleInvalidFile(
            InvalidExcelFileException ex, HttpServletRequest req) {
        log.warn("Invalid input: {}", ex.getMessage());
        return ResponseEntity
                .badRequest()
                .body(ErrorResponse.of(400, "INVALID_INPUT", ex.getMessage(), req.getRequestURI()));
    }

    @ExceptionHandler(SheetNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleSheetNotFound(
            SheetNotFoundException ex, HttpServletRequest req) {
        log.warn("Sheet not found: {}", ex.getMessage());
        return ResponseEntity
                .status(HttpStatus.UNPROCESSABLE_ENTITY)
                .body(ErrorResponse.of(422, "SHEET_NOT_FOUND", ex.getMessage(), req.getRequestURI()));
    }

    @ExceptionHandler(ExcelTransformException.class)
    public ResponseEntity<ErrorResponse> handleTransformError(
            ExcelTransformException ex, HttpServletRequest req) {
        log.error("Transform error: {}", ex.getMessage(), ex);
        return ResponseEntity
                .status(HttpStatus.UNPROCESSABLE_ENTITY)
                .body(ErrorResponse.of(422, "TRANSFORM_ERROR", ex.getMessage(), req.getRequestURI()));
    }

    @ExceptionHandler(JsonProcessingException.class)
    public ResponseEntity<ErrorResponse> handleJsonError(
            JsonProcessingException ex, HttpServletRequest req) {
        log.warn("Invalid config JSON: {}", ex.getOriginalMessage());
        return ResponseEntity
                .badRequest()
                .body(ErrorResponse.of(400, "INVALID_CONFIG_JSON",
                        "config JSON is malformed: " + ex.getOriginalMessage(), req.getRequestURI()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidation(
            MethodArgumentNotValidException ex, HttpServletRequest req) {
        String details = ex.getBindingResult().getFieldErrors().stream()
                .map(fe -> fe.getField() + ": " + fe.getDefaultMessage())
                .collect(Collectors.joining(", "));
        return ResponseEntity
                .badRequest()
                .body(ErrorResponse.of(400, "VALIDATION_FAILED", details, req.getRequestURI()));
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ErrorResponse> handleFileTooLarge(
            MaxUploadSizeExceededException ex, HttpServletRequest req) {
        return ResponseEntity
                .status(HttpStatus.PAYLOAD_TOO_LARGE)
                .body(ErrorResponse.of(413, "FILE_TOO_LARGE",
                        "Uploaded file exceeds the maximum allowed size. Check MULTIPART_MAX_FILE_SIZE in .env",
                        req.getRequestURI()));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnexpected(
            Exception ex, HttpServletRequest req) {
        log.error("Unexpected error at {}: {}", req.getRequestURI(), ex.getMessage(), ex);
        return ResponseEntity
                .internalServerError()
                .body(ErrorResponse.of(500, "INTERNAL_ERROR",
                        "An unexpected error occurred. Please try again.", req.getRequestURI()));
    }
}