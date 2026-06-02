package com.example.Excel.Transformation.infrastructure.excel.sax;

import com.example.Excel.Transformation.domain.model.TransformConfig;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.xssf.usermodel.XSSFComment;
import org.apache.poi.xssf.eventusermodel.XSSFSheetXMLHandler.SheetContentsHandler;
import org.apache.poi.ss.util.CellReference;

import java.util.*;

/**
 * SAX sheet content handler — called by POI's event model once per cell.
 *
 * Memory model:
 *   - Only ONE row map is held in memory at a time.
 *   - On endRow() the completed map is appended to the result list and discarded.
 *   - RAM usage is O(output_records), not O(total_rows_in_file).
 *
 * For a 500k-row file where only 10k rows pass the filters,
 * only those 10k records are ever allocated.
 */
@Slf4j
public class SaxSheetContentHandler implements SheetContentsHandler {

    private final TransformConfig           config;
    private final List<Map<String, Object>> records;

    // Current row being assembled — null means the row is before startRow (skip)
    private int                 currentRowNum = -1;
    private Map<String, Object> currentRow    = null;

    // Total physical rows seen (used for SheetResult.totalRows reporting)
    private int totalRowsSeen = 0;

    // Derived once at construction — avoids repeated isEmpty() checks in the hot path
    private final boolean      hasRequiredCols;
    private final Set<Integer> requiredColSet;

    public SaxSheetContentHandler(TransformConfig config, List<Map<String, Object>> records) {
        this.config  = config;
        this.records = records;
        this.hasRequiredCols = config.requiredFieldsIndices() != null
                && !config.requiredFieldsIndices().isEmpty();
        this.requiredColSet  = hasRequiredCols
                ? new HashSet<>(config.requiredFieldsIndices())
                : Collections.emptySet();
    }

    public int getTotalRowsSeen() { return totalRowsSeen; }

    // ── SheetContentsHandler callbacks ───────────────────────────────────────

    @Override
    public void startRow(int rowNum) {
        currentRowNum = rowNum;
        totalRowsSeen++;
        currentRow = (rowNum >= config.startRow()) ? new LinkedHashMap<>() : null;
    }

    @Override
    public void endRow(int rowNum) {
        if (currentRow == null) return;
        if (config.ignoreEmptyLines() && currentRow.isEmpty()) return;
        records.add(currentRow);
        currentRow = null;
    }

    @Override
    public void cell(String cellReference, String formattedValue, XSSFComment comment) {
        if (currentRow == null) return;

        int colIdx = new CellReference(cellReference).getCol();

        // startCol offset filter
        if (colIdx < config.startCol()) return;

        // requiredFieldsIndices filter (HORIZONTAL: column filter)
        if (hasRequiredCols && !requiredColSet.contains(colIdx)) return;

        currentRow.put("col_" + colIdx, parseValue(formattedValue));
    }

    // ── Value coercion ───────────────────────────────────────────────────────

    /**
     * SAX delivers every cell value as a formatted String.
     * We try to coerce to Long / Double / Boolean so the JSON output
     * matches the DOM strategy — no "42.0" strings for whole numbers.
     */
    private Object parseValue(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String trimmed = raw.trim();
        // Long (whole number)
        try { return Long.parseLong(trimmed); } catch (NumberFormatException ignored) {}
        // Double
        try { return Double.parseDouble(trimmed); } catch (NumberFormatException ignored) {}
        // Boolean
        if ("TRUE".equalsIgnoreCase(trimmed))  return Boolean.TRUE;
        if ("FALSE".equalsIgnoreCase(trimmed)) return Boolean.FALSE;
        return raw;
    }

    // ── Unused interface method ──────────────────────────────────────────────

    @Override
    public void headerFooter(String text, boolean isHeader, String tagName) { /* no-op */ }
}
