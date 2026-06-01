package com.example.Excel.Transformation.domain.exception;

public class InvalidExcelFileException extends ExcelTransformException {
    public InvalidExcelFileException(String message) {
        super(message);
    }
}