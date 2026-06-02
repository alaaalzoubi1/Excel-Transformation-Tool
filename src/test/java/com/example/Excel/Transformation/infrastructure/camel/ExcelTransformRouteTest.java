package com.example.Excel.Transformation.infrastructure.camel;



import com.example.Excel.Transformation.application.port.in.TransformExcelUseCase;
import com.example.Excel.Transformation.domain.exception.InvalidExcelFileException;
import com.example.Excel.Transformation.domain.model.ExcelFile;
import com.example.Excel.Transformation.domain.model.TransformConfig;
import com.example.Excel.Transformation.domain.model.TransformResult;
import com.example.Excel.Transformation.infrastructure.camel.route.ExchangeProperties;
import com.example.Excel.Transformation.infrastructure.camel.route.ExcelTransformRoute;
import org.apache.camel.CamelContext;
import org.apache.camel.Exchange;
import org.apache.camel.ProducerTemplate;
import org.apache.camel.test.spring.junit5.CamelSpringBootTest;
import org.apache.camel.test.spring.junit5.MockEndpoints;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.annotation.DirtiesContext;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@CamelSpringBootTest
@SpringBootTest
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
@DisplayName("ExcelTransformRoute (Camel integration)")
class ExcelTransformRouteTest {

    @Autowired ProducerTemplate producerTemplate;
    @Autowired CamelContext      camelContext;

    @MockBean TransformExcelUseCase transformExcelUseCase;

    private final ExcelFile validFile = new ExcelFile(
            "test.xlsx",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            new byte[]{1, 2, 3}
    );

    private final TransformConfig validConfig = new TransformConfig(
            TransformConfig.SheetsConfigType.BY_NAME,
            List.of("Sheet1"),
            TransformConfig.ReadDirection.HORIZONTAL,
            0, 0, List.of(), false
    );

    @Test
    @DisplayName("route returns TransformResult in exchange body on success")
    void routeReturnsResultOnSuccess() {
        TransformResult expected = new TransformResult(
                List.of(new TransformResult.SheetResult("Sheet1", 0,
                        List.of(Map.of("col_0", "value")), 1, 1)),
                5L
        );
        when(transformExcelUseCase.transform(any(), any())).thenReturn(expected);

        Exchange exchange = producerTemplate.request(
                ExcelTransformRoute.ROUTE_TRANSFORM,
                ex -> {
                    ex.setProperty(ExchangeProperties.EXCEL_FILE, validFile);
                    ex.setProperty(ExchangeProperties.TRANSFORM_CONFIG, validConfig);
                }
        );

        assertThat(exchange.getMessage().getBody(TransformResult.class)).isEqualTo(expected);
    }

    @Test
    @DisplayName("route propagates InvalidExcelFileException when file is missing")
    void routeFailsWhenFileMissing() {
        Exchange exchange = producerTemplate.request(
                ExcelTransformRoute.ROUTE_TRANSFORM,
                ex -> ex.setProperty(ExchangeProperties.TRANSFORM_CONFIG, validConfig)
                // intentionally omit EXCEL_FILE
        );

        assertThat(exchange.getException()).isInstanceOf(InvalidExcelFileException.class);
    }

    @Test
    @DisplayName("all three routes are registered in CamelContext")
    void allRoutesRegistered() {
        assertThat(camelContext.getRoute("excel-transform-main")).isNotNull();
        assertThat(camelContext.getRoute("excel-validate")).isNotNull();
        assertThat(camelContext.getRoute("excel-process")).isNotNull();
    }
}
