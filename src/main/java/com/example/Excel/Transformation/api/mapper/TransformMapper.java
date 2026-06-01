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
 * MapStruct mapper. Lives in the API layer — converts between API DTOs and domain models.
 * No business logic here — pure structural mapping.
 */
@Mapper(componentModel = "spring")
public interface TransformMapper {

    @Mapping(target = "sheetsListConfigType", source = "sheetsListConfigType", qualifiedByName = "toConfigType")
    @Mapping(target = "direction",            source = "direction",            qualifiedByName = "toDirection")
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
        if (value == null) throw new InvalidExcelFileException("sheetsListConfigType is required");
        return switch (value.toUpperCase()) {
            case "BY_NAME"  -> TransformConfig.SheetsConfigType.BY_NAME;
            case "BY_INDEX" -> TransformConfig.SheetsConfigType.BY_INDEX;
            default -> throw new InvalidExcelFileException(
                    "Invalid sheetsListConfigType: '%s'. Use BY_NAME or BY_INDEX".formatted(value));
        };
    }

    @Named("toDirection")
    default TransformConfig.ReadDirection toDirection(String value) {
        if (value == null) throw new InvalidExcelFileException("direction is required");
        return switch (value.toUpperCase()) {
            case "HORIZONTAL" -> TransformConfig.ReadDirection.HORIZONTAL;
            case "VERTICAL"   -> TransformConfig.ReadDirection.VERTICAL;
            default -> throw new InvalidExcelFileException(
                    "Invalid direction: '%s'. Use HORIZONTAL or VERTICAL".formatted(value));
        };
    }
}
