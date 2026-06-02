package com.example.Excel.Transformation.infrastructure.excel.strategy;
import com.example.Excel.Transformation.domain.exception.ExcelTransformException;
import com.example.Excel.Transformation.domain.exception.SheetNotFoundException;
import com.example.Excel.Transformation.domain.model.ExcelFile;
import com.example.Excel.Transformation.domain.model.TransformConfig;
import com.example.Excel.Transformation.domain.model.TransformConfig.SheetsConfigType;
import com.example.Excel.Transformation.domain.model.TransformResult;
import com.example.Excel.Transformation.domain.model.TransformResult.SheetResult;
import com.example.Excel.Transformation.infrastructure.config.ExcelProperties;
import com.example.Excel.Transformation.infrastructure.excel.sax.SaxSheetContentHandler;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.openxml4j.opc.OPCPackage;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.xssf.eventusermodel.XSSFReader;
import org.apache.poi.xssf.eventusermodel.XSSFSheetXMLHandler;
import org.apache.poi.xssf.model.SharedStrings;
import org.apache.poi.xssf.model.StylesTable;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.xml.sax.ContentHandler;
import org.xml.sax.InputSource;
import org.xml.sax.XMLReader;

import javax.xml.parsers.SAXParserFactory;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.*;

/**
 * SAX strategy — uses POI's XSSFSheetXMLHandler (event model) for xlsx.
 *
 * ── Why SAX? ─────────────────────────────────────────────────────────────────
 *
 * XSSFWorkbook (DOM) loads the entire workbook into a Java object tree.
 * A 100 MB xlsx file typically occupies 300–500 MB of heap while open.
 * For large files this risks OutOfMemoryError and long GC pauses.
 *
 * SAX fires events per cell — it never builds the full tree in memory.
 * Our SaxSheetContentHandler assembles ONE row at a time; completed rows
 * are immediately appended and the row map is discarded.
 *
 * ── Memory profile ───────────────────────────────────────────────────────────
 *
 *   DOM:  O(file_size × 3-5)  → 100 MB file = 300-500 MB heap
 *   SAX:  O(output_records)   → 100 MB file = ~15 MB overhead + result list
 *
 * ── Limitations vs DOM ───────────────────────────────────────────────────────
 *
 *   ✗ Sequential only — no random cell access
 *   ✗ Formula results use cached values — no live recalculation
 *   ✗ VERTICAL mode not supported — falls back to DOM
 *   ✗ .xls (BIFF8) not supported — SAX is XML-only
 *
 * Order(1) — evaluated before DOM. Takes priority for large xlsx.
 */
@Slf4j
@Component
@Order(1)
@RequiredArgsConstructor
public class SaxExcelParserStrategy implements ExcelParserStrategy {

    private final ExcelProperties excelProperties;

    // ── Strategy selection ───────────────────────────────────────────────────

    @Override
    public boolean canHandle(ExcelFile file, TransformConfig config) {
        if (!file.isXlsx()) return false;
        if (config.direction() == TransformConfig.ReadDirection.VERTICAL) return false;
        return file.sizeInBytes() > excelProperties.streamingThresholdBytes();
    }

    // ── Parsing ──────────────────────────────────────────────────────────────

    @Override
    public TransformResult parse(ExcelFile file, TransformConfig config) {
        long start = System.currentTimeMillis();
        log.info("SAX strategy: streaming '{}' ({} B, threshold {} B)",
                file.originalFilename(), file.sizeInBytes(),
                excelProperties.streamingThresholdBytes());

        try (OPCPackage pkg = OPCPackage.open(new ByteArrayInputStream(file.content()))) {

            XSSFReader    reader = new XSSFReader(pkg);
            SharedStrings sst    = reader.getSharedStringsTable();
            StylesTable   styles = reader.getStylesTable();
            DataFormatter fmt    = new DataFormatter();

            List<SheetDescriptor> targets = resolveTargets(reader, config);
            List<SheetResult>     results = new ArrayList<>();

            for (SheetDescriptor desc : targets) {
                List<Map<String, Object>> records = new ArrayList<>();
                SaxSheetContentHandler handler = new SaxSheetContentHandler(config, records);

                parseSheet(desc.stream(), sst, styles, fmt, handler);

                results.add(new SheetResult(
                        desc.name(), desc.index(),
                        records,
                        handler.getTotalRowsSeen(),
                        records.size()
                ));
                log.debug("SAX: sheet='{}' → {} records extracted", desc.name(), records.size());
            }

            return new TransformResult(results, System.currentTimeMillis() - start);

        } catch (ExcelTransformException e) {
            throw e;
        } catch (Exception e) {
            throw new ExcelTransformException("SAX streaming failed: " + e.getMessage(), e);
        }
    }

    // ── SAX parsing per sheet ────────────────────────────────────────────────

    private void parseSheet(InputStream sheetStream,
                            SharedStrings sst, StylesTable styles,
                            DataFormatter fmt,
                            SaxSheetContentHandler contentHandler) throws Exception {

        ContentHandler saxHandler = new XSSFSheetXMLHandler(
                styles, null, sst, contentHandler, fmt, false);

        SAXParserFactory factory = SAXParserFactory.newInstance();
        factory.setNamespaceAware(true);
        XMLReader xmlReader = factory.newSAXParser().getXMLReader();
        xmlReader.setContentHandler(saxHandler);

        try (sheetStream) {
            xmlReader.parse(new InputSource(sheetStream));
        }
    }

    // ── Sheet resolution ─────────────────────────────────────────────────────

    /**
     * Iterates XSSFReader.SheetIterator to collect all sheet streams in workbook order.
     * We only use getSheetName() — no rId needed — which is available in all POI 5.x versions.
     *
     * Streams for sheets that won't be parsed are closed immediately to free resources.
     */
    private List<SheetDescriptor> resolveTargets(XSSFReader reader,
                                                 TransformConfig config) throws Exception {

        // Collect all sheets in order: index + name + stream
        List<SheetEntry> allSheets = new ArrayList<>();
        XSSFReader.SheetIterator it = (XSSFReader.SheetIterator) reader.getSheetsData();
        int idx = 0;
        while (it.hasNext()) {
            InputStream stream = it.next();           // advance iterator first
            String      name   = it.getSheetName();  // then read metadata
            allSheets.add(new SheetEntry(idx++, name, stream));
        }

        // ── All-sheets mode ──────────────────────────────────────────────────
        boolean selectAll = config.sheetsList() == null || config.sheetsList().isEmpty();
        if (selectAll) {
            return allSheets.stream()
                    .map(e -> new SheetDescriptor(e.name(), e.index(), e.stream()))
                    .toList();
        }

        // ── BY_NAME ──────────────────────────────────────────────────────────
        if (config.sheetsListConfigType() == SheetsConfigType.BY_NAME) {
            Set<String> wanted = new HashSet<>(config.sheetsList());

            List<SheetDescriptor> result = new ArrayList<>();
            for (SheetEntry e : allSheets) {
                if (wanted.contains(e.name())) {
                    result.add(new SheetDescriptor(e.name(), e.index(), e.stream()));
                } else {
                    closeQuietly(e.stream());
                }
            }

            // Validate every requested name was found
            Set<String> found = new HashSet<>();
            result.forEach(d -> found.add(d.name()));
            config.sheetsList().forEach(name -> {
                if (!found.contains(name)) throw new SheetNotFoundException(name);
            });
            return result;
        }

        // ── BY_INDEX ─────────────────────────────────────────────────────────
        List<Integer> indices   = config.resolvedSheetIndices();
        Set<Integer>  wantedIdx = new HashSet<>(indices);

        List<SheetDescriptor> result = new ArrayList<>();
        for (SheetEntry e : allSheets) {
            if (wantedIdx.contains(e.index())) {
                result.add(new SheetDescriptor(e.name(), e.index(), e.stream()));
            } else {
                closeQuietly(e.stream());
            }
        }

        // Validate every requested index was found
        indices.forEach(i -> {
            boolean found = result.stream().anyMatch(d -> d.index() == i);
            if (!found) throw new SheetNotFoundException(
                    "index=" + i + " (workbook has " + allSheets.size() + " sheet(s))");
        });
        return result;
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    private void closeQuietly(InputStream stream) {
        try { if (stream != null) stream.close(); } catch (Exception ignored) {}
    }

    // ── Internal value objects ────────────────────────────────────────────────

    /** Raw entry collected from SheetIterator — stream not yet filtered */
    private record SheetEntry(int index, String name, InputStream stream) {}

    /** Filtered entry — only sheets we will actually parse */
    private record SheetDescriptor(String name, int index, InputStream stream) {}
}