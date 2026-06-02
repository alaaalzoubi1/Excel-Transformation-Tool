package com.example.Excel.Transformation;

import com.example.Excel.Transformation.infrastructure.config.ExcelProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@SpringBootApplication
@EnableConfigurationProperties(ExcelProperties.class)
public class ExcelTransformationTestApplication {
	public static void main(String[] args) {
		SpringApplication.run(ExcelTransformationTestApplication.class, args);
	}
}
