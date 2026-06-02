package com.example.Excel.Transformation.application.usecase;


import com.example.Excel.Transformation.application.port.out.ExcelParserPort;
import com.example.Excel.Transformation.domain.exception.InvalidExcelFileException;
import com.example.Excel.Transformation.domain.model.ExcelFile;
import com.example.Excel.Transformation.domain.model.TransformConfig;
import com.example.Excel.Transformation.domain.model.TransformResult;
import com.example.Excel.Transformation.infrastructure.config.ExcelProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("TransformExcelService")
class TransformExcelServiceTest {

    @Mock  ExcelParserPort excelParser;

    private TransformExcelService service;

    private ExcelFile validFile;
    private TransformConfig validConfig;

    @BeforeEach
    void setUp() {
        ExcelProperties properties =
                new ExcelProperties(
                        50_000_000L, // maxFileSizeBytes
                        100_000,     // maxRows
                        10_000       // streamingThreshold
                );

        service = new TransformExcelService(
                excelParser,
                properties
        );
        validFile = new ExcelFile("test.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                new byte[]{1, 2, 3});

        validConfig = new TransformConfig(
                TransformConfig.SheetsConfigType.BY_NAME,
                List.of("Sheet1"),
                TransformConfig.ReadDirection.HORIZONTAL,
                0, 0,
                List.of(),
                true
        );
    }

    @Nested
    @DisplayName("Happy path")
    class HappyPath {

        @Test
        @DisplayName("delegates to parser and returns result")
        void delegatesToParser() {
            TransformResult expected = new TransformResult(
                    List.of(new TransformResult.SheetResult("Sheet1", 0,
                            List.of(Map.of("col_0", "value")), 1, 1)),
                    10L
            );
            when(excelParser.parse(validFile, validConfig)).thenReturn(expected);

            TransformResult result = service.transform(validFile, validConfig);

            assertThat(result).isEqualTo(expected);
            verify(excelParser, times(1)).parse(validFile, validConfig);
        }
    }

    @Nested
    @DisplayName("File validation")
    class FileValidation {

        @Test
        @DisplayName("rejects null file content")
        void rejectsNullContent() {
            ExcelFile nullContent = new ExcelFile("test.xlsx", null, null);
            assertThatThrownBy(() -> service.transform(nullContent, validConfig))
                    .isInstanceOf(InvalidExcelFileException.class)
                    .hasMessageContaining("empty");
        }

        @Test
        @DisplayName("rejects empty file content")
        void rejectsEmptyContent() {
            ExcelFile emptyContent = new ExcelFile("test.xlsx", null, new byte[0]);
            assertThatThrownBy(() -> service.transform(emptyContent, validConfig))
                    .isInstanceOf(InvalidExcelFileException.class)
                    .hasMessageContaining("empty");
        }

        @Test
        @DisplayName("rejects unsupported file extension")
        void rejectsUnsupportedExtension() {
            ExcelFile csvFile = new ExcelFile("data.csv", "text/csv", new byte[]{1, 2, 3});
            assertThatThrownBy(() -> service.transform(csvFile, validConfig))
                    .isInstanceOf(InvalidExcelFileException.class)
                    .hasMessageContaining("Unsupported file format");
        }

        @Test
        @DisplayName("accepts .xls extension")
        void acceptsXlsExtension() {
            ExcelFile xlsFile = new ExcelFile("data.xls", "application/vnd.ms-excel", new byte[]{1, 2, 3});
            TransformResult expected = new TransformResult(List.of(), 5L);
            when(excelParser.parse(any(), any())).thenReturn(expected);

            assertThatNoException().isThrownBy(() -> service.transform(xlsFile, validConfig));
        }
    }

    @Nested
    @DisplayName("Config validation")
    class ConfigValidation {



        @Test
        @DisplayName("rejects negative startRow")
        void rejectsNegativeStartRow() {
            TransformConfig badConfig = new TransformConfig(
                    TransformConfig.SheetsConfigType.BY_NAME,
                    List.of("Sheet1"),
                    TransformConfig.ReadDirection.HORIZONTAL,
                    -1, 0, List.of(), false
            );
            assertThatThrownBy(() -> service.transform(validFile, badConfig))
                    .isInstanceOf(InvalidExcelFileException.class)
                    .hasMessageContaining("startRow");
        }

        @Test
        @DisplayName("rejects non-numeric sheet index when config type is BY_INDEX")
        void rejectsNonNumericSheetIndex() {
            TransformConfig badConfig = new TransformConfig(
                    TransformConfig.SheetsConfigType.BY_INDEX,
                    List.of("notANumber"),
                    TransformConfig.ReadDirection.HORIZONTAL,
                    0, 0, List.of(), false
            );
            assertThatThrownBy(() -> service.transform(validFile, badConfig))
                    .isInstanceOf(InvalidExcelFileException.class)
                    .hasMessageContaining("index");
        }
    }
}
