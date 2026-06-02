package com.example.Excel.Transformation.infrastructure.excel;


import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayOutputStream;
import java.io.IOException;

/**
 * Test utility — builds in-memory .xlsx files for unit tests.
 * Avoids coupling tests to real file paths.
 */
public class ExcelTestBuilder {

    private final Workbook workbook = new XSSFWorkbook();

    public static ExcelTestBuilder create() {
        return new ExcelTestBuilder();
    }

    public SheetBuilder addSheet(String name) {
        return new SheetBuilder(workbook.createSheet(name), this);
    }

    public byte[] toBytes() {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            workbook.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new RuntimeException("Failed to serialize test workbook", e);
        }
    }

    public static class SheetBuilder {
        private final Sheet sheet;
        private final ExcelTestBuilder parent;
        private int rowCursor = 0;

        SheetBuilder(Sheet sheet, ExcelTestBuilder parent) {
            this.sheet  = sheet;
            this.parent = parent;
        }

        public SheetBuilder row(Object... values) {
            Row row = sheet.createRow(rowCursor++);
            for (int i = 0; i < values.length; i++) {
                if (values[i] == null) continue;
                if (values[i] instanceof Number n) {
                    row.createCell(i).setCellValue(n.doubleValue());
                } else if (values[i] instanceof Boolean b) {
                    row.createCell(i).setCellValue(b);
                } else {
                    row.createCell(i).setCellValue(values[i].toString());
                }
            }
            return this;
        }

        public SheetBuilder emptyRow() {
            sheet.createRow(rowCursor++);
            return this;
        }

        public ExcelTestBuilder and() {
            return parent;
        }

        public byte[] toBytes() {
            return parent.toBytes();
        }
    }
}
