package com.example.Excel.Transformation.application.usecase;

import com.example.Excel.Transformation.application.port.in.TransformExcelUseCase;
import com.example.Excel.Transformation.application.port.out.ExcelParserPort;
import com.example.Excel.Transformation.domain.exception.InvalidExcelFileException;
import com.example.Excel.Transformation.domain.model.ExcelFile;
import com.example.Excel.Transformation.domain.model.TransformConfig;
import com.example.Excel.Transformation.domain.model.TransformResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * Application service — orchestrates validation + parsing.
 * No Spring MVC, no Camel, no POI imports here. Pure business logic.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TransformExcelService implements TransformExcelUseCase {

    private final ExcelParserPort excelParser;

    @Override
    public TransformResult transform(ExcelFile file, TransformConfig config) {
        log.info("Starting transformation for file='{}', direction={}, sheets={}",
                file.originalFilename(), config.direction(), config.sheetsList());

        validateFile(file);
        validateConfig(config);

        TransformResult result = excelParser.parse(file, config);

        log.info("Transformation complete in {}ms — {} sheets processed, total records={}",
                result.processingTimeMs(),
                result.sheets().size(),
                result.sheets().stream().mapToInt(TransformResult.SheetResult::extractedRecords).sum());

        return result;
    }

    private void validateFile(ExcelFile file) {
        if (file.content() == null || file.content().length == 0) {
            throw new InvalidExcelFileException("Excel file is empty");
        }
        if (!file.isSupportedFormat()) {
            throw new InvalidExcelFileException(
                    "Unsupported file format: '%s'. Only .xlsx and .xls are supported."
                            .formatted(file.originalFilename()));
        }
    }

    private void validateConfig(TransformConfig config) {
        if (config.sheetsList() == null || config.sheetsList().isEmpty()) {
            throw new InvalidExcelFileException("sheetsList must contain at least one entry");
        }
        if (config.startRow() < 0) {
            throw new InvalidExcelFileException("startRow must be >= 0");
        }
        if (config.startCol() < 0) {
            throw new InvalidExcelFileException("startCol must be >= 0");
        }
        if (config.sheetsListConfigType() == TransformConfig.SheetsConfigType.BY_INDEX) {
            config.sheetsList().forEach(s -> {
                try {
                    int idx = Integer.parseInt(s);
                    if (idx < 0) throw new InvalidExcelFileException("Sheet index must be >= 0: " + s);
                } catch (NumberFormatException e) {
                    throw new InvalidExcelFileException("Invalid sheet index (not a number): " + s);
                }
            });
        }
    }
}