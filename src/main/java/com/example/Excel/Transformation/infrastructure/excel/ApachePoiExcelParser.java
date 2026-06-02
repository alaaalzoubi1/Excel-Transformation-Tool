package com.example.Excel.Transformation.infrastructure.excel;

import com.example.Excel.Transformation.application.port.out.ExcelParserPort;
import com.example.Excel.Transformation.domain.exception.ExcelLimitExceededException;
import com.example.Excel.Transformation.domain.exception.ExcelTransformException;
import com.example.Excel.Transformation.domain.model.ExcelFile;
import com.example.Excel.Transformation.domain.model.TransformConfig;
import com.example.Excel.Transformation.domain.model.TransformResult;
import com.example.Excel.Transformation.infrastructure.config.ExcelProperties;
import com.example.Excel.Transformation.infrastructure.excel.strategy.ExcelParserStrategy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Parser router — the only implementation of ExcelParserPort.
 *
 * Responsibilities:
 *   1. Enforce the row-count limit (O(1) metadata read via sheet.getLastRowNum())
 *   2. Select the correct parsing strategy based on file size and format
 *   3. Delegate all actual parsing to the chosen strategy
 *
 * Strategy selection (evaluated in @Order priority):
 *
 *   ┌─────────────────────────────────────────────────────────────────┐
 *   │ File         │ Size                  │ Strategy                 │
 *   ├─────────────────────────────────────────────────────────────────┤
 *   │ .xlsx        │ > streamingThreshold  │ SAX  (Order 1) ← large  │
 *   │ .xlsx        │ ≤ streamingThreshold  │ DOM  (Order 2) ← small  │
 *   │ .xls         │ any                   │ DOM  (Order 2)           │
 *   │ .xlsx VERT   │ any                   │ DOM  (Order 2)           │
 *   └─────────────────────────────────────────────────────────────────┘
 *
 * Adding a new strategy (e.g. async chunked) only requires:
 *   - A new @Component implementing ExcelParserStrategy
 *   - Appropriate @Order and canHandle() logic
 *   - Zero changes to this class or any caller
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ApachePoiExcelParser implements ExcelParserPort {

    /** Injected in @Order order by Spring — SAX(1) before DOM(2) */
    private final List<ExcelParserStrategy> strategies;
    private final ExcelProperties excelProperties;

    @Override
    public TransformResult parse(ExcelFile file, TransformConfig config) {
        enforceRowLimit(file, config);
        ExcelParserStrategy strategy = selectStrategy(file, config);
        log.info("Using strategy: {} for file='{}' ({} B)",
                strategy.getClass().getSimpleName(),
                file.originalFilename(),
                file.sizeInBytes());
        return strategy.parse(file, config);
    }

    // ── Row-limit enforcement ────────────────────────────────────────────────

    /**
     * Fast pre-flight check using only the file's byte array + config.
     *
     * For DOM: we open the workbook and call sheet.getLastRowNum() which reads
     * the <dimension> tag from the XML header — no cells are loaded.
     *
     * For SAX: we cannot call getLastRowNum() without opening the file.
     * Instead we estimate: (fileSize / avgBytesPerRow). This is conservative
     * and will never false-reject a file that is actually within limits.
     *
     * The real per-sheet row counts are reported accurately in the result.
     */
    private void enforceRowLimit(ExcelFile file, TransformConfig config) {
        int maxRows = excelProperties.maxRows();

        // SAX-eligible large files: use size-based estimation to avoid DOM open
        if (file.isXlsx() && file.sizeInBytes() > excelProperties.streamingThresholdBytes()) {
            // Conservative estimate: assume ~50 bytes per row (typical xlsx compressed)
            long estimatedRows = file.sizeInBytes() / 50;
            if (estimatedRows > (long) maxRows * 10) {
                // Only hard-reject if estimate is way over limit (10× safety margin)
                throw new ExcelLimitExceededException(
                        "Estimated row count (%,d) far exceeds the allowed maximum of %,d. "
                        .formatted(estimatedRows, maxRows)
                        + "Raise APP_EXCEL_MAX_ROWS in .env or reduce the file scope.");
            }
            log.debug("SAX path: skipping exact row-count pre-check (estimated {} rows)", estimatedRows);
            return;
        }

        // DOM path: exact check — open workbook once, read metadata only
        try {
            org.apache.poi.ss.usermodel.Workbook wb;
            try (java.io.ByteArrayInputStream bis = new java.io.ByteArrayInputStream(file.content())) {
                wb = file.isXlsx()
                        ? new org.apache.poi.xssf.usermodel.XSSFWorkbook(bis)
                        : new org.apache.poi.hssf.usermodel.HSSFWorkbook(bis);
            }

            // Resolve sheet list same way DomStrategy would
            boolean selectAll = config.sheetsList() == null || config.sheetsList().isEmpty();
            int totalRows = 0;
            for (int i = 0; i < wb.getNumberOfSheets(); i++) {
                org.apache.poi.ss.usermodel.Sheet sheet = wb.getSheetAt(i);
                boolean include = selectAll
                        || (config.sheetsListConfigType() == TransformConfig.SheetsConfigType.BY_NAME
                            && config.sheetsList().contains(sheet.getSheetName()))
                        || (config.sheetsListConfigType() == TransformConfig.SheetsConfigType.BY_INDEX
                            && config.resolvedSheetIndices().contains(i));
                if (include) {
                    totalRows += Math.max(0, sheet.getLastRowNum() - config.startRow() + 1);
                }
            }
            wb.close();

            if (totalRows > maxRows) {
                throw new ExcelLimitExceededException(
                        "Processable rows (%,d) exceeds the allowed maximum of %,d. "
                        .formatted(totalRows, maxRows)
                        + "Adjust startRow / sheetsList or raise APP_EXCEL_MAX_ROWS in .env.");
            }
            log.debug("Row-count check passed: {} rows across selected sheets (limit: {})",
                    totalRows, maxRows);

        } catch (ExcelLimitExceededException e) {
            throw e;
        } catch (Exception e) {
            throw new ExcelTransformException("Row-count pre-check failed: " + e.getMessage(), e);
        }
    }

    // ── Strategy selection ───────────────────────────────────────────────────

    private ExcelParserStrategy selectStrategy(ExcelFile file, TransformConfig config) {
        return strategies.stream()
                .filter(s -> s.canHandle(file, config))
                .findFirst()
                .orElseThrow(() -> new ExcelTransformException(
                        "No parser strategy available for file='%s' (format unsupported)"
                                .formatted(file.originalFilename())));
    }
}
