package com.example.Excel.Transformation.application.port.out;

import com.example.Excel.Transformation.domain.model.ExcelFile;
import com.example.Excel.Transformation.domain.model.TransformConfig;
import com.example.Excel.Transformation.domain.model.TransformResult;

/**
 * Secondary port — abstracts Excel parsing infrastructure.
 * The use case depends on this interface, not on Apache POI directly.
 */
public interface ExcelParserPort {
    TransformResult parse(ExcelFile file, TransformConfig config);
}