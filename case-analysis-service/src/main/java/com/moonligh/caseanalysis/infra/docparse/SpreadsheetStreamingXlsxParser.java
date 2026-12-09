package com.moonligh.caseanalysis.infra.docparse;

import com.moonligh.caseanalysis.infra.ocr.OcrProperties;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.extern.log4j.Log4j2;
import org.apache.poi.openxml4j.opc.OPCPackage;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.util.XMLHelper;
import org.apache.poi.xssf.eventusermodel.ReadOnlySharedStringsTable;
import org.apache.poi.xssf.eventusermodel.XSSFReader;
import org.apache.poi.xssf.eventusermodel.XSSFSheetXMLHandler;
import org.apache.poi.xssf.eventusermodel.XSSFSheetXMLHandler.SheetContentsHandler;
import org.apache.poi.xssf.model.StylesTable;
import org.apache.poi.xssf.usermodel.XSSFComment;
import org.springframework.util.StringUtils;
import org.xml.sax.ContentHandler;
import org.xml.sax.InputSource;
import org.xml.sax.XMLReader;

/**
 * xlsx 流式解析（SAX）：不构建整本 {@code XSSFWorkbook}，适合大文件 OCR。
 */
@Log4j2
public final class SpreadsheetStreamingXlsxParser {

    private SpreadsheetStreamingXlsxParser() {}

    public static SpreadsheetSectionParser.ParseOutcome parse(InputStream in, OcrProperties props) {
        List<SectionDraft> sections = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        if (in == null) {
            return new SpreadsheetSectionParser.ParseOutcome(sections, warnings);
        }
        int maxSheets = props == null ? 30 : Math.max(1, props.getMaxExcelSheets());
        int fullRows = props == null ? 200 : Math.max(10, props.getExcelFullRows());
        int headRows = props == null ? 80 : Math.max(1, props.getExcelHeadRows());
        int tailRows = props == null ? 20 : Math.max(0, props.getExcelTailRows());
        int midKeep = props == null ? 40 : Math.max(0, props.getExcelMidKeepRows());
        int maxScan = props == null ? 5000 : Math.max(100, props.getExcelMaxScanRows());
        int maxCell = props == null ? 200 : Math.max(20, props.getExcelMaxCellChars());
        int highMin = props == null ? 40 : Math.max(20, props.getExcelImportanceMinChars());

        try (OPCPackage pkg = OPCPackage.open(in)) {
            ReadOnlySharedStringsTable strings = new ReadOnlySharedStringsTable(pkg);
            XSSFReader reader = new XSSFReader(pkg);
            StylesTable styles = reader.getStylesTable();
            DataFormatter formatter = new DataFormatter();
            Iterator<InputStream> sheets = reader.getSheetsData();
            XSSFReader.SheetIterator sheetIterator = (XSSFReader.SheetIterator) sheets;
            int sheetIdx = 0;
            while (sheetIterator.hasNext()) {
                try (InputStream sheetStream = sheetIterator.next()) {
                    String name = sheetIterator.getSheetName();
                    if (name == null) {
                        name = "Sheet" + (sheetIdx + 1);
                    }
                    if (sheetIdx >= maxSheets) {
                        warnings.add("Excel 工作表超过上限 " + maxSheets + "，后续表已跳过。");
                        break;
                    }
                    SpreadsheetRowSampler sampler =
                            new SpreadsheetRowSampler(headRows, tailRows, midKeep, maxScan, highMin);
                    SheetRowHandler handler = new SheetRowHandler(sampler, maxCell);
                    XMLReader parser = XMLHelper.newXMLReader();
                    ContentHandler contentHandler =
                            new XSSFSheetXMLHandler(styles, null, strings, handler, formatter, false);
                    parser.setContentHandler(contentHandler);
                    parser.parse(new InputSource(sheetStream));
                    SpreadsheetRowSampler.FinishResult fin = sampler.finish();
                    if (fin.totalPhysical() == 0) {
                        sheetIdx++;
                        continue;
                    }
                    String body = fin.buildBody(fullRows);
                    sections.add(
                            SectionDraft.ok("【工作表：" + name + "】", PageLayoutKind.TABLE, PageRoute.TEXT, body));
                    if (fin.totalPhysical() > fullRows || fin.scanCapped() || !fin.mid().isEmpty()) {
                        warnings.add(buildWarn(name, fin, headRows, tailRows, midKeep));
                    }
                    sheetIdx++;
                }
            }
        } catch (Exception e) {
            log.warn("xlsx 流式解析失败：{}", e.getMessage());
            warnings.add("xlsx 流式解析失败：" + e.getMessage());
        }
        return new SpreadsheetSectionParser.ParseOutcome(sections, warnings);
    }

    private static String buildWarn(
            String name, SpreadsheetRowSampler.FinishResult fin, int head, int tail, int mid) {
        StringBuilder sb = new StringBuilder();
        sb.append("【工作表：")
                .append(name)
                .append("】共约 ")
                .append(fin.totalPhysical())
                .append(" 行有效数据；摘要保留首 ")
                .append(Math.min(head, fin.head().size()))
                .append(" / 重要性中间 ")
                .append(fin.mid().size())
                .append(" / 尾 ")
                .append(Math.min(tail, fin.tail().size()))
                .append(" 行");
        if (fin.scanCapped()) {
            sb.append("（已达扫行上限）");
        }
        sb.append("。");
        return sb.toString();
    }

    private static final class SheetRowHandler implements SheetContentsHandler {
        private final SpreadsheetRowSampler sampler;
        private final int maxCell;
        private final Map<Integer, String> cells = new LinkedHashMap<>();
        private boolean stop;

        SheetRowHandler(SpreadsheetRowSampler sampler, int maxCell) {
            this.sampler = sampler;
            this.maxCell = maxCell;
        }

        @Override
        public void startRow(int rowNum) {
            cells.clear();
        }

        @Override
        public void endRow(int rowNum) {
            if (stop) {
                return;
            }
            String line = joinCells(cells, maxCell);
            if (!sampler.offer(line)) {
                stop = true;
            }
        }

        @Override
        public void cell(String cellReference, String formattedValue, XSSFComment comment) {
            if (stop || !StringUtils.hasText(formattedValue)) {
                return;
            }
            int col;
            try {
                col = new CellReference(cellReference).getCol();
            } catch (Exception e) {
                col = cells.size();
            }
            String v = formattedValue.trim();
            if (v.length() > maxCell) {
                v = v.substring(0, maxCell) + "…";
            }
            cells.put(col, v);
        }

        @Override
        public void headerFooter(String text, boolean isHeader, String tagName) {
            // ignore
        }
    }

    static String joinCells(Map<Integer, String> cells, int maxCell) {
        if (cells == null || cells.isEmpty()) {
            return "";
        }
        int maxCol = cells.keySet().stream().mapToInt(Integer::intValue).max().orElse(-1);
        java.util.List<String> cols = new java.util.ArrayList<>(maxCol + 1);
        for (int c = 0; c <= maxCol; c++) {
            String v = cells.get(c);
            v = v == null ? "" : v.trim();
            if (v.length() > maxCell) {
                v = v.substring(0, maxCell) + "…";
            }
            cols.add(v);
        }
        while (!cols.isEmpty() && cols.get(cols.size() - 1).isEmpty()) {
            cols.remove(cols.size() - 1);
        }
        if (cols.isEmpty() || cols.stream().allMatch(String::isEmpty)) {
            return "";
        }
        return String.join("\t", cols);
    }
}
