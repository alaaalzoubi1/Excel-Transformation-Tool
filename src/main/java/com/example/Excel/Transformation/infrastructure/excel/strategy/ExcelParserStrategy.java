package com.example.Excel.Transformation.infrastructure.excel.strategy;


import com.example.Excel.Transformation.domain.model.ExcelFile;
import com.example.Excel.Transformation.domain.model.TransformConfig;
import com.example.Excel.Transformation.domain.model.TransformResult;

/**
 * Strategy interface for Excel parsing.
 *
 * Two implementations:
 *   - DomExcelParserStrategy  → XSSFWorkbook / HSSFWorkbook (full DOM in memory)
 *   - SaxExcelParserStrategy  → SAX event model (streaming, fixed memory)
 *
 * The router (ApachePoiExcelParser) selects the correct strategy at runtime
 * based on file size and format, so callers never need to know which is used.
 */
public interface ExcelParserStrategy {

    /**
     * Returns true if this strategy can handle the given file.
     * The router calls canHandle() on each strategy in priority order
     * and uses the first match.
     */
    boolean canHandle(ExcelFile file, TransformConfig config);

    /**
     * Parse the file and return the structured result.
     * Implementations must close all resources before returning.
     */
    TransformResult parse(ExcelFile file, TransformConfig config);
}
