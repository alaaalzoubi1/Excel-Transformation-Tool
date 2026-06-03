package com.example.Excel.Transformation.infrastructure.excel.strategy;

import com.example.Excel.Transformation.domain.model.ExcelFile;
import com.example.Excel.Transformation.domain.model.TransformConfig;
import com.example.Excel.Transformation.infrastructure.config.ExcelProperties;
import com.example.Excel.Transformation.infrastructure.excel.CellValueExtractor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Strategy selection")
class ExcelParserStrategySelectionTest {

    private static final long THRESHOLD = 10 * 1024 * 1024L; // 10 MB

    private DomExcelParserStrategy domStrategy;
    private SaxExcelParserStrategy saxStrategy;

    private TransformConfig horizontalConfig;
    private TransformConfig verticalConfig;

    @BeforeEach
    void setUp() {
        ExcelProperties props = new ExcelProperties(200 * 1024 * 1024L, 1_000_000, THRESHOLD);
        domStrategy      = new DomExcelParserStrategy(new CellValueExtractor(), props);
        saxStrategy      = new SaxExcelParserStrategy(props);
        horizontalConfig = config(TransformConfig.ReadDirection.HORIZONTAL);
        verticalConfig   = config(TransformConfig.ReadDirection.VERTICAL);
    }

    private ExcelFile xlsxFile(long sizeBytes) {
        byte[] content = new byte[(int) Math.min(sizeBytes, Integer.MAX_VALUE)];
        return new ExcelFile("test.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", content);
    }

    private ExcelFile xlsFile() {
        return new ExcelFile("test.xls", "application/vnd.ms-excel", new byte[]{1, 2, 3});
    }

    private TransformConfig config(TransformConfig.ReadDirection direction) {
        return new TransformConfig(TransformConfig.SheetsConfigType.BY_NAME,
                List.of("Sheet1"), direction, 0, 0, List.of(), false);
    }

    @Nested
    @DisplayName("SAX strategy canHandle")
    class SaxCanHandle {

        @Test
        @DisplayName("handles large xlsx horizontal")
        void largXlsxHorizontal() {
            assertThat(saxStrategy.canHandle(xlsxFile(THRESHOLD + 1), horizontalConfig)).isTrue();
        }

        @Test
        @DisplayName("rejects small xlsx (below threshold)")
        void smallXlsx() {
            assertThat(saxStrategy.canHandle(xlsxFile(THRESHOLD - 1), horizontalConfig)).isFalse();
        }

        @Test
        @DisplayName("rejects vertical mode")
        void verticalMode() {
            assertThat(saxStrategy.canHandle(xlsxFile(THRESHOLD + 1), verticalConfig)).isFalse();
        }

    }

    @Nested
    @DisplayName("DOM strategy canHandle")
    class DomCanHandle {

        @Test
        @DisplayName("handles small xlsx")
        void smallXlsx() {
            assertThat(domStrategy.canHandle(xlsxFile(1024), horizontalConfig)).isTrue();
        }

        @Test
        @DisplayName("handles .xls regardless of size")
        void xlsAnySize() {
            assertThat(domStrategy.canHandle(xlsFile(), horizontalConfig)).isTrue();
        }

        @Test
        @DisplayName("handles xlsx vertical (SAX cannot)")
        void xlsxVertical() {
            assertThat(domStrategy.canHandle(xlsxFile(THRESHOLD + 1), verticalConfig)).isFalse();
            // DOM only handles vertical for files below threshold
            assertThat(domStrategy.canHandle(xlsxFile(1024), verticalConfig)).isTrue();
        }

        @Test
        @DisplayName("rejects large xlsx horizontal (SAX takes it)")
        void largeXlsxHorizontal() {
            assertThat(domStrategy.canHandle(xlsxFile(THRESHOLD + 1), horizontalConfig)).isFalse();
        }
    }
}
