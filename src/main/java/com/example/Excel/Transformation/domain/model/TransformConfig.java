package com.example.Excel.Transformation.domain.model;

import java.util.List;

/**
 * Core domain model representing the transformation configuration.
 * Pure POJO — no framework dependencies.
 */
public record TransformConfig(
        SheetsConfigType sheetsListConfigType,
        List<String> sheetsList,
        ReadDirection direction,
        int startRow,
        int startCol,
        List<Integer> requiredFieldsIndices,
        boolean ignoreEmptyLines
) {
    public enum SheetsConfigType { BY_NAME, BY_INDEX }
    public enum ReadDirection    { HORIZONTAL, VERTICAL }

    /** Convenience: resolve sheet indices when config is BY_INDEX */
    public List<Integer> resolvedSheetIndices() {
        if (sheetsListConfigType == SheetsConfigType.BY_INDEX) {
            return sheetsList.stream().map(Integer::parseInt).toList();
        }
        return List.of();
    }
}