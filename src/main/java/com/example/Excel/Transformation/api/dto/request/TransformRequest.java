package com.example.Excel.Transformation.api.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;
/**
 * API-facing DTO for the transformation configuration.
 */
@Schema(description = "Excel transformation configuration")
public record TransformRequest(

        @Schema(description = "How to identify sheets: BY_NAME or BY_INDEX. Default: BY_NAME",
                example = "BY_NAME", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
        @JsonProperty("sheetsListConfigType")
        String sheetsListConfigType,

        @Schema(description = "Sheet names or indices. Omit or leave empty to process ALL sheets.",
                example = "[\"Sheet1\"]", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
        @JsonProperty("sheetsList")
        List<String> sheetsList,

        @Schema(description = "Reading direction: HORIZONTAL or VERTICAL. Default: HORIZONTAL",
                example = "HORIZONTAL", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
        @JsonProperty("direction")
        String direction,

        @Schema(description = "Starting row offset (0-indexed)", example = "0")
        @Min(0)
        @JsonProperty("startRow")
        int startRow,

        @Schema(description = "Starting column offset (0-indexed)", example = "0")
        @Min(0)
        @JsonProperty("startCol")
        int startCol,

        @Schema(description = "Column (HORIZONTAL) or row (VERTICAL) indices to extract. Omit = all.",
                requiredMode = Schema.RequiredMode.NOT_REQUIRED)
        @JsonProperty("requiredFieldsIndices")
        List<Integer> requiredFieldsIndices,

        @Schema(description = "Skip empty rows/columns", example = "true")
        @JsonProperty("ignoreEmptyLines")
        boolean ignoreEmptyLines
) {}