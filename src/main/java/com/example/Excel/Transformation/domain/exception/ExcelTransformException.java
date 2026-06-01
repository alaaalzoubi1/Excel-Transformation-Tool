package com.example.Excel.Transformation.domain.exception;

public class ExcelTransformException extends RuntimeException {
    public ExcelTransformException(String message) {
        super(message);
    }
    public ExcelTransformException(String message, Throwable cause) {
        super(message, cause);
    }
}
