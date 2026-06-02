package com.example.Excel.Transformation.api.controller;



import com.example.Excel.Transformation.application.port.in.TransformExcelUseCase;
import com.example.Excel.Transformation.domain.exception.InvalidExcelFileException;
import com.example.Excel.Transformation.domain.exception.SheetNotFoundException;
import com.example.Excel.Transformation.domain.model.TransformResult;
import com.example.Excel.Transformation.infrastructure.excel.ExcelTestBuilder;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.camel.CamelContext;
import org.apache.camel.ProducerTemplate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@DisplayName("ExcelTransformController (integration)")
class ExcelTransformControllerIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;

    // Mock the use case so controller test stays focused on HTTP layer
    @MockBean TransformExcelUseCase transformExcelUseCase;

    private static final String URL = "/api/v1/transform/excel";

    private MockMultipartFile xlsxFile() {
        byte[] bytes = ExcelTestBuilder.create()
                .addSheet("Sheet1").row("A", "B").toBytes();
        return new MockMultipartFile("file", "test.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", bytes);
    }

    private MockMultipartFile configPart(String configJson) {
        return new MockMultipartFile("config", "", MediaType.APPLICATION_JSON_VALUE,
                configJson.getBytes());
    }

    private String validConfig() {
        return """
                {
                  "sheetsListConfigType": "BY_NAME",
                  "sheetsList": ["Sheet1"],
                  "direction": "HORIZONTAL",
                  "startRow": 0,
                  "startCol": 0,
                  "requiredFieldsIndices": [],
                  "ignoreEmptyLines": false
                }
                """;
    }

    @Test
    @DisplayName("POST /excel returns 200 with result")
    void returns200OnSuccess() throws Exception {
        TransformResult result = new TransformResult(
                List.of(new TransformResult.SheetResult("Sheet1", 0,
                        List.of(Map.of("col_0", "A")), 1, 1)),
                10L
        );
        when(transformExcelUseCase.transform(any(), any())).thenReturn(result);

        mockMvc.perform(multipart(URL)
                        .file(xlsxFile())
                        .file(configPart(validConfig())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sheets").isArray())
                .andExpect(jsonPath("$.sheets[0].sheetName").value("Sheet1"))
                .andExpect(jsonPath("$.totalRecords").value(1));
    }

    @Test
    @DisplayName("POST /excel returns 400 when file is unsupported format")
    void returns400ForUnsupportedFormat() throws Exception {
        when(transformExcelUseCase.transform(any(), any()))
                .thenThrow(new InvalidExcelFileException("Unsupported file format: 'data.csv'"));

        MockMultipartFile csvFile = new MockMultipartFile("file", "data.csv", "text/csv",
                new byte[]{1, 2, 3});

        mockMvc.perform(multipart(URL)
                        .file(csvFile)
                        .file(configPart(validConfig())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("INVALID_INPUT"));
    }

    @Test
    @DisplayName("POST /excel returns 422 when sheet not found")
    void returns422WhenSheetNotFound() throws Exception {
        when(transformExcelUseCase.transform(any(), any()))
                .thenThrow(new SheetNotFoundException("MissingSheet"));

        mockMvc.perform(multipart(URL)
                        .file(xlsxFile())
                        .file(configPart(validConfig())))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error").value("SHEET_NOT_FOUND"));
    }

    @Test
    @DisplayName("POST /excel returns 400 when config JSON is malformed")
    void returns400ForMalformedConfigJson() throws Exception {
        mockMvc.perform(multipart(URL)
                        .file(xlsxFile())
                        .file(configPart("{bad json")))
                .andExpect(status().isBadRequest());
    }
}