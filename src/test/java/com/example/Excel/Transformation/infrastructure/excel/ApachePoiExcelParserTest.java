package com.example.Excel.Transformation.infrastructure.excel;



import com.example.Excel.Transformation.domain.exception.SheetNotFoundException;
import com.example.Excel.Transformation.domain.model.ExcelFile;
import com.example.Excel.Transformation.domain.model.TransformConfig;
import com.example.Excel.Transformation.domain.model.TransformResult;
import com.example.Excel.Transformation.infrastructure.config.ExcelProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.*;

@DisplayName("ApachePoiExcelParser")
class ApachePoiExcelParserTest {

    private ApachePoiExcelParser parser;

    @BeforeEach
    void setUp() {
        parser = new ApachePoiExcelParser(new CellValueExtractor(),new ExcelProperties(52428800,100_000,10000));
    }

    // ── Helper ─────────────────────────────────────────────────────────────

    private ExcelFile buildFile(byte[] bytes) {
        return new ExcelFile("test.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", bytes);
    }

    private TransformConfig horizontalConfig(String sheetName, int startRow) {
        return new TransformConfig(
                TransformConfig.SheetsConfigType.BY_NAME,
                List.of(sheetName),
                TransformConfig.ReadDirection.HORIZONTAL,
                startRow, 0,
                List.of(),
                false
        );
    }

    // ── Horizontal tests ───────────────────────────────────────────────────

    @Nested
    @DisplayName("Horizontal mode")
    class HorizontalMode {

        @Test
        @DisplayName("reads all rows from specified sheet")
        void readsAllRows() {
            byte[] bytes = ExcelTestBuilder.create()
                    .addSheet("Sheet1")
                    .row("Alice", 30, true)
                    .row("Bob",   25, false)
                    .toBytes();

            TransformResult result = parser.parse(buildFile(bytes), horizontalConfig("Sheet1", 0));

            assertThat(result.sheets()).hasSize(1);
            List<Map<String, Object>> records = result.sheets().get(0).records();
            assertThat(records).hasSize(2);
            assertThat(records.get(0)).containsEntry("col_0", "Alice");
            assertThat(records.get(0)).containsEntry("col_1", 30L);
            assertThat(records.get(0)).containsEntry("col_2", true);
        }

        @Test
        @DisplayName("respects startRow offset")
        void respectsStartRow() {
            byte[] bytes = ExcelTestBuilder.create()
                    .addSheet("Data")
                    .row("header1", "header2")   // row 0 — should be skipped
                    .row("val1", "val2")          // row 1
                    .toBytes();

            TransformResult result = parser.parse(buildFile(bytes), horizontalConfig("Data", 1));

            assertThat(result.sheets().get(0).records()).hasSize(1);
            assertThat(result.sheets().get(0).records().get(0)).containsEntry("col_0", "val1");
        }

        @Test
        @DisplayName("skips empty rows when ignoreEmptyLines=true")
        void skipsEmptyRows() {
            byte[] bytes = ExcelTestBuilder.create()
                    .addSheet("Sheet1")
                    .row("A")
                    .emptyRow()
                    .row("B")
                    .toBytes();

            TransformConfig config = new TransformConfig(
                    TransformConfig.SheetsConfigType.BY_NAME,
                    List.of("Sheet1"),
                    TransformConfig.ReadDirection.HORIZONTAL,
                    0, 0, List.of(), true   // ignoreEmptyLines=true
            );

            TransformResult result = parser.parse(buildFile(bytes), config);
            assertThat(result.sheets().get(0).records()).hasSize(2);
        }

        @Test
        @DisplayName("extracts only requiredFieldsIndices columns")
        void respectsRequiredFields() {
            byte[] bytes = ExcelTestBuilder.create()
                    .addSheet("Sheet1")
                    .row("A", "B", "C", "D")
                    .toBytes();

            TransformConfig config = new TransformConfig(
                    TransformConfig.SheetsConfigType.BY_NAME,
                    List.of("Sheet1"),
                    TransformConfig.ReadDirection.HORIZONTAL,
                    0, 0,
                    List.of(0, 2),   // only columns 0 and 2
                    false
            );

            Map<String, Object> record = parser.parse(buildFile(bytes), config)
                    .sheets().get(0).records().get(0);

            assertThat(record).containsOnlyKeys("col_0", "col_2");
            assertThat(record).containsEntry("col_0", "A");
            assertThat(record).containsEntry("col_2", "C");
        }

        @Test
        @DisplayName("resolves sheet by index when config is BY_INDEX")
        void resolvesByIndex() {
            byte[] bytes = ExcelTestBuilder.create()
                    .addSheet("First")
                    .row("X")
                    .and()
                    .addSheet("Second")
                    .row("Y")
                    .toBytes();

            TransformConfig config = new TransformConfig(
                    TransformConfig.SheetsConfigType.BY_INDEX,
                    List.of("1"),    // second sheet
                    TransformConfig.ReadDirection.HORIZONTAL,
                    0, 0, List.of(), false
            );

            TransformResult result = parser.parse(buildFile(bytes), config);
            assertThat(result.sheets().get(0).sheetName()).isEqualTo("Second");
            assertThat(result.sheets().get(0).records().get(0)).containsEntry("col_0", "Y");
        }

        @Test
        @DisplayName("throws SheetNotFoundException for unknown sheet name")
        void throwsForUnknownSheet() {
            byte[] bytes = ExcelTestBuilder.create()
                    .addSheet("Existing").row("x").toBytes();

            assertThatThrownBy(() -> parser.parse(buildFile(bytes), horizontalConfig("NoSuchSheet", 0)))
                    .isInstanceOf(SheetNotFoundException.class)
                    .hasMessageContaining("NoSuchSheet");
        }
    }

    // ── Vertical tests ─────────────────────────────────────────────────────

    @Nested
    @DisplayName("Vertical mode")
    class VerticalMode {

        @Test
        @DisplayName("each column becomes a record")
        void columnsBecomesRecords() {
            byte[] bytes = ExcelTestBuilder.create()
                    .addSheet("Sheet1")
                    .row("A1", "B1")
                    .row("A2", "B2")
                    .toBytes();

            TransformConfig config = new TransformConfig(
                    TransformConfig.SheetsConfigType.BY_NAME,
                    List.of("Sheet1"),
                    TransformConfig.ReadDirection.VERTICAL,
                    0, 0, List.of(), false
            );

            TransformResult result = parser.parse(buildFile(bytes), config);
            // 2 columns → 2 records
            assertThat(result.sheets().get(0).records()).hasSize(2);
        }

        @Test
        @DisplayName("extracts only required row indices per column")
        void respectsRequiredRowIndices() {
            byte[] bytes = ExcelTestBuilder.create()
                    .addSheet("Sheet1")
                    .row("R0C0", "R0C1")
                    .row("R1C0", "R1C1")
                    .row("R2C0", "R2C1")
                    .toBytes();

            TransformConfig config = new TransformConfig(
                    TransformConfig.SheetsConfigType.BY_NAME,
                    List.of("Sheet1"),
                    TransformConfig.ReadDirection.VERTICAL,
                    0, 0,
                    List.of(0, 2),   // rows 0 and 2 only
                    false
            );

            List<Map<String, Object>> records = parser.parse(buildFile(bytes), config)
                    .sheets().get(0).records();

            assertThat(records.get(0)).containsOnlyKeys("row_0", "row_2");
        }
    }

    // ── Multi-sheet tests ──────────────────────────────────────────────────

    @Nested
    @DisplayName("Multi-sheet")
    class MultiSheet {

        @Test
        @DisplayName("processes multiple sheets in order")
        void processesMultipleSheets() {
            byte[] bytes = ExcelTestBuilder.create()
                    .addSheet("Sales").row("100").and()
                    .addSheet("HR").row("Alice").toBytes();

            TransformConfig config = new TransformConfig(
                    TransformConfig.SheetsConfigType.BY_NAME,
                    List.of("Sales", "HR"),
                    TransformConfig.ReadDirection.HORIZONTAL,
                    0, 0, List.of(), false
            );

            TransformResult result = parser.parse(buildFile(bytes), config);
            assertThat(result.sheets()).hasSize(2);
            assertThat(result.sheets().get(0).sheetName()).isEqualTo("Sales");
            assertThat(result.sheets().get(1).sheetName()).isEqualTo("HR");
        }
    }
}
