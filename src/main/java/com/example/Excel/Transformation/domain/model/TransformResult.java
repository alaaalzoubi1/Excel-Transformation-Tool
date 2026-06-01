package com.example.Excel.Transformation.domain.model;

import java.util.List;
import java.util.Map;

/**
 * Immutable result of a transformation — one entry per processed sheet.
 */
public record TransformResult(
        List<SheetResult> sheets,
        long processingTimeMs
) {
    public record SheetResult(
            String sheetName,
            int sheetIndex,
            List<Map<String, Object>> records,
            int totalRows,
            int extractedRecords
    ) {}
}