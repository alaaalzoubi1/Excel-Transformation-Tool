package com.example.Excel.Transformation.infrastructure.excel;

import com.example.Excel.Transformation.application.port.out.ExcelParserPort;
import com.example.Excel.Transformation.domain.exception.ExcelLimitExceededException;
import com.example.Excel.Transformation.domain.exception.ExcelTransformException;
import com.example.Excel.Transformation.domain.exception.SheetNotFoundException;
import com.example.Excel.Transformation.domain.model.ExcelFile;
import com.example.Excel.Transformation.domain.model.TransformConfig;
import com.example.Excel.Transformation.domain.model.TransformConfig.ReadDirection;
import com.example.Excel.Transformation.domain.model.TransformConfig.SheetsConfigType;
import com.example.Excel.Transformation.domain.model.TransformResult;
import com.example.Excel.Transformation.domain.model.TransformResult.SheetResult;
import com.example.Excel.Transformation.infrastructure.config.ExcelProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.*;


@Slf4j
@Component
@RequiredArgsConstructor
public class ApachePoiExcelParser implements ExcelParserPort {

    private final CellValueExtractor cellValueExtractor;
    private final ExcelProperties excelProperties;

    // ── Entry point ─────────────────────────────────────────────────────────

    @Override
    public TransformResult parse(ExcelFile file, TransformConfig config) {
        long start = System.currentTimeMillis();

        try (Workbook workbook = openWorkbook(file)) {
            List<Sheet> sheets = resolveSheets(workbook, config);

            // ── Row-count check (O(sheets), no cell data loaded yet) ──────
            enforceRowLimit(sheets, config);

            List<SheetResult> results = sheets.stream()
                    .map(sheet -> processSheet(sheet, config))
                    .toList();

            return new TransformResult(results, System.currentTimeMillis() - start);

        } catch (IOException e) {
            throw new ExcelTransformException("Failed to open Excel file: " + e.getMessage(), e);
        }
    }

    // ── Row-limit enforcement ────────────────────────────────────────────────

    /**
     * Counts processable rows across all target sheets using POI's O(1) metadata.
     * sheet.getLastRowNum() reads the sheet dimension from the XML header —
     * it does NOT iterate cells, so this is essentially free.
     *
     * We subtract startRow from each sheet's count because those rows are skipped.
     */
    private void enforceRowLimit(List<Sheet> sheets, TransformConfig config) {
        int maxRows = excelProperties.maxRows();

        int totalRows = sheets.stream()
                .mapToInt(sheet -> {
                    int last  = sheet.getLastRowNum();           // 0-based index of last row
                    int start = config.startRow();
                    return Math.max(0, last - start + 1);       // rows we'll actually read
                })
                .sum();

        if (totalRows > maxRows) {
            throw new ExcelLimitExceededException(
                    "Total processable rows (%,d) across selected sheets exceeds the allowed maximum of %,d. "
                            .formatted(totalRows, maxRows)
                            + "Adjust startRow/sheetsList to reduce the scope, "
                            + "or raise APP_EXCEL_MAX_ROWS in .env.");
        }

        log.debug("Row-count check passed: {} rows across {} sheet(s) (limit: {})",
                totalRows, sheets.size(), maxRows);
    }

    // ── Sheet resolution ─────────────────────────────────────────────────────

    private List<Sheet> resolveSheets(Workbook workbook, TransformConfig config) {
        boolean selectAll = config.sheetsList() == null || config.sheetsList().isEmpty();

        if (selectAll) {
            List<Sheet> all = new ArrayList<>();
            for (int i = 0; i < workbook.getNumberOfSheets(); i++) {
                all.add(workbook.getSheetAt(i));
            }
            log.debug("All-sheets mode: found {} sheet(s)", all.size());
            return all;
        }

        if (config.sheetsListConfigType() == SheetsConfigType.BY_NAME) {
            return config.sheetsList().stream()
                    .map(name -> {
                        Sheet s = workbook.getSheet(name);
                        if (s == null) throw new SheetNotFoundException(name);
                        return s;
                    })
                    .toList();
        }

        return config.resolvedSheetIndices().stream()
                .map(idx -> {
                    if (idx >= workbook.getNumberOfSheets())
                        throw new SheetNotFoundException("index=" + idx
                                + " (workbook has " + workbook.getNumberOfSheets() + " sheet(s))");
                    return workbook.getSheetAt(idx);
                })
                .toList();
    }

    // ── Sheet processing ─────────────────────────────────────────────────────

    private SheetResult processSheet(Sheet sheet, TransformConfig config) {
        log.debug("Processing sheet='{}', direction={}", sheet.getSheetName(), config.direction());

        List<Map<String, Object>> records = config.direction() == ReadDirection.HORIZONTAL
                ? processHorizontal(sheet, config)
                : processVertical(sheet, config);

        return new SheetResult(
                sheet.getSheetName(),
                sheet.getWorkbook().getSheetIndex(sheet),
                records,
                sheet.getLastRowNum() + 1,
                records.size()
        );
    }

    // ── Horizontal mode ───────────────────────────────────────────────────────

    private List<Map<String, Object>> processHorizontal(Sheet sheet, TransformConfig config) {
        List<Map<String, Object>> records = new ArrayList<>();
        int lastRow = sheet.getLastRowNum();

        for (int rowIdx = config.startRow(); rowIdx <= lastRow; rowIdx++) {
            Row row = sheet.getRow(rowIdx);
            if (config.ignoreEmptyLines() && isEmptyRow(row)) continue;
            records.add(extractRowAsRecord(row, config));
        }
        return records;
    }

    // ── Vertical mode ────────────────────────────────────────────────────────

    /**
     * Transposed reading: each column → one record.
     * requiredFieldsIndices = row indices to extract per column.
     *
     * Two-pass approach:
     *   Pass 1 (O(rows)): scan row headers to find maxCol
     *   Pass 2 (O(cols × rows)): extract cell values column-by-column
     */
    private List<Map<String, Object>> processVertical(Sheet sheet, TransformConfig config) {
        int lastRow = sheet.getLastRowNum();

        int maxCol = 0;
        for (int r = config.startRow(); r <= lastRow; r++) {
            Row row = sheet.getRow(r);
            if (row != null && row.getLastCellNum() > maxCol) {
                maxCol = row.getLastCellNum();
            }
        }

        List<Integer> rowsToExtract = (config.requiredFieldsIndices() != null
                && !config.requiredFieldsIndices().isEmpty())
                ? config.requiredFieldsIndices()
                : rangeList(config.startRow(), lastRow);

        List<Map<String, Object>> records = new ArrayList<>();

        for (int colIdx = config.startCol(); colIdx < maxCol; colIdx++) {
            Map<String, Object> record = new LinkedHashMap<>();
            boolean hasData = false;

            for (int rowIdx : rowsToExtract) {
                Row row  = sheet.getRow(rowIdx);
                Cell cell = (row != null) ? row.getCell(colIdx) : null;
                Object value = cellValueExtractor.extract(cell);
                record.put("row_" + rowIdx, value);
                if (value != null) hasData = true;
            }

            if (!config.ignoreEmptyLines() || hasData) {
                records.add(record);
            }
        }
        return records;
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    private Map<String, Object> extractRowAsRecord(Row row, TransformConfig config) {
        Map<String, Object> record = new LinkedHashMap<>();

        List<Integer> cols = (config.requiredFieldsIndices() != null
                && !config.requiredFieldsIndices().isEmpty())
                ? config.requiredFieldsIndices()
                : (row != null ? rangeList(config.startCol(), row.getLastCellNum() - 1) : List.of());

        for (Integer colIdx : cols) {
            Cell cell = (row != null) ? row.getCell(colIdx) : null;
            record.put("col_" + colIdx, cellValueExtractor.extract(cell));
        }
        return record;
    }

    private boolean isEmptyRow(Row row) {
        if (row == null) return true;
        for (Cell cell : row) {
            if (cell != null && cell.getCellType() != CellType.BLANK) return false;
        }
        return true;
    }

    private List<Integer> rangeList(int from, int to) {
        List<Integer> list = new ArrayList<>(to - from + 1);
        for (int i = from; i <= to; i++) list.add(i);
        return list;
    }

    // ── Workbook factory ─────────────────────────────────────────────────────

    /**
     * Opens the appropriate workbook type based on extension.
     *
     * Size awareness:
     *   - For .xlsx: XSSFWorkbook loads the entire XML into memory.
     *     A 50 MB xlsx can use ~150-250 MB of heap while parsing.
     *     If this becomes a problem, replace with SAX streaming (XSSFSheetXMLHandler).
     *
     *   - For .xls (BIFF8): HSSFWorkbook is already event-based internally
     *     and is more memory-efficient than XSSFWorkbook for equivalent data.
     */
    private Workbook openWorkbook(ExcelFile file) throws IOException {
        ByteArrayInputStream bis = new ByteArrayInputStream(file.content());

        if (file.isXlsx()) {
            log.debug("Opening as XSSFWorkbook (xlsx): {}B", file.sizeInBytes());
            return new XSSFWorkbook(bis);
        } else {
            log.debug("Opening as HSSFWorkbook (xls): {}B", file.sizeInBytes());
            return new HSSFWorkbook(bis);
        }
    }
}