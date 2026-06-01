package com.example.Excel.Transformation.api.dto.response;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;
import java.util.Map;

@Schema(description = "Transformation result")
public record TransformResponse(

        @Schema(description = "Results per processed sheet")
        List<SheetResultDto> sheets,

        @Schema(description = "Total processing time in milliseconds")
        long processingTimeMs,

        @Schema(description = "Total number of records across all sheets")
        int totalRecords
) {
    @Schema(description = "Single sheet transformation result")
    public record SheetResultDto(
            @Schema(description = "Sheet name") String sheetName,
            @Schema(description = "Zero-based sheet index") int sheetIndex,
            @Schema(description = "Extracted records — each map is one row/column") List<Map<String, Object>> records,
            @Schema(description = "Raw row count in the sheet") int totalRows,
            @Schema(description = "Number of extracted records") int extractedRecords
    ) {}
}
