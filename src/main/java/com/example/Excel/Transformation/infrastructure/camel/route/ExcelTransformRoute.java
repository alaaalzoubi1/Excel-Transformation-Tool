package com.example.Excel.Transformation.infrastructure.camel.route;


import com.example.Excel.Transformation.domain.exception.ExcelTransformException;
import com.example.Excel.Transformation.domain.exception.InvalidExcelFileException;
import com.example.Excel.Transformation.domain.exception.SheetNotFoundException;
import com.example.Excel.Transformation.infrastructure.camel.processor.ExcelTransformProcessor;
import com.example.Excel.Transformation.infrastructure.camel.processor.ValidationProcessor;
import org.apache.camel.LoggingLevel;
import org.apache.camel.builder.RouteBuilder;
import org.springframework.stereotype.Component;

/**
 * Main Camel route — clean separation: routing logic lives here,
 * business logic in processors/beans.
 *
 * Flow:
 *   direct:transform-excel
 *     → validation
 *     → excel-processing
 *     → response
 *
 * Errors bubble up to the REST controller's exception handler.
 */
@Component
public class ExcelTransformRoute extends RouteBuilder {

    public static final String ROUTE_TRANSFORM  = "direct:transform-excel";
    public static final String ROUTE_VALIDATE   = "direct:validate-input";
    public static final String ROUTE_PROCESS    = "direct:process-excel";

    @Override
    public void configure() {

        // ── Global error handling ──────────────────────────────────────────
        onException(InvalidExcelFileException.class)
                .log(LoggingLevel.WARN, "Validation failed: ${exception.message}")
                .handled(true)
                .setProperty("camelExceptionCaught", exceptionMessage())
                .throwException(InvalidExcelFileException.class, "${exception.message}");

        onException(SheetNotFoundException.class)
                .log(LoggingLevel.WARN, "Sheet not found: ${exception.message}")
                .handled(true)
                .throwException(SheetNotFoundException.class, "${exception.message}");

        onException(ExcelTransformException.class)
                .log(LoggingLevel.ERROR, "Transform error: ${exception.message}")
                .handled(true)
                .throwException(ExcelTransformException.class, "${exception.message}");

        // ── Main orchestration route ───────────────────────────────────────
        from(ROUTE_TRANSFORM)
                .routeId("excel-transform-main")
                .log(LoggingLevel.INFO, "ExcelTransform", "Received transform request")
                .to(ROUTE_VALIDATE)
                .to(ROUTE_PROCESS)
                .log(LoggingLevel.INFO, "ExcelTransform", "Transform completed successfully");

        // ── Validation route ───────────────────────────────────────────────
        from(ROUTE_VALIDATE)
                .routeId("excel-validate")
                .log(LoggingLevel.DEBUG, "ExcelTransform", "Validating input")
                .process(ValidationProcessor.class.getSimpleName())
                .log(LoggingLevel.DEBUG, "ExcelTransform", "Validation passed");

        // ── Processing route ───────────────────────────────────────────────
        from(ROUTE_PROCESS)
                .routeId("excel-process")
                .log(LoggingLevel.DEBUG, "ExcelTransform",
                        "Processing Excel file: ${exchangeProperty.filename}")
                .process(ExcelTransformProcessor.class.getSimpleName())
                .log(LoggingLevel.DEBUG, "ExcelTransform", "Processing finished");
    }
}
