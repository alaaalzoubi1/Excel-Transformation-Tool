package com.example.Excel.Transformation.application.port.in;

import com.example.Excel.Transformation.domain.model.ExcelFile;
import com.example.Excel.Transformation.domain.model.TransformConfig;
import com.example.Excel.Transformation.domain.model.TransformResult;

/**
 * Primary port — defines what the application can do.
 * The controller depends on this interface, never on the implementation.
 */
public interface TransformExcelUseCase {
    TransformResult transform(ExcelFile file, TransformConfig config);
}