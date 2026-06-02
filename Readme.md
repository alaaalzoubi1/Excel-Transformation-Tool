# Excel Transform Service

A production-ready **Spring Boot + Apache Camel** service that transforms Excel files (`.xlsx` / `.xls`) into structured JSON records.

---

## Architecture

The project follows **Clean Architecture** — dependencies always point inward:

```
┌─────────────────────────────────────────────────────────┐
│  API Layer          (controller, DTOs, mapper)           │
│  ─────────────────────────────────────────────────────  │
│  Infrastructure     (Camel routes, POI parser, config)   │
│  ─────────────────────────────────────────────────────  │
│  Application        (use case, ports)                    │
│  ─────────────────────────────────────────────────────  │
│  Domain             (models, exceptions) — no deps       │
└─────────────────────────────────────────────────────────┘
```

### Apache Camel Flow

```
REST Controller
      │
      ▼  (ProducerTemplate)
direct:transform-excel       [ExcelTransformRoute]
      │
      ├──▶ direct:validate-input     [ValidationProcessor]
      │
      └──▶ direct:process-excel      [ExcelTransformProcessor]
                                           │
                                           ▼
                                   TransformExcelUseCase
                                           │
                                           ▼
                                   ApachePoiExcelParser
```

### Package Structure

```
com.example.Excel.Transformation
├── ExcelTransformationTestApplication.java
├── api
│   ├── controller/         ExcelTransformController
│   ├── dto/
│   │   ├── request/        TransformRequest
│   │   └── response/       TransformResponse, ErrorResponse
│   └── mapper/             TransformMapper (MapStruct)
│   │ 
|   └── exception/          GlobalExceptionHandler
├── application
│   ├── port/
│   │   ├── in/             TransformExcelUseCase
│   │   └── out/            ExcelParserPort
│   └── usecase/            TransformExcelService
├── domain
│   ├── model/              TransformConfig, TransformResult, ExcelFile
│   └── exception/          ExcelTransformException, InvalidExcelFileException, SheetNotFoundException
└── infrastructure
    ├── camel/
    │   ├── processor/      ValidationProcessor, ExcelTransformProcessor
    │   └── route/          ExcelTransformRoute, ExchangeProperties
    ├── config/             CamelConfig, OpenApiConfig
    └── excel/              ApachePoiExcelParser, CellValueExtractor
```

---

## API Reference

### `POST /api/v1/transform/excel`

**Content-Type:** `multipart/form-data`

| Part     | Type   | Description                        |
|----------|--------|------------------------------------|
| `file`   | binary | `.xlsx` or `.xls` file (max 50MB)  |
| `config` | JSON   | Transformation configuration       |

#### Config JSON

```json
{
  "sheetsListConfigType": "BY_NAME",
  "sheetsList":           ["Sheet1", "Sheet2"],
  "direction":            "HORIZONTAL",
  "startRow":             0,
  "startCol":             0,
  "requiredFieldsIndices": [0, 1, 3],
  "ignoreEmptyLines":     true
}
```

| Field                  | Values                   | Description                                          |
|------------------------|--------------------------|------------------------------------------------------|
| `sheetsListConfigType` | `BY_NAME` / `BY_INDEX`   | How sheets in `sheetsList` are identified            |
| `sheetsList`           | `["Sheet1"]` / `["0"]`   | Sheet names or zero-based indices                    |
| `direction`            | `HORIZONTAL` / `VERTICAL`| Reading mode                                         |
| `startRow`             | integer ≥ 0              | Row offset to start reading                          |
| `startCol`             | integer ≥ 0              | Column offset to start reading                       |
| `requiredFieldsIndices`| `[0, 2, 4]` or `[]`      | Columns (H) or rows (V) to extract; empty = all      |
| `ignoreEmptyLines`     | boolean                  | Skip rows/columns where all cells are blank          |

#### Processing Modes

**Horizontal** — each row becomes one record; `requiredFieldsIndices` = column indices:
```
row 0:  Alice | 30 | Sales
row 1:  Bob   | 25 | HR
→ [{"col_0":"Alice","col_1":30,"col_2":"Sales"}, ...]
```

**Vertical** — each column becomes one record; `requiredFieldsIndices` = row indices:
```
col 0:  Alice | 30 | Sales
col 1:  Bob   | 25 | HR
→ [{"row_0":"Alice","row_1":30,"row_2":"Sales"}, ...]
```

#### Response

```json
{
  "sheets": [
    {
      "sheetName":        "Sheet1",
      "sheetIndex":       0,
      "records":          [{"col_0": "Alice", "col_1": 30}],
      "totalRows":        100,
      "extractedRecords": 98
    }
  ],
  "processingTimeMs": 45,
  "totalRecords":     98
}
```

#### Error Responses

| Status | Error              | Cause                                    |
|--------|--------------------|------------------------------------------|
| 400    | `INVALID_INPUT`    | Bad file format, invalid config values   |
| 400    | `INVALID_CONFIG_JSON` | Malformed JSON in config part         |
| 413    | `FILE_TOO_LARGE`   | File exceeds 50MB limit                  |
| 422    | `SHEET_NOT_FOUND`  | Referenced sheet doesn't exist           |
| 422    | `TRANSFORM_ERROR`  | Excel parsing / processing failure       |
| 500    | `INTERNAL_ERROR`   | Unexpected server error                  |

---

## Running Locally

**Prerequisites:** Java 17+, Maven 3.8+

```bash
# Build
mvn clean package

# Run
java -jar target/excel-transform-service-1.0.0.jar

# Swagger UI
open http://localhost:8080/swagger-ui.html
```

### cURL Example

```bash
curl -X POST http://localhost:8080/api/v1/transform/excel \
  -F "file=@/path/to/data.xlsx" \
  -F 'config={"sheetsListConfigType":"BY_NAME","sheetsList":["Sheet1"],"direction":"HORIZONTAL","startRow":1,"startCol":0,"requiredFieldsIndices":[],"ignoreEmptyLines":true}'
```

---

## Docker

```bash
# Build & run
docker-compose up --build

# Or manually
docker build -t excel-transform-service .
docker run -p 8080:8080 excel-transform-service
```

---

## Testing

```bash
# All tests
mvn test

# Unit tests only
mvn test -Dgroups="unit"

# With coverage report
mvn verify
```

### Test Coverage

| Layer          | Test Class                               | Type        |
|----------------|------------------------------------------|-------------|
| Domain/App     | `TransformExcelServiceTest`              | Unit        |
| Infrastructure | `ApachePoiExcelParserTest`               | Unit        |
| Infrastructure | `CellValueExtractorTest`                 | Unit        |
| Camel Routes   | `ExcelTransformRouteTest`                | Integration |
| API            | `ExcelTransformControllerIntegrationTest`| Integration |

---

## Design Decisions

- **Clean Architecture ports & adapters** — the domain and use case layers have zero framework imports. You can swap Camel, POI, or Spring without touching business logic.
- **Exchange properties over headers** — typed domain objects are passed as exchange properties (not headers) to avoid serialisation overhead inside the Camel pipeline.
- **`handled(false)` in Camel error handlers** — domain exceptions are allowed to propagate to Spring's `@RestControllerAdvice` rather than being swallowed by Camel, giving consistent HTTP error responses.
- **`CellValueExtractor` as a dedicated component** — isolates POI's complex cell-type switching from the main parser, making it independently testable.
- **`Long` for whole numbers** — avoids `42.0` appearing in JSON responses for numeric Excel cells.