package com.example.Excel.Transformation.api.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;

/**
 * API-facing DTO for the transformation configuration.
 * Deliberately separate from the domain model — API contract != domain model.
 */
@Schema(description = "Excel transformation configuration")
public record TransformRequest(

        @Schema(description = "How to identify sheets: BY_NAME or BY_INDEX",
                example = "BY_NAME", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull
        @JsonProperty("sheetsListConfigType")
        String sheetsListConfigType,

        @Schema(description = "List of sheet names or indices to process",
                example = "[\"Sheet1\", \"Sheet2\"]")
        @NotEmpty
        @JsonProperty("sheetsList")
        List<String> sheetsList,

        @Schema(description = "Reading direction: HORIZONTAL or VERTICAL",
                example = "HORIZONTAL")
        @NotNull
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

        @Schema(description = "Specific column (horizontal) or row (vertical) indices to extract. Empty = all.")
        @JsonProperty("requiredFieldsIndices")
        List<Integer> requiredFieldsIndices,

        @Schema(description = "Skip empty rows/columns", example = "true")
        @JsonProperty("ignoreEmptyLines")
        boolean ignoreEmptyLines
) {}
