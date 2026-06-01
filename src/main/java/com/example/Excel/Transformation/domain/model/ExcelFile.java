package com.example.Excel.Transformation.domain.model;

/**
 * Value object wrapping the uploaded Excel file bytes + metadata.
 */
public record ExcelFile(
        String originalFilename,
        String contentType,
        byte[] content
) {
    public boolean isXlsx() {
        return originalFilename != null && originalFilename.toLowerCase().endsWith(".xlsx");
    }

    public boolean isXls() {
        return originalFilename != null && originalFilename.toLowerCase().endsWith(".xls");
    }

    public boolean isSupportedFormat() {
        return isXlsx() || isXls();
    }

    public long sizeInBytes() {
        return content == null ? 0 : content.length;
    }
}