package com.example.Excel.Transformation.infrastructure.excel.strategy;


import com.example.Excel.Transformation.domain.exception.ExcelTransformException;
import com.example.Excel.Transformation.domain.exception.SheetNotFoundException;
import com.example.Excel.Transformation.domain.model.ExcelFile;
import com.example.Excel.Transformation.domain.model.TransformConfig;
import com.example.Excel.Transformation.domain.model.TransformConfig.ReadDirection;
import com.example.Excel.Transformation.domain.model.TransformConfig.SheetsConfigType;
import com.example.Excel.Transformation.domain.model.TransformResult;
import com.example.Excel.Transformation.domain.model.TransformResult.SheetResult;
import com.example.Excel.Transformation.infrastructure.config.ExcelProperties;
import com.example.Excel.Transformation.infrastructure.excel.CellValueExtractor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.*;

/**
 * DOM strategy — loads the full workbook into memory.
 *
 * Used when:
 *   - File is .xls (BIFF8 — SAX not applicable)
 *   - File size ≤ streaming threshold (fast, full feature support)
 *
 * Memory cost: ~3-5× the file size in heap while open.
 * Supports: formula evaluation, date detection, random cell access.
 *
 * Order(2) — evaluated after SAX strategy (Order 1).
 * Acts as the fallback for .xls and small .xlsx files.
 */
@Slf4j
@Component
@Order(2)
@RequiredArgsConstructor
public class DomExcelParserStrategy implements ExcelParserStrategy {

    private final CellValueExtractor cellValueExtractor;
    private final ExcelProperties excelProperties;

    @Override
    public boolean canHandle(ExcelFile file, TransformConfig config) {
        // Always handle .xls (SAX not supported for BIFF8)
        if (file.isXls()) return true;
        // Handle .xlsx files below the streaming threshold
        return file.isXlsx() && file.sizeInBytes() <= excelProperties.streamingThresholdBytes();
    }

    @Override
    public TransformResult parse(ExcelFile file, TransformConfig config) {
        long start = System.currentTimeMillis();
        log.info("DOM strategy: opening '{}' ({} B)", file.originalFilename(), file.sizeInBytes());

        try (Workbook workbook = openWorkbook(file)) {
            List<Sheet> sheets = resolveSheets(workbook, config);
            List<SheetResult> results = sheets.stream()
                    .map(sheet -> processSheet(sheet, config))
                    .toList();
            return new TransformResult(results, System.currentTimeMillis() - start);
        } catch (IOException e) {
            throw new ExcelTransformException("DOM: failed to open workbook — " + e.getMessage(), e);
        }
    }

    // ── Sheet resolution ─────────────────────────────────────────────────────

    public List<Sheet> resolveSheets(Workbook workbook, TransformConfig config) {
        boolean selectAll = config.sheetsList() == null || config.sheetsList().isEmpty();
        if (selectAll) {
            List<Sheet> all = new ArrayList<>();
            for (int i = 0; i < workbook.getNumberOfSheets(); i++) all.add(workbook.getSheetAt(i));
            log.debug("All-sheets mode: {} sheet(s)", all.size());
            return all;
        }
        if (config.sheetsListConfigType() == SheetsConfigType.BY_NAME) {
            return config.sheetsList().stream().map(name -> {
                Sheet s = workbook.getSheet(name);
                if (s == null) throw new SheetNotFoundException(name);
                return s;
            }).toList();
        }
        return config.resolvedSheetIndices().stream().map(idx -> {
            if (idx >= workbook.getNumberOfSheets())
                throw new SheetNotFoundException("index=" + idx + " (workbook has " + workbook.getNumberOfSheets() + " sheet(s))");
            return workbook.getSheetAt(idx);
        }).toList();
    }

    // ── Sheet processing ─────────────────────────────────────────────────────

    private SheetResult processSheet(Sheet sheet, TransformConfig config) {
        log.debug("DOM: processing sheet='{}'", sheet.getSheetName());
        List<Map<String, Object>> records = config.direction() == ReadDirection.HORIZONTAL
                ? processHorizontal(sheet, config)
                : processVertical(sheet, config);
        return new SheetResult(sheet.getSheetName(),
                sheet.getWorkbook().getSheetIndex(sheet),
                records, sheet.getLastRowNum() + 1, records.size());
    }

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

    private List<Map<String, Object>> processVertical(Sheet sheet, TransformConfig config) {
        int lastRow = sheet.getLastRowNum();
        int maxCol = 0;
        for (int r = config.startRow(); r <= lastRow; r++) {
            Row row = sheet.getRow(r);
            if (row != null && row.getLastCellNum() > maxCol) maxCol = row.getLastCellNum();
        }
        List<Integer> rowsToExtract = (config.requiredFieldsIndices() != null && !config.requiredFieldsIndices().isEmpty())
                ? config.requiredFieldsIndices()
                : rangeList(config.startRow(), lastRow);
        List<Map<String, Object>> records = new ArrayList<>();
        for (int colIdx = config.startCol(); colIdx < maxCol; colIdx++) {
            Map<String, Object> record = new LinkedHashMap<>();
            boolean hasData = false;
            for (int rowIdx : rowsToExtract) {
                Row row = sheet.getRow(rowIdx);
                Cell cell = (row != null) ? row.getCell(colIdx) : null;
                Object value = cellValueExtractor.extract(cell);
                record.put("row_" + rowIdx, value);
                if (value != null) hasData = true;
            }
            if (!config.ignoreEmptyLines() || hasData) records.add(record);
        }
        return records;
    }

    private Map<String, Object> extractRowAsRecord(Row row, TransformConfig config) {
        Map<String, Object> record = new LinkedHashMap<>();
        List<Integer> cols = (config.requiredFieldsIndices() != null && !config.requiredFieldsIndices().isEmpty())
                ? config.requiredFieldsIndices()
                : (row != null ? rangeList(config.startCol(), row.getLastCellNum() - 1) : List.of());
        for (Integer colIdx : cols) {
            Cell cell = (row != null) ? row.getCell(colIdx) : null;
            record.put("col_" + colIdx, cellValueExtractor.extract(cell));
        }
        return record;
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    private boolean isEmptyRow(Row row) {
        if (row == null) return true;
        for (Cell cell : row) { if (cell != null && cell.getCellType() != CellType.BLANK) return false; }
        return true;
    }

    private List<Integer> rangeList(int from, int to) {
        List<Integer> list = new ArrayList<>(Math.max(0, to - from + 1));
        for (int i = from; i <= to; i++) list.add(i);
        return list;
    }

    private Workbook openWorkbook(ExcelFile file) throws IOException {
        ByteArrayInputStream bis = new ByteArrayInputStream(file.content());
        if (file.isXlsx()) {
            log.debug("DOM: XSSFWorkbook for {} B", file.sizeInBytes());
            return new XSSFWorkbook(bis);
        }
        log.debug("DOM: HSSFWorkbook for {} B", file.sizeInBytes());
        return new HSSFWorkbook(bis);
    }
}
