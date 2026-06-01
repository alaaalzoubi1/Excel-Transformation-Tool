package com.example.Excel.Transformation.infrastructure.camel.processor;


import com.example.Excel.Transformation.application.port.in.TransformExcelUseCase;
import com.example.Excel.Transformation.domain.model.ExcelFile;
import com.example.Excel.Transformation.domain.model.TransformConfig;
import com.example.Excel.Transformation.domain.model.TransformResult;
import com.example.Excel.Transformation.infrastructure.camel.route.ExchangeProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.camel.Exchange;
import org.apache.camel.Processor;
import org.springframework.stereotype.Component;

/**
 * Camel Processor — bridges the Camel exchange with the use case.
 * Extracts domain objects from exchange properties, invokes use case,
 * sets the result as the exchange body.
 */
@Slf4j
@Component("ExcelTransformProcessor")
@RequiredArgsConstructor
public class ExcelTransformProcessor implements Processor {

    private final TransformExcelUseCase transformExcelUseCase;

    @Override
    public void process(Exchange exchange) {
        ExcelFile file = exchange.getProperty(ExchangeProperties.EXCEL_FILE, ExcelFile.class);
        TransformConfig config = exchange.getProperty(ExchangeProperties.TRANSFORM_CONFIG, TransformConfig.class);

        log.debug("Invoking use case for file='{}'", file.originalFilename());

        TransformResult result = transformExcelUseCase.transform(file, config);

        // Result becomes the exchange body — the producer template will return it
        exchange.getMessage().setBody(result);
    }
}
