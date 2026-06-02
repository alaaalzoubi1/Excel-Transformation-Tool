package com.example.Excel.Transformation.api.mapper;



import com.example.Excel.Transformation.api.dto.request.TransformRequest;
import com.example.Excel.Transformation.api.dto.response.TransformResponse;
import com.example.Excel.Transformation.domain.exception.InvalidExcelFileException;
import com.example.Excel.Transformation.domain.model.TransformConfig;
import com.example.Excel.Transformation.domain.model.TransformResult;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;

import java.util.List;
import java.util.stream.Collectors;

/**
 * MapStruct mapper — converts between API DTOs and domain models.
 *
 * Accepts case-insensitive / underscore-insensitive values:
 *   "BY_NAME", "by_name", "byName", "BYNAME" → all map to BY_NAME
 *
 * Defaults:
 *   sheetsListConfigType → BY_NAME
 *   direction            → HORIZONTAL
 *   sheetsList null/empty → empty list (= all sheets, resolved by the parser)
 */
@Mapper(componentModel = "spring")
public interface TransformMapper {

    @Mapping(target = "sheetsListConfigType", source = "sheetsListConfigType", qualifiedByName = "toConfigType")
    @Mapping(target = "direction",            source = "direction",            qualifiedByName = "toDirection")
    @Mapping(target = "sheetsList",           source = "sheetsList",           qualifiedByName = "toSheetsList")
    TransformConfig toDomain(TransformRequest request);

    default TransformResponse toResponse(TransformResult result) {
        List<TransformResponse.SheetResultDto> sheets = result.sheets().stream()
                .map(s -> new TransformResponse.SheetResultDto(
                        s.sheetName(), s.sheetIndex(), s.records(), s.totalRows(), s.extractedRecords()))
                .collect(Collectors.toList());

        int totalRecords = result.sheets().stream()
                .mapToInt(TransformResult.SheetResult::extractedRecords)
                .sum();

        return new TransformResponse(sheets, result.processingTimeMs(), totalRecords);
    }

    @Named("toConfigType")
    default TransformConfig.SheetsConfigType toConfigType(String value) {
        if (value == null || value.isBlank()) {
            return TransformConfig.SheetsConfigType.BY_NAME; // default
        }
        // Normalise: strip underscores, uppercase → "BYNAME" or "BYINDEX"
        String normalised = value.toUpperCase().replace("_", "").replace("-", "");
        return switch (normalised) {
            case "BYNAME"  -> TransformConfig.SheetsConfigType.BY_NAME;
            case "BYINDEX" -> TransformConfig.SheetsConfigType.BY_INDEX;
            default -> throw new InvalidExcelFileException(
                    "Invalid sheetsListConfigType: '%s'. Accepted values: BY_NAME, BY_INDEX".formatted(value));
        };
    }

    @Named("toDirection")
    default TransformConfig.ReadDirection toDirection(String value) {
        if (value == null || value.isBlank()) {
            return TransformConfig.ReadDirection.HORIZONTAL; // default
        }
        String normalised = value.toUpperCase().replace("_", "").replace("-", "");
        return switch (normalised) {
            case "HORIZONTAL" -> TransformConfig.ReadDirection.HORIZONTAL;
            case "VERTICAL"   -> TransformConfig.ReadDirection.VERTICAL;
            default -> throw new InvalidExcelFileException(
                    "Invalid direction: '%s'. Accepted values: HORIZONTAL, VERTICAL".formatted(value));
        };
    }

    @Named("toSheetsList")
    default List<String> toSheetsList(List<String> value) {
        // null or empty → empty list signals "process all sheets"
        return (value == null) ? List.of() : value;
    }
}