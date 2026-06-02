package com.example.Excel.Transformation.infrastructure.excel;



import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("CellValueExtractor")
class CellValueExtractorTest {

    private CellValueExtractor extractor;
    private Workbook workbook;
    private Sheet sheet;

    @BeforeEach
    void setUp() {
        extractor = new CellValueExtractor();
        workbook  = new XSSFWorkbook();
        sheet     = workbook.createSheet("Test");
    }

    @AfterEach
    void tearDown() throws IOException {
        workbook.close();
    }

    private Cell cell(int col) {
        Row row = sheet.getRow(0);
        if (row == null) row = sheet.createRow(0);
        return row.createCell(col);
    }

    @Test
    @DisplayName("returns null for null cell")
    void returnsNullForNullCell() {
        assertThat(extractor.extract(null)).isNull();
    }

    @Test
    @DisplayName("returns null for BLANK cell")
    void returnsNullForBlankCell() {
        Cell c = cell(0);
        c.setBlank();
        assertThat(extractor.extract(c)).isNull();
    }

    @Test
    @DisplayName("returns String for STRING cell")
    void returnsStringValue() {
        Cell c = cell(0);
        c.setCellValue("hello");
        assertThat(extractor.extract(c)).isEqualTo("hello");
    }

    @Test
    @DisplayName("returns Long for whole number NUMERIC cell")
    void returnsLongForWholeNumber() {
        Cell c = cell(0);
        c.setCellValue(42.0);
        assertThat(extractor.extract(c)).isEqualTo(42L);
    }

    @Test
    @DisplayName("returns Double for decimal NUMERIC cell")
    void returnsDoubleForDecimal() {
        Cell c = cell(0);
        c.setCellValue(3.14);
        assertThat(extractor.extract(c)).isEqualTo(3.14);
    }

    @Test
    @DisplayName("returns Boolean for BOOLEAN cell")
    void returnsBooleanValue() {
        Cell c = cell(0);
        c.setCellValue(true);
        assertThat(extractor.extract(c)).isEqualTo(true);
    }
}
