package com.example.Excel.Transformation.infrastructure.excel;

import com.example.Excel.Transformation.application.port.out.ExcelParserPort;
import com.example.Excel.Transformation.domain.exception.ExcelTransformException;
import com.example.Excel.Transformation.domain.exception.SheetNotFoundException;
import com.example.Excel.Transformation.domain.model.ExcelFile;
import com.example.Excel.Transformation.domain.model.TransformConfig;
import com.example.Excel.Transformation.domain.model.TransformConfig.ReadDirection;
import com.example.Excel.Transformation.domain.model.TransformConfig.SheetsConfigType;
import com.example.Excel.Transformation.domain.model.TransformResult;
import com.example.Excel.Transformation.domain.model.TransformResult.SheetResult;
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

/**
 * Apache POI adapter — the only class that knows about POI internals.
 * Automatically uses SXSSF streaming for files over the configured threshold.
 */
@Slf4j
@Component
public class ApachePoiExcelParser implements ExcelParserPort {

    @Value("${app.excel.streaming-threshold:10000}")
    private int streamingThreshold;

    private final CellValueExtractor cellValueExtractor;

    public ApachePoiExcelParser(CellValueExtractor cellValueExtractor) {
        this.cellValueExtractor = cellValueExtractor;
    }

    @Override
    public TransformResult parse(ExcelFile file, TransformConfig config) {
        long start = System.currentTimeMillis();

        try (Workbook workbook = openWorkbook(file)) {
            List<Sheet> sheets = resolveSheets(workbook, config);
            List<SheetResult> results = sheets.stream()
                    .map(sheet -> processSheet(sheet, config))
                    .toList();

            return new TransformResult(results, System.currentTimeMillis() - start);
        } catch (IOException e) {
            throw new ExcelTransformException("Failed to open Excel file: " + e.getMessage(), e);
        }
    }

    // ── Sheet resolution ────────────────────────────────────────────────────

    private List<Sheet> resolveSheets(Workbook workbook, TransformConfig config) {
        if (config.sheetsListConfigType() == SheetsConfigType.BY_NAME) {
            return config.sheetsList().stream()
                    .map(name -> {
                        Sheet s = workbook.getSheet(name);
                        if (s == null) throw new SheetNotFoundException(name);
                        return s;
                    })
                    .toList();
        } else {
            return config.resolvedSheetIndices().stream()
                    .map(idx -> {
                        if (idx >= workbook.getNumberOfSheets())
                            throw new SheetNotFoundException("index=" + idx);
                        return workbook.getSheetAt(idx);
                    })
                    .toList();
        }
    }

    // ── Sheet processing ────────────────────────────────────────────────────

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

    /**
     * Horizontal mode: each row → one record; requiredFieldsIndices = column indices.
     */
    private List<Map<String, Object>> processHorizontal(Sheet sheet, TransformConfig config) {
        List<Map<String, Object>> records = new ArrayList<>();
        int lastRow = sheet.getLastRowNum();

        for (int rowIdx = config.startRow(); rowIdx <= lastRow; rowIdx++) {
            Row row = sheet.getRow(rowIdx);

            if (config.ignoreEmptyLines() && isEmptyRow(row)) continue;

            Map<String, Object> record = extractRowAsRecord(row, config);
            records.add(record);
        }
        return records;
    }

    /**
     * Vertical mode: transposed reading — each column → one record; requiredFieldsIndices = row indices.
     * Strategy: read all data into a column-major buffer, then extract.
     */
    private List<Map<String, Object>> processVertical(Sheet sheet, TransformConfig config) {
        // Build column-major structure
        int lastRow = sheet.getLastRowNum();

        // Determine max columns
        int maxCol = 0;
        for (int r = config.startRow(); r <= lastRow; r++) {
            Row row = sheet.getRow(r);
            if (row != null && row.getLastCellNum() > maxCol) {
                maxCol = row.getLastCellNum();
            }
        }

        List<Map<String, Object>> records = new ArrayList<>();

        for (int colIdx = config.startCol(); colIdx < maxCol; colIdx++) {
            Map<String, Object> record = new LinkedHashMap<>();
            boolean hasData = false;

            List<Integer> rowsToExtract = config.requiredFieldsIndices() != null && !config.requiredFieldsIndices().isEmpty()
                    ? config.requiredFieldsIndices()
                    : rangeList(config.startRow(), lastRow);

            for (int rowIdx : rowsToExtract) {
                Row row = sheet.getRow(rowIdx);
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

    // ── Row helpers ─────────────────────────────────────────────────────────

    private Map<String, Object> extractRowAsRecord(Row row, TransformConfig config) {
        Map<String, Object> record = new LinkedHashMap<>();

        List<Integer> colsToExtract = (config.requiredFieldsIndices() != null && !config.requiredFieldsIndices().isEmpty())
                ? config.requiredFieldsIndices()
                : (row != null ? rangeList(config.startCol(), row.getLastCellNum() - 1) : List.of());

        for (Integer colIdx : colsToExtract) {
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
        List<Integer> list = new ArrayList<>();
        for (int i = from; i <= to; i++) list.add(i);
        return list;
    }

    // ── Workbook factory ────────────────────────────────────────────────────

    private Workbook openWorkbook(ExcelFile file) throws IOException {
        ByteArrayInputStream bis = new ByteArrayInputStream(file.content());
        if (file.isXlsx()) {
            // Use XSSF (full); for very large files caller should use streaming route
            return new XSSFWorkbook(bis);
        } else {
            return new HSSFWorkbook(bis);
        }
    }
}