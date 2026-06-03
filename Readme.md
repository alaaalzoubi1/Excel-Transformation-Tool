# Excel Transform Service

A production-ready **Spring Boot + Apache Camel** service that transforms Excel files (`.xlsx` / `.xls`) into structured JSON records.

Supports files from a few KB up to **200 MB+** using an automatic DOM ↔ SAX streaming strategy.

---

## Architecture

The project follows **Clean Architecture** — dependencies always point inward, never outward:

```
┌──────────────────────────────────────────────────────────────┐
│  API Layer          controller · DTOs · MapStruct mapper     │
│  ──────────────────────────────────────────────────────────  │
│  Infrastructure     Camel routes · POI parsers · config      │
│  ──────────────────────────────────────────────────────────  │
│  Application        use case · input port · output port      │
│  ──────────────────────────────────────────────────────────  │
│  Domain             models · exceptions  (zero deps)         │
└──────────────────────────────────────────────────────────────┘
```

Swapping Spring, Camel, or POI requires no changes to the domain or application layers.

---

## Apache Camel Flow

```
POST /api/v1/transform/excel
        │
        ▼  ProducerTemplate.request()
direct:transform-excel          ExcelTransformRoute
        │
        ├──▶ direct:validate-input       ValidationProcessor
        │         (presence of ExcelFile + TransformConfig in exchange)
        │
        └──▶ direct:process-excel        ExcelTransformProcessor
                      │
                      ▼
              TransformExcelUseCase      (application layer)
                      │  file size check · config validation
                      ▼
              ApachePoiExcelParser       (infrastructure — router)
                      │
              ┌───────┴────────┐
              ▼                ▼
    SaxExcelParserStrategy  DomExcelParserStrategy
    (large .xlsx, Order 1)  (small .xlsx + .xls, Order 2)
```

Exchange properties (not headers) carry typed domain objects across route segments — no serialisation overhead.

---

## File Processing Strategy

### Automatic selection

The router `ApachePoiExcelParser` picks a strategy at runtime:

| File type | Size vs threshold | Mode | Strategy |
|-----------|-------------------|------|----------|
| `.xlsx` | > threshold | HORIZONTAL | **SAX streaming** |
| `.xlsx` | ≤ threshold | HORIZONTAL | DOM |
| `.xlsx` | any | VERTICAL | DOM (random access required) |
| `.xls` | any | any | DOM (BIFF8, SAX not applicable) |

Default threshold: **10 MB** (`APP_EXCEL_STREAMING_THRESHOLD_BYTES`).

### DOM strategy (DomExcelParserStrategy)

Uses `XSSFWorkbook` / `HSSFWorkbook` — loads the full workbook into a Java object tree.

```
Memory:   ~3–5× file size in heap while open
Speed:    fastest for small files (no XML event overhead)
Features: formula evaluation · date detection · random cell access · VERTICAL mode
Limit:    ~50 MB comfortable; beyond that risk GC pressure / OutOfMemoryError
```

### SAX strategy (SaxExcelParserStrategy)

Uses POI's `XSSFSheetXMLHandler` event model — fires callbacks per cell, never builds a tree.

```
Memory:   O(output_records) ≈ 15 MB overhead + result list size
          A 500k-row file where 10k rows match filters → only 10k records allocated
Speed:    3–4× faster than DOM for large files (no object tree construction)
Features: horizontal mode · by-name / by-index sheet selection · all filters
Limits:   sequential only · no live formula recalc · VERTICAL mode not supported
```

### Memory comparison

```
File size    DOM heap      SAX heap
─────────────────────────────────────
  10 MB      30–50 MB      ~15 MB
  50 MB     150–250 MB     ~15 MB
 100 MB     300–500 MB     ~16 MB
 200 MB     600 MB–1 GB+   ~18 MB
```

---

## Validation Pipeline (fast-fail order)

```
1. File size bytes      O(1)  — before POI opens anything        → 400 LIMIT_EXCEEDED
2. File extension       O(1)  — .xlsx / .xls only                → 400 INVALID_INPUT
3. Config sanity        O(n)  — startRow ≥ 0, valid indices       → 400 INVALID_INPUT
4. Row count            O(s)  — sheet metadata only, no cells     → 400 LIMIT_EXCEEDED
5. Parse                       strategy chosen here
```

Step 4 uses `sheet.getLastRowNum()` for DOM (reads the `<dimension>` XML tag, zero cell I/O)
and a size-based estimate for SAX (avoids double-open of large files).

---

## Package Structure

```
com.exceltransform
├── ExcelTransformApplication.java
├── api
│   ├── controller/        ExcelTransformController
│   ├── dto/
│   │   ├── request/       TransformRequest
│   │   └── response/      TransformResponse · ErrorResponse
│   ├── mapper/            TransformMapper (MapStruct)
│   └── exception/         GlobalExceptionHandler
├── application
│   ├── port/
│   │   ├── in/            TransformExcelUseCase
│   │   └── out/           ExcelParserPort
│   └── usecase/           TransformExcelService
├── domain
│   ├── model/             TransformConfig · TransformResult · ExcelFile
│   └── exception/         ExcelTransformException · InvalidExcelFileException
│                          SheetNotFoundException · ExcelLimitExceededException
└── infrastructure
    ├── camel/
    │   ├── processor/     ValidationProcessor · ExcelTransformProcessor
    │   └── route/         ExcelTransformRoute · ExchangeProperties
    ├── config/            CamelConfig · OpenApiConfig 
    │                      ExcelProperties
    └── excel/
        ├── ApachePoiExcelParser      (router — implements ExcelParserPort)
        ├── CellValueExtractor        (DOM cell type handler)
        ├── sax/
        │   └── SaxSheetContentHandler
        └── strategy/
            ├── ExcelParserStrategy   (interface)
            ├── DomExcelParserStrategy
            └── SaxExcelParserStrategy
```

---

## API Reference

### `POST /api/v1/transform/excel`

**Content-Type:** `multipart/form-data`

| Part | Type | Description |
|------|------|-------------|
| `file` | binary | `.xlsx` or `.xls` (default max 200 MB) |
| `config` | JSON string | Transformation configuration |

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

| Field | Values | Default | Description |
|-------|--------|---------|-------------|
| `sheetsListConfigType` | `BY_NAME` / `BY_INDEX` | `BY_NAME` | How sheets are identified |
| `sheetsList` | `["Sheet1"]` / `["0"]` | *omit* | Omit or leave empty = **all sheets** |
| `direction` | `HORIZONTAL` / `VERTICAL` | `HORIZONTAL` | Reading mode |
| `startRow` | integer ≥ 0 | `0` | Row offset to start (skips header rows) |
| `startCol` | integer ≥ 0 | `0` | Column offset to start |
| `requiredFieldsIndices` | `[0, 2]` / `[]` | `[]` | Columns (H) or rows (V) to extract; empty = all |
| `ignoreEmptyLines` | boolean | `false` | Skip rows/columns where all cells are blank |

All fields are optional — omitting everything processes the entire file with defaults.

#### Processing Modes

**HORIZONTAL** — each row → one record; `requiredFieldsIndices` = column indices:
```
row 0:  Alice | 30 | Sales
row 1:  Bob   | 25 | HR
→ [{"col_0":"Alice","col_1":30,"col_2":"Sales"}, {"col_0":"Bob","col_1":25,"col_2":"HR"}]
```

**VERTICAL** — each column → one record; `requiredFieldsIndices` = row indices:
```
col 0:  Alice | 30 | Sales
col 1:  Bob   | 25 | HR
→ [{"row_0":"Alice","row_1":30,"row_2":"Sales"}, {"row_0":"Bob","row_1":25,"row_2":"HR"}]
```

> **Note:** VERTICAL mode always uses the DOM strategy (requires random cell access).

#### Response

```json
{
  "sheets": [
    {
      "sheetName":        "Sheet1",
      "sheetIndex":       0,
      "records":          [{"col_0": "Alice", "col_1": 30}],
      "totalRows":        5000,
      "extractedRecords": 4998
    }
  ],
  "processingTimeMs": 340,
  "totalRecords":     4998
}
```

#### Error Responses

| Status | Error | Cause |
|--------|-------|-------|
| `400` | `INVALID_INPUT` | Bad file format, invalid config values |
| `400` | `INVALID_CONFIG_JSON` | Malformed JSON in config part |
| `400` | `LIMIT_EXCEEDED` | File size or row count exceeds configured limits |
| `413` | `FILE_TOO_LARGE` | File exceeds Spring's multipart limit |
| `422` | `SHEET_NOT_FOUND` | Referenced sheet name/index doesn't exist |
| `422` | `TRANSFORM_ERROR` | Excel parsing failure |
| `500` | `INTERNAL_ERROR` | Unexpected server error |

---

## Configuration (.env)

| Variable | Default | Description |
|----------|---------|-------------|
| `SERVER_PORT` | `8080` | HTTP port |
| `MULTIPART_MAX_FILE_SIZE` | `200MB` | Spring multipart hard limit |
| `MULTIPART_MAX_REQUEST_SIZE` | `202MB` | Total request size limit |
| `APP_EXCEL_MAX_FILE_SIZE_BYTES` | `209715200` (200 MB) | App-level file size limit |
| `APP_EXCEL_MAX_ROWS` | `1000000` | Max processable rows |
| `APP_EXCEL_STREAMING_THRESHOLD_BYTES` | `10485760` (10 MB) | DOM ↔ SAX switch point |
| `LOG_LEVEL_APP` | `DEBUG` | Application log level |
| `LOG_LEVEL_CAMEL` | `INFO` | Camel log level |

**Threshold tuning:** a safe rule is `threshold ≤ available_heap / 5`.
With `-XX:MaxRAMPercentage=75` on a 1 GB container: `1024 × 0.75 / 5 ≈ 150 MB`.

---

## Running Locally

**Prerequisites:** Java 17+, Maven 3.8+

```bash
# 1. Copy environment template
cp .env.example .env
# edit .env as needed

# 2. Build
mvn clean package

# 3. Run (Spring Boot reads .env via OS environment or a dotenv plugin)
export $(cat .env | xargs) && java -jar target/excel-transform-service-1.0.0.jar

# 4. Swagger UI
open http://localhost:8080/swagger-ui.html
```

### cURL Examples

**Small file (DOM):**
```bash
curl -X POST http://localhost:8080/api/v1/transform/excel \
  -F "file=@data.xlsx" \
  -F 'config={"direction":"HORIZONTAL","startRow":1,"ignoreEmptyLines":true}'
```

**Large file (SAX — auto-selected above threshold):**
```bash
curl -X POST http://localhost:8080/api/v1/transform/excel \
  -F "file=@large_data.xlsx" \
  -F 'config={"sheetsListConfigType":"BY_NAME","sheetsList":["Sales"],"direction":"HORIZONTAL","startRow":1,"requiredFieldsIndices":[0,1,2],"ignoreEmptyLines":true}'
```

---

## Docker

```bash
# Build & run (reads .env automatically via docker-compose)
docker-compose up --build

# Or manually with env vars
docker build -t excel-transform-service .
docker run -p 8080:8080 \
  -e APP_EXCEL_STREAMING_THRESHOLD_BYTES=10485760 \
  -e APP_EXCEL_MAX_ROWS=1000000 \
  excel-transform-service
```

---

## Testing

```bash
# All tests
mvn test

# With coverage report
mvn verify
```

### Test Coverage

| Layer | Test Class | Type |
|-------|-----------|------|
| Application | `TransformExcelServiceTest` | Unit |
| Infrastructure | `ApachePoiExcelParserTest` | Unit |
| Infrastructure | `CellValueExtractorTest` | Unit |
| Camel Routes | `ExcelTransformRouteTest` | Integration |
| API | `ExcelTransformControllerIntegrationTest` | Integration |

---

## Design Decisions

**Strategy pattern for parsing** — `ExcelParserStrategy` interface with `@Order`-based selection. Adding a new strategy (async, chunked, CSV passthrough) requires zero changes to callers.

**SAX over SXSSF for reading** — SXSSF in POI is write-only. For true read-streaming of `.xlsx`, the correct API is `XSSFSheetXMLHandler` with SAX.

**`handled(false)` in Camel** — domain exceptions propagate to Spring's `@RestControllerAdvice` rather than being swallowed by Camel, giving consistent HTTP error shapes.

**Exchange properties over headers** — typed domain objects cross route segments without JSON serialisation.

**`Long` for whole numbers** — `sheet.getLastRowNum()` returns `int`; numeric cells with value `42.0` are coerced to `42L` in both DOM (`CellValueExtractor`) and SAX (`SaxSheetContentHandler.parseValue()`).

**Fast-fail validation ordering** — cheapest checks first (O(1) size/extension checks) before any I/O, so invalid requests are rejected before POI touches the file.