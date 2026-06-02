package com.example.Excel.Transformation.infrastructure.camel.route;

import com.example.Excel.Transformation.domain.exception.ExcelTransformException;
import com.example.Excel.Transformation.domain.exception.InvalidExcelFileException;
import com.example.Excel.Transformation.domain.exception.SheetNotFoundException;
import com.example.Excel.Transformation.infrastructure.camel.processor.ExcelTransformProcessor;
import com.example.Excel.Transformation.infrastructure.camel.processor.ValidationProcessor;
import lombok.RequiredArgsConstructor;
import org.apache.camel.LoggingLevel;
import org.apache.camel.builder.RouteBuilder;
import org.springframework.stereotype.Component;

/**
 * Main Camel route — clean separation: routing logic lives here,
 * business logic in processors/beans.
 *
 * Flow:
 *   direct:transform-excel
 *     → direct:validate-input   (ValidationProcessor)
 *     → direct:process-excel    (ExcelTransformProcessor)
 *
 * Processors are injected as Spring beans — no string-based lookups.
 */
@Component
@RequiredArgsConstructor
public class ExcelTransformRoute extends RouteBuilder {

    public static final String ROUTE_TRANSFORM = "direct:transform-excel";
    public static final String ROUTE_VALIDATE  = "direct:validate-input";
    public static final String ROUTE_PROCESS   = "direct:process-excel";

    private final ValidationProcessor    validationProcessor;
    private final ExcelTransformProcessor excelTransformProcessor;

    @Override
    public void configure() {

        // ── Error handling: re-throw domain exceptions so Spring @RestControllerAdvice handles them ──
        onException(InvalidExcelFileException.class)
                .log(LoggingLevel.WARN, "ExcelTransform", "Validation failed: ${exception.message}")
                .handled(false);

        onException(SheetNotFoundException.class)
                .log(LoggingLevel.WARN, "ExcelTransform", "Sheet not found: ${exception.message}")
                .handled(false);

        onException(ExcelTransformException.class)
                .log(LoggingLevel.ERROR, "ExcelTransform", "Transform error: ${exception.message}")
                .handled(false);

        // ── Main orchestration route ──────────────────────────────────────
        from(ROUTE_TRANSFORM)
                .routeId("excel-transform-main")
                .log(LoggingLevel.INFO, "ExcelTransform", "Received transform request")
                .to(ROUTE_VALIDATE)
                .to(ROUTE_PROCESS)
                .log(LoggingLevel.INFO, "ExcelTransform", "Transform completed successfully");

        // ── Validation sub-route ──────────────────────────────────────────
        from(ROUTE_VALIDATE)
                .routeId("excel-validate")
                .log(LoggingLevel.DEBUG, "ExcelTransform", "Validating input")
                .process(validationProcessor)
                .log(LoggingLevel.DEBUG, "ExcelTransform", "Validation passed");

        // ── Processing sub-route ──────────────────────────────────────────
        from(ROUTE_PROCESS)
                .routeId("excel-process")
                .log(LoggingLevel.DEBUG, "ExcelTransform",
                        "Processing file: ${exchangeProperty." + ExchangeProperties.FILENAME + "}")
                .process(excelTransformProcessor)
                .log(LoggingLevel.DEBUG, "ExcelTransform", "Processing finished");
    }
}