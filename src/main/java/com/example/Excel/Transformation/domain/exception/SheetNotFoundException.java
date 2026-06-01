package com.example.Excel.Transformation.domain.exception;

public class SheetNotFoundException extends ExcelTransformException {
    public SheetNotFoundException(String sheetIdentifier) {
        super("Sheet not found: " + sheetIdentifier);
    }
}
