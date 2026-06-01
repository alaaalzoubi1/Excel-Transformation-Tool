package com.example.Excel.Transformation.infrastructure.excel;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.ZoneId;

/**
 * Single-responsibility component: extracts a typed Java value from a POI Cell.
 * Keeps cell-type handling out of the main parser.
 */
@Slf4j
@Component
public class CellValueExtractor {

    private final DataFormatter dataFormatter = new DataFormatter();

    public Object extract(Cell cell) {
        if (cell == null) return null;

        return switch (cell.getCellType()) {
            case NUMERIC -> extractNumeric(cell);
            case STRING  -> cell.getStringCellValue();
            case BOOLEAN -> cell.getBooleanCellValue();
            case FORMULA -> extractFormula(cell);
            case BLANK   -> null;
            case ERROR   -> {
                log.warn("Cell error at row={} col={}", cell.getRowIndex(), cell.getColumnIndex());
                yield null;
            }
            default      -> null;
        };
    }

    private Object extractNumeric(Cell cell) {
        if (DateUtil.isCellDateFormatted(cell)) {
            try {
                return cell.getLocalDateTimeCellValue();
            } catch (Exception e) {
                return dataFormatter.formatCellValue(cell);
            }
        }
        double val = cell.getNumericCellValue();
        // Return Long for whole numbers to avoid "42.0" in JSON
        if (val == Math.floor(val) && !Double.isInfinite(val)) {
            return (long) val;
        }
        return val;
    }

    private Object extractFormula(Cell cell) {
        try {
            CachedValueType cachedType = CachedValueType.from(cell.getCachedFormulaResultType());
            return switch (cachedType) {
                case NUMERIC  -> extractNumeric(cell);
                case STRING   -> cell.getStringCellValue();
                case BOOLEAN  -> cell.getBooleanCellValue();
                default       -> dataFormatter.formatCellValue(cell);
            };
        } catch (Exception e) {
            log.warn("Formula evaluation failed at row={} col={}", cell.getRowIndex(), cell.getColumnIndex());
            return null;
        }
    }

    private enum CachedValueType {
        NUMERIC, STRING, BOOLEAN, ERROR, BLANK;

        static CachedValueType from(CellType type) {
            return switch (type) {
                case NUMERIC  -> NUMERIC;
                case STRING   -> STRING;
                case BOOLEAN  -> BOOLEAN;
                case ERROR    -> ERROR;
                default       -> BLANK;
            };
        }
    }

    // Override to fix POI API - use getCachedFormulaResultType correctly
    private CachedValueType getCachedType(Cell cell) {
        return CachedValueType.from(cell.getCachedFormulaResultType());
    }
}
