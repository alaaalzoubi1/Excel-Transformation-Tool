package com.example.Excel.Transformation.api.controller;



import com.example.Excel.Transformation.api.dto.request.TransformRequest;
import com.example.Excel.Transformation.api.dto.response.TransformResponse;
import com.example.Excel.Transformation.api.mapper.TransformMapper;
import com.example.Excel.Transformation.domain.model.ExcelFile;
import com.example.Excel.Transformation.domain.model.TransformConfig;
import com.example.Excel.Transformation.domain.model.TransformResult;
import com.example.Excel.Transformation.infrastructure.camel.route.ExchangeProperties;
import com.example.Excel.Transformation.infrastructure.camel.route.ExcelTransformRoute;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.camel.Exchange;
import org.apache.camel.ProducerTemplate;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

/**
 * REST entry point. Responsibilities:
 *   1. Parse multipart request
 *   2. Build domain objects (ExcelFile, TransformConfig)
 *   3. Populate Camel exchange properties and trigger the route
 *   4. Return the mapped HTTP response
 *
 * No business logic here — everything is delegated downstream.
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/transform")
@RequiredArgsConstructor
@Tag(name = "Excel Transformation", description = "Transform Excel files to structured JSON")
public class ExcelTransformController {

    private final ProducerTemplate producerTemplate;
    private final TransformMapper  transformMapper;
    private final ObjectMapper     objectMapper;

    @Operation(
            summary     = "Transform Excel to JSON",
            description = "Accepts a multipart .xlsx/.xls file and a JSON config. Returns structured records."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Transformation successful",
                    content = @Content(schema = @Schema(implementation = TransformResponse.class))),
            @ApiResponse(responseCode = "400", description = "Invalid input or malformed config JSON"),
            @ApiResponse(responseCode = "413", description = "File too large (max 50MB)"),
            @ApiResponse(responseCode = "422", description = "Processing error (bad sheet name, etc.)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    @PostMapping(
            value    = "/excel",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<TransformResponse> transform(
            @Parameter(description = "Excel file (.xlsx or .xls)", required = true)
            @RequestPart("file") MultipartFile file,

            @Parameter(description = "JSON transformation config", required = true,
                    schema = @Schema(implementation = TransformRequest.class))
            @RequestPart("config") String configJson
    ) throws IOException {

        log.info("POST /api/v1/transform/excel — file='{}', size={}B",
                file.getOriginalFilename(), file.getSize());

        // ── Build domain objects ──────────────────────────────────────────
        TransformRequest configDto = objectMapper.readValue(configJson, TransformRequest.class);
        TransformConfig  config    = transformMapper.toDomain(configDto);
        ExcelFile        excelFile = new ExcelFile(
                file.getOriginalFilename(),
                file.getContentType(),
                file.getBytes()
        );

        // ── Send to Camel route via exchange properties ───────────────────
        Exchange exchange = producerTemplate.request(
                ExcelTransformRoute.ROUTE_TRANSFORM,
                ex -> {
                    ex.setProperty(ExchangeProperties.EXCEL_FILE,       excelFile);
                    ex.setProperty(ExchangeProperties.TRANSFORM_CONFIG, config);
                }
        );

        // Camel swallows exceptions into exchange.getException() when handled(false).
        // We must re-throw them here so @RestControllerAdvice can produce the correct HTTP response.
        Exception camelException = exchange.getException();
        if (camelException != null) {
            if (camelException instanceof RuntimeException re) throw re;
            throw new RuntimeException(camelException);
        }

        TransformResult result = exchange.getMessage().getBody(TransformResult.class);
        if (result == null) {
            throw new com.example.Excel.Transformation.domain.exception.ExcelTransformException(
                    "No result returned from processing pipeline");
        }

        return ResponseEntity.ok(transformMapper.toResponse(result));
    }
}