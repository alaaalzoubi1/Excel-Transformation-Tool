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
import org.apache.camel.ProducerTemplate;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/**
 * REST entry point. Responsibilities:
 *   1. Parse multipart request
 *   2. Populate Camel exchange properties
 *   3. Trigger the Camel route via ProducerTemplate
 *   4. Return the mapped response
 *
 * No business logic here — delegate everything downstream.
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
            description = "Accepts an .xlsx/.xls file and a JSON config object. Returns structured records."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Transformation successful",
                    content = @Content(schema = @Schema(implementation = TransformResponse.class))),
            @ApiResponse(responseCode = "400", description = "Invalid input"),
            @ApiResponse(responseCode = "422", description = "Processing error"),
            @ApiResponse(responseCode = "500", description = "Internal error")
    })
    @PostMapping(
            value    = "/excel",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<TransformResponse> transform(
            @Parameter(description = "Excel file (.xlsx or .xls)", required = true)
            @RequestPart("file") MultipartFile file,

            @Parameter(description = "JSON transformation configuration", required = true)
            @RequestPart("config") String configJson
    ) throws IOException {

        log.info("POST /api/v1/transform/excel — file='{}', size={}B",
                file.getOriginalFilename(), file.getSize());

        // Parse config JSON → DTO → domain model
        TransformRequest configDto   = objectMapper.readValue(configJson, TransformRequest.class);
        TransformConfig  config      = transformMapper.toDomain(configDto);
        ExcelFile        excelFile   = new ExcelFile(
                file.getOriginalFilename(),
                file.getContentType(),
                file.getBytes()
        );

        // Populate exchange properties and trigger the Camel route
        Map<String, Object> headers = new HashMap<>();
        headers.put(ExchangeProperties.EXCEL_FILE,      excelFile);
        headers.put(ExchangeProperties.TRANSFORM_CONFIG, config);

        TransformResult result = producerTemplate.requestBodyAndHeaders(
                ExcelTransformRoute.ROUTE_TRANSFORM,
                null,                  // body is carried via exchange properties
                headers,
                TransformResult.class
        );

        return ResponseEntity.ok(transformMapper.toResponse(result));
    }
}
