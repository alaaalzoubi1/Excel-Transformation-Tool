package com.example.Excel.Transformation.application.usecase;

import com.example.Excel.Transformation.application.port.in.TransformExcelUseCase;
import com.example.Excel.Transformation.application.port.out.ExcelParserPort;
import com.example.Excel.Transformation.domain.exception.ExcelLimitExceededException;
import com.example.Excel.Transformation.domain.exception.InvalidExcelFileException;
import com.example.Excel.Transformation.domain.model.ExcelFile;
import com.example.Excel.Transformation.domain.model.TransformConfig;
import com.example.Excel.Transformation.domain.model.TransformResult;
import com.example.Excel.Transformation.infrastructure.config.ExcelProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;


/**
 * Application service — orchestrates validation + parsing.
 *
 * Validation order (fast-fail: cheapest checks first):
 *   1. File size in bytes        — O(1), no I/O
 *   2. File format               — O(1), no I/O
 *   3. Config sanity             — O(n) on sheetsList length
 *   4. Row count (post-open)     — O(sheets) via sheet.getLastRowNum()
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TransformExcelService implements TransformExcelUseCase {

    private final ExcelParserPort  excelParser;
    private final ExcelProperties  excelProperties;

    @Override
    public TransformResult transform(ExcelFile file, TransformConfig config) {
        log.info("Starting transformation: file='{}', size={}B, direction={}, sheets={}",
                file.originalFilename(), file.sizeInBytes(), config.direction(), config.sheetsList());

        // ── Step 1 & 2: file-level checks (no I/O) ───────────────────────
        validateFile(file);

        // ── Step 3: config sanity ─────────────────────────────────────────
        validateConfig(config);

        // ── Step 4: parse + enforce row limit inside parser ───────────────
        TransformResult result = excelParser.parse(file, config);

        log.info("Transformation complete in {}ms — {} sheet(s), {} total record(s)",
                result.processingTimeMs(),
                result.sheets().size(),
                result.sheets().stream().mapToInt(TransformResult.SheetResult::extractedRecords).sum());

        return result;
    }

    // ── File validation ───────────────────────────────────────────────────

    private void validateFile(ExcelFile file) {
        if (file.content() == null || file.content().length == 0) {
            throw new InvalidExcelFileException("Excel file is empty");
        }

        // Size check — runs before POI opens anything
        long sizeBytes   = file.sizeInBytes();
        long maxBytes    = excelProperties.maxFileSizeBytes();
        if (sizeBytes > maxBytes) {
            throw new ExcelLimitExceededException(
                    "File size %,d bytes exceeds the allowed maximum of %,d bytes (%.1f MB). "
                            .formatted(sizeBytes, maxBytes, maxBytes / 1_048_576.0)
                            + "Adjust APP_EXCEL_MAX_FILE_SIZE_BYTES in .env to raise this limit.");
        }

        if (!file.isSupportedFormat()) {
            throw new InvalidExcelFileException(
                    "Unsupported file format: '%s'. Only .xlsx and .xls are accepted."
                            .formatted(file.originalFilename()));
        }
    }

    // ── Config validation ─────────────────────────────────────────────────

    private void validateConfig(TransformConfig config) {
        if (config.startRow() < 0) {
            throw new InvalidExcelFileException("startRow must be >= 0, got: " + config.startRow());
        }
        if (config.startCol() < 0) {
            throw new InvalidExcelFileException("startCol must be >= 0, got: " + config.startCol());
        }
        // sheetsList empty → all-sheets mode, validated later by the parser
        if (config.sheetsList() != null
                && !config.sheetsList().isEmpty()
                && config.sheetsListConfigType() == TransformConfig.SheetsConfigType.BY_INDEX) {
            config.sheetsList().forEach(s -> {
                try {
                    int idx = Integer.parseInt(s.trim());
                    if (idx < 0) throw new InvalidExcelFileException("Sheet index must be >= 0, got: " + s);
                } catch (NumberFormatException e) {
                    throw new InvalidExcelFileException(
                            "Invalid sheet index: '%s'. When using BY_INDEX, sheetsList must contain integers like [\"0\",\"1\"]"
                                    .formatted(s));
                }
            });
        }
    }
}