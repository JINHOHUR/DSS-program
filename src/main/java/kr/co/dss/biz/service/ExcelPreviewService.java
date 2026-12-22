package kr.co.dss.biz.service;

import org.apache.poi.hssf.usermodel.HSSFClientAnchor;
import org.apache.poi.hssf.usermodel.HSSFPicture;
import org.apache.poi.hssf.usermodel.HSSFPictureData;
import org.apache.poi.hssf.usermodel.HSSFShape;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 엑셀(.xls) 을 화면에서 그대로 보여 주기 — 「엑셀 미리보기」.
 * <p>만든 견적서 · 발주서를 열어 칸 크기 · 선 · 글꼴 · 병합 · 그림(로고)까지 웹 화면에 다시 그린다.
 * 엑셀을 열지 않고도 내려받기 전에 눈으로 확인할 수 있다.
 */
@Service
public class ExcelPreviewService {

    /** 엑셀 칸 너비 1 글자 = 화면 7px 로 본다 */
    private static final double COL_PX = 7.0 / 256.0;
    /** 1pt = 1.333px */
    private static final double PT_PX = 96.0 / 72.0;

    /** 엑셀 바이트 → 화면에 넣을 HTML 토막 */
    public String html(byte[] xls) {
        try (HSSFWorkbook wb = new HSSFWorkbook(new ByteArrayInputStream(xls))) {
            return sheet(wb, wb.getSheetAt(0));
        } catch (Exception e) {
            return "<p class=\"muted\">미리보기를 만들지 못했습니다 — " + esc(String.valueOf(e.getMessage()))
                    + "<br>[엑셀로 내려받기] 로 파일을 받아서 열어 보세요.</p>";
        }
    }

    // ---- 한 장 그리기 ----------------------------------------------------------
    private String sheet(HSSFWorkbook wb, Sheet sh) {
        int lastRow = sh.getLastRowNum();
        int lastCol = 0;
        for (int r = 0; r <= lastRow; r++) {
            Row row = sh.getRow(r);
            if (row != null) lastCol = Math.max(lastCol, row.getLastCellNum());
        }
        if (lastCol <= 0) return "<p class=\"muted\">내용이 없습니다.</p>";

        // 병합된 칸 — 왼쪽 위 칸만 그리고 나머지는 건너뛴다
        Map<Long, CellRangeAddress> head = new HashMap<>();
        boolean[][] skip = new boolean[lastRow + 2][lastCol + 2];
        for (int i = 0; i < sh.getNumMergedRegions(); i++) {
            CellRangeAddress a = sh.getMergedRegion(i);
            head.put(key(a.getFirstRow(), a.getFirstColumn()), a);
            for (int r = a.getFirstRow(); r <= a.getLastRow() && r <= lastRow; r++)
                for (int c = a.getFirstColumn(); c <= a.getLastColumn() && c <= lastCol; c++)
                    if (r != a.getFirstRow() || c != a.getFirstColumn()) skip[r][c] = true;
        }

        double[] colPx = new double[lastCol + 1];
        for (int c = 0; c <= lastCol; c++) colPx[c] = sh.isColumnHidden(c) ? 0 : sh.getColumnWidth(c) * COL_PX;

        DataFormatter fmt = new DataFormatter(Locale.KOREA);
        FormulaEvaluator ev = null;
        try { ev = wb.getCreationHelper().createFormulaEvaluator(); } catch (Exception ignore) { }

        double totalW = 0;
        for (double w : colPx) totalW += w;

        StringBuilder sb = new StringBuilder(1 << 16);
        sb.append("<div class=\"xlspage\" style=\"width:").append(px(totalW + 2)).append("px\">");
        sb.append("<table class=\"xlsgrid\" style=\"width:").append(px(totalW)).append("px\"><colgroup>");
        for (int c = 0; c <= lastCol; c++)
            sb.append("<col style=\"width:").append(px(colPx[c])).append("px\">");
        sb.append("</colgroup><tbody>");

        double[] rowPx = new double[lastRow + 1];
        for (int r = 0; r <= lastRow; r++) {
            Row row = sh.getRow(r);
            double h = row == null ? sh.getDefaultRowHeightInPoints() * PT_PX
                    : (row.getZeroHeight() ? 0 : row.getHeightInPoints() * PT_PX);
            rowPx[r] = h;
            sb.append("<tr style=\"height:").append(px(h)).append("px\">");
            for (int c = 0; c <= lastCol; c++) {
                if (skip[r][c]) continue;
                CellRangeAddress a = head.get(key(r, c));
                Cell cell = row == null ? null : row.getCell(c);
                sb.append("<td");
                if (a != null) {
                    int rs = Math.min(a.getLastRow(), lastRow) - a.getFirstRow() + 1;
                    int cs = Math.min(a.getLastColumn(), lastCol) - a.getFirstColumn() + 1;
                    if (rs > 1) sb.append(" rowspan=\"").append(rs).append("\"");
                    if (cs > 1) sb.append(" colspan=\"").append(cs).append("\"");
                }
                String st = style(wb, cell);
                if (!st.isEmpty()) sb.append(" style=\"").append(st).append("\"");
                sb.append(">").append(text(cell, fmt, ev)).append("</td>");
            }
            sb.append("</tr>");
        }
        sb.append("</tbody></table>");
        sb.append(pictures(wb, sh, colPx, rowPx));
        sb.append("</div>");
        return sb.toString();
    }

    private static long key(int r, int c) { return (long) r << 20 | c; }
    private static String px(double v) { return String.valueOf(Math.round(v * 10) / 10.0); }

    // ---- 칸 값 ----------------------------------------------------------------
    private String text(Cell cell, DataFormatter fmt, FormulaEvaluator ev) {
        if (cell == null) return "";
        String d = korDate(cell);
        if (d != null) return esc(d);
        String s;
        try {
            s = cell.getCellType() == CellType.FORMULA && ev != null ? fmt.formatCellValue(cell, ev)
                    : fmt.formatCellValue(cell);
        } catch (Exception e) { s = ""; }
        if (s == null || s.isBlank()) return "";
        return esc(s).replace("\n", "<br>");
    }

    /**
     * 「2026년 11월 20일」 처럼 한글이 섞인 날짜 서식 지키기.
     * <p>POI 는 <code>yyyy"년" m"월" d"일"</code> 같이 한글이 들어간 서식을 날짜로 보지 않아
     * 날짜가 숫자(46346)로 나온다. 그래서 서식을 직접 읽어 날짜로 적는다.
     * 날짜 서식이 아니면 null 을 돌려 준다 (그때는 POI 가 알아서 한다).
     */
    private static String korDate(Cell cell) {
        try {
            if (cell.getCellType() != CellType.NUMERIC) return null;
            if (DateUtil.isCellDateFormatted(cell)) return null;              // POI 가 할 수 있는 건 맡긴다
            if (!DateUtil.isValidExcelDate(cell.getNumericCellValue())) return null;
            String f = cell.getCellStyle().getDataFormatString();
            if (f == null || f.isBlank()) return null;
            java.time.LocalDateTime t = cell.getLocalDateTimeCellValue();
            if (t == null) return null;

            StringBuilder out = new StringBuilder();
            boolean sawDate = false, afterHour = false;
            int i = 0;
            while (i < f.length()) {
                char c = f.charAt(i);
                if (c == '"') {                                              // "년" 처럼 따온 글자는 그대로
                    int e = f.indexOf('"', i + 1);
                    if (e < 0) e = f.length();
                    out.append(f, i + 1, e);
                    i = e + 1;
                    continue;
                }
                if (c == '\\') { if (i + 1 < f.length()) out.append(f.charAt(i + 1)); i += 2; continue; }
                if (c == '[') { int e = f.indexOf(']', i); i = e < 0 ? f.length() : e + 1; continue; }
                if (c == ';') break;                                         // 양수 서식만 쓴다
                char lc = Character.toLowerCase(c);
                if (lc == 'y' || lc == 'm' || lc == 'd' || lc == 'h' || lc == 's') {
                    int n = 0;
                    while (i + n < f.length() && Character.toLowerCase(f.charAt(i + n)) == lc) n++;
                    switch (lc) {
                        case 'y' -> { out.append(n <= 2 ? two(t.getYear() % 100) : String.valueOf(t.getYear())); sawDate = true; }
                        case 'd' -> { out.append(n >= 2 ? two(t.getDayOfMonth()) : String.valueOf(t.getDayOfMonth())); sawDate = true; }
                        case 'h' -> { out.append(n >= 2 ? two(t.getHour()) : String.valueOf(t.getHour())); afterHour = true; }
                        case 's' -> out.append(n >= 2 ? two(t.getSecond()) : String.valueOf(t.getSecond()));
                        case 'm' -> {
                            if (afterHour) out.append(n >= 2 ? two(t.getMinute()) : String.valueOf(t.getMinute()));
                            else { out.append(n >= 2 ? two(t.getMonthValue()) : String.valueOf(t.getMonthValue())); sawDate = true; }
                        }
                        default -> { }
                    }
                    if (lc != 'h') afterHour = false;
                    i += n;
                    continue;
                }
                out.append(c);
                i++;
            }
            return sawDate ? out.toString().trim() : null;
        } catch (Exception e) { return null; }
    }

    private static String two(int v) { return v < 10 ? "0" + v : String.valueOf(v); }

    // ---- 칸 모양 (글꼴 · 선 · 색 · 줄맞춤) ---------------------------------------
    private String style(HSSFWorkbook wb, Cell cell) {
        if (cell == null) return "";
        CellStyle cs = cell.getCellStyle();
        if (cs == null) return "";
        StringBuilder s = new StringBuilder();

        Font f = wb.getFontAt(cs.getFontIndex());
        if (f != null) {
            s.append("font-size:").append(Math.max(7, f.getFontHeightInPoints())).append("pt;");
            if (f.getBold()) s.append("font-weight:700;");
            if (f.getItalic()) s.append("font-style:italic;");
            if (f.getUnderline() != Font.U_NONE) s.append("text-decoration:underline;");
            String fc = color(wb, f.getColor());
            if (fc != null && !"#000000".equals(fc)) s.append("color:").append(fc).append(";");
            if (f.getFontName() != null && !f.getFontName().isBlank())
                s.append("font-family:'").append(f.getFontName().replace("'", "")).append("',sans-serif;");
        }
        if (cs.getFillPattern() == FillPatternType.SOLID_FOREGROUND) {
            String bg = color(wb, cs.getFillForegroundColor());
            if (bg != null && !"#FFFFFF".equalsIgnoreCase(bg)) s.append("background:").append(bg).append(";");
        }
        switch (cs.getAlignment()) {
            case CENTER, CENTER_SELECTION -> s.append("text-align:center;");
            case RIGHT -> s.append("text-align:right;");
            case LEFT -> s.append("text-align:left;");
            default -> { if (cell.getCellType() == CellType.NUMERIC) s.append("text-align:right;"); }
        }
        switch (cs.getVerticalAlignment()) {
            case TOP -> s.append("vertical-align:top;");
            case BOTTOM -> s.append("vertical-align:bottom;");
            default -> s.append("vertical-align:middle;");
        }
        if (cs.getWrapText()) s.append("white-space:pre-wrap;word-break:break-word;");
        else s.append("white-space:nowrap;");

        border(s, "top", cs.getBorderTop(), color(wb, cs.getTopBorderColor()));
        border(s, "bottom", cs.getBorderBottom(), color(wb, cs.getBottomBorderColor()));
        border(s, "left", cs.getBorderLeft(), color(wb, cs.getLeftBorderColor()));
        border(s, "right", cs.getBorderRight(), color(wb, cs.getRightBorderColor()));
        return s.toString();
    }

    private static void border(StringBuilder s, String side, BorderStyle b, String col) {
        if (b == null || b == BorderStyle.NONE) return;
        String c = col == null ? "#000" : col;
        String css = switch (b) {
            case DOTTED, HAIR -> "1px dotted " + c;
            case DASHED, MEDIUM_DASHED, DASH_DOT, DASH_DOT_DOT, MEDIUM_DASH_DOT, MEDIUM_DASH_DOT_DOT, SLANTED_DASH_DOT
                    -> "1px dashed " + c;
            case DOUBLE -> "3px double " + c;
            case MEDIUM -> "2px solid " + c;
            case THICK -> "3px solid " + c;
            default -> "1px solid " + c;
        };
        s.append("border-").append(side).append(":").append(css).append(";");
    }

    /** 엑셀 팔레트 번호 → #RRGGBB */
    private static String color(HSSFWorkbook wb, short idx) {
        try {
            org.apache.poi.hssf.util.HSSFColor c = wb.getCustomPalette().getColor(idx);
            if (c == null) return null;
            short[] rgb = c.getTriplet();
            if (rgb == null) return null;
            return String.format("#%02X%02X%02X", rgb[0], rgb[1], rgb[2]);
        } catch (Exception e) { return null; }
    }

    // ---- 그림 (로고 · 도장) ------------------------------------------------------
    private String pictures(HSSFWorkbook wb, Sheet sh, double[] colPx, double[] rowPx) {
        List<String> out = new ArrayList<>();
        try {
            Drawing<?> dr = sh.getDrawingPatriarch();
            if (dr == null) return "";
            List<HSSFPictureData> all = wb.getAllPictures();
            for (Object o : (Iterable<?>) dr) {
                if (!(o instanceof HSSFPicture p)) continue;
                if (!(((HSSFShape) o).getAnchor() instanceof HSSFClientAnchor an)) continue;
                int i = p.getPictureIndex() - 1;
                if (i < 0 || i >= all.size()) continue;
                HSSFPictureData d = all.get(i);
                double left = at(colPx, an.getCol1()) + part(colPx, an.getCol1(), an.getDx1() / 1024.0);
                double top = at(rowPx, an.getRow1()) + part(rowPx, an.getRow1(), an.getDy1() / 256.0);
                double right = at(colPx, an.getCol2()) + part(colPx, an.getCol2(), an.getDx2() / 1024.0);
                double bottom = at(rowPx, an.getRow2()) + part(rowPx, an.getRow2(), an.getDy2() / 256.0);
                double w = Math.max(1, right - left), h = Math.max(1, bottom - top);
                out.add("<img class=\"xlspic\" style=\"left:" + px(left) + "px;top:" + px(top)
                        + "px;width:" + px(w) + "px;height:" + px(h) + "px\" src=\"data:"
                        + d.getMimeType() + ";base64," + Base64.getEncoder().encodeToString(d.getData()) + "\" alt=\"\">");
            }
        } catch (Exception ignore) { return ""; }
        return String.join("", out);
    }

    private static double at(double[] sizes, int upto) {
        double v = 0;
        for (int i = 0; i < upto && i < sizes.length; i++) v += sizes[i];
        return v;
    }
    private static double part(double[] sizes, int idx, double ratio) {
        return idx >= 0 && idx < sizes.length ? sizes[idx] * ratio : 0;
    }

    private static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
