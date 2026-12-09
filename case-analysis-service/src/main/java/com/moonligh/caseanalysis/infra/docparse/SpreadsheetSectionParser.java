package com.moonligh.caseanalysis.infra.docparse;

import com.moonligh.caseanalysis.infra.ocr.OcrProperties;
import java.util.ArrayList;
import java.util.List;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;

/**
 * Excel → 按 Sheet 切节；行级使用首尾窗 + 中间重要性抽样（不全表进 List）。
 */
public final class SpreadsheetSectionParser {

    public record ParseOutcome(List<SectionDraft> sections, List<String> warnings) {}

    private SpreadsheetSectionParser() {}

    public static ParseOutcome parse(Workbook wb, OcrProperties props) {
        List<SectionDraft> sections = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        if (wb == null) {
            return new ParseOutcome(sections, warnings);
        }
        int maxSheets = props == null ? 30 : Math.max(1, props.getMaxExcelSheets());
        int fullRows = props == null ? 200 : Math.max(10, props.getExcelFullRows());
        int headRows = props == null ? 80 : Math.max(1, props.getExcelHeadRows());
        int tailRows = props == null ? 20 : Math.max(0, props.getExcelTailRows());
        int midKeep = props == null ? 40 : Math.max(0, props.getExcelMidKeepRows());
        int maxScan = props == null ? 5000 : Math.max(100, props.getExcelMaxScanRows());
        int maxCell = props == null ? 200 : Math.max(20, props.getExcelMaxCellChars());
        int highMin = props == null ? 40 : Math.max(20, props.getExcelImportanceMinChars());

        DataFormatter fmt = new DataFormatter();
        int sheetCount = Math.min(wb.getNumberOfSheets(), maxSheets);
        if (wb.getNumberOfSheets() > maxSheets) {
            warnings.add("Excel 共 " + wb.getNumberOfSheets() + " 个工作表，本次仅处理前 " + maxSheets + " 个。");
        }
        for (int i = 0; i < sheetCount; i++) {
            Sheet sheet = wb.getSheetAt(i);
            if (sheet == null) {
                continue;
            }
            String name = sheet.getSheetName() == null ? ("Sheet" + (i + 1)) : sheet.getSheetName();
            SpreadsheetRowSampler sampler =
                    new SpreadsheetRowSampler(headRows, tailRows, midKeep, maxScan, highMin);
            int lastRow = sheet.getLastRowNum();
            for (int r = 0; r <= lastRow; r++) {
                Row row = sheet.getRow(r);
                String line = formatRow(row, fmt, maxCell);
                if (!sampler.offer(line)) {
                    break;
                }
            }
            SpreadsheetRowSampler.FinishResult fin = sampler.finish();
            if (fin.totalPhysical() == 0) {
                continue;
            }
            String body = fin.buildBody(fullRows);
            sections.add(SectionDraft.ok("【工作表：" + name + "】", PageLayoutKind.TABLE, PageRoute.TEXT, body));
            if (fin.totalPhysical() > fullRows || fin.scanCapped() || !fin.mid().isEmpty()) {
                warnings.add(
                        "【工作表："
                                + name
                                + "】共约 "
                                + fin.totalPhysical()
                                + " 行有效数据；摘要保留首 "
                                + fin.head().size()
                                + " / 重要性中间 "
                                + fin.mid().size()
                                + " / 尾 "
                                + fin.tail().size()
                                + " 行"
                                + (fin.scanCapped() ? "（已达扫行上限）" : "")
                                + "。");
            }
        }
        return new ParseOutcome(sections, warnings);
    }

    private static String formatRow(Row row, DataFormatter fmt, int maxCell) {
        if (row == null) {
            return "";
        }
        short last = row.getLastCellNum();
        if (last <= 0) {
            return "";
        }
        java.util.List<String> cells = new java.util.ArrayList<>(last);
        for (int c = 0; c < last; c++) {
            Cell cell = row.getCell(c);
            String v = cell == null ? "" : fmt.formatCellValue(cell);
            v = v == null ? "" : v.trim();
            if (v.length() > maxCell) {
                v = v.substring(0, maxCell) + "…";
            }
            cells.add(v);
        }
        while (!cells.isEmpty() && cells.get(cells.size() - 1).isEmpty()) {
            cells.remove(cells.size() - 1);
        }
        if (cells.isEmpty() || cells.stream().allMatch(String::isEmpty)) {
            return "";
        }
        return String.join("\t", cells);
    }
}
