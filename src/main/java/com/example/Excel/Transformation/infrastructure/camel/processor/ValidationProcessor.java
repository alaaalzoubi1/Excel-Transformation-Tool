package com.example.Excel.Transformation.infrastructure.camel.processor;


import com.example.Excel.Transformation.domain.exception.InvalidExcelFileException;
import com.example.Excel.Transformation.domain.model.ExcelFile;
import com.example.Excel.Transformation.domain.model.TransformConfig;
import com.example.Excel.Transformation.infrastructure.camel.route.ExchangeProperties;
import lombok.extern.slf4j.Slf4j;
import org.apache.camel.Exchange;
import org.apache.camel.Processor;
import org.springframework.stereotype.Component;

/**
 * Camel Processor — validates presence of required exchange properties.
 * Deep business validation lives in the use case layer.
 */
@Slf4j
@Component("ValidationProcessor")
public class ValidationProcessor implements Processor {

    @Override
    public void process(Exchange exchange) {
        ExcelFile file = exchange.getProperty(ExchangeProperties.EXCEL_FILE, ExcelFile.class);
        TransformConfig config = exchange.getProperty(ExchangeProperties.TRANSFORM_CONFIG, TransformConfig.class);

        if (file == null) {
            throw new InvalidExcelFileException("No Excel file found in exchange");
        }
        if (config == null) {
            throw new InvalidExcelFileException("No TransformConfig found in exchange");
        }
        if (file.content() == null || file.content().length == 0) {
            throw new InvalidExcelFileException("Excel file content is empty");
        }

        exchange.setProperty(ExchangeProperties.FILENAME, file.originalFilename());
        log.debug("Validation passed for file='{}', size={}B", file.originalFilename(), file.sizeInBytes());
    }
}
