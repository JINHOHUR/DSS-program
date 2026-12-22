package kr.co.dss.biz.service;

import kr.co.dss.biz.domain.DomOrder;
import kr.co.dss.biz.domain.DomOrderItem;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 국내 발주서 — 회사 양식(resources/forms/dom_po.xls = NAS 「DSS 2026 PO-0911 … .xls」)을 열어 값만 채운다.
 * 머리(C12~C22) · 품목표(25행부터: 번호 B · 품명 C:D · 규격 E · 수량 F · 단가 G · 합계 H)
 * · 품목 아래 "- " 사양 줄 · 공급가/부가세/합계(H44~H46).
 */
@Service
public class DomOrderPrintService {
    private static final String FORM = "forms/dom_po.xls";
    /** 0부터 센 행 번호 */
    private static final int R_DATE = 11, R_NO = 12, R_PIC = 13, R_VENDOR = 14, R_TEL = 15, R_TITLE = 16,
            R_AMOUNT = 17, R_DUE = 18, R_SHIP = 19, R_PAY = 20, R_SPECIAL = 21;
    private static final int C_VAL = 2, C_VAL2 = 3;                          // C · D
    private static final int R_ITEM = 24, R_ITEM_LAST = 42;                  // 25행 ~ 43행
    private static final int R_SPEC_TPL = 26, R_BLANK_TPL = 35;              // 양식의 사양 줄 · 빈 줄 (서식 본보기)
    private static final int C_NO = 1, C_PRODUCT = 2, C_SPEC = 4, C_QTY = 5, C_PRICE = 6, C_SUM = 7;
    private static final int R_SUPPLY = 43, R_VAT = 44, R_TOTAL = 45, C_TOT = 7;  // H44 · H45 · H46
    // 결재란 — 48행이 제목(결 재 · 담당 · 대리 · 부장 · 사장), 49~51행이 서명 · 도장 자리 (A~F열).
    // 지금은 발주서에 넣지 않고 지운다 (clearApproval).
    private static final int R_AP_TITLE = 47, R_AP_LAST = 50;
    private static final int C_AP_FROM = 1, C_AP_TO = 4;
    /** 결재란 제목 — [결재 권한] 화면의 직책 선택지로도 쓴다 */
    public static final List<String> AP_TITLES = List.of("담당", "대리", "부장", "사장");

    private final ApproverService approvers;

    public DomOrderPrintService(ApproverService approvers) { this.approvers = approvers; }

    public record Result(byte[] bytes, List<String> warnings) {}

    public Result build(DomOrder o) throws IOException {
        List<String> warn = new ArrayList<>();
        try (InputStream in = new ClassPathResource(FORM).getInputStream(); HSSFWorkbook wb = new HSSFWorkbook(in)) {
            Sheet sh = wb.getSheetAt(0);

            // ---- 머리
            Cell date = cell(sh, R_DATE, C_VAL);
            clear(date);
            if (o.getOrderDate() != null) {
                date.setCellValue(o.getOrderDate());
                // 날짜 서식을 분명히 준다 — 서식이 없으면 엑셀에도 미리보기에도 숫자(46287)로 보인다
                CellStyle ds = wb.createCellStyle();
                ds.cloneStyleFrom(date.getCellStyle());
                ds.setDataFormat(wb.createDataFormat().getFormat("yyyy\"년\" m\"월\" d\"일\""));
                date.setCellStyle(ds);
            }
            text(sh, R_NO, C_VAL, o.getOrderNo());
            text(sh, R_PIC, C_VAL, o.getOrderer());
            text(sh, R_VENDOR, C_VAL, o.getVendorName());
            text(sh, R_TEL, C_VAL, "Tel : " + nz(o.getVendorTel()));
            text(sh, R_TEL, C_VAL2, "Fax : " + nz(o.getVendorFax()));
            text(sh, R_TITLE, C_VAL, o.titleText());
            BigDecimal supply = o.total();
            num(sh, R_AMOUNT, C_VAL, supply);
            text(sh, R_DUE, C_VAL, o.getNeedDate() == null ? "" :
                    (o.getNeedDate().getYear() % 100) + "년" + o.getNeedDate().getMonthValue() + "월" + o.getNeedDate().getDayOfMonth() + "일");
            text(sh, R_SHIP, C_VAL, o.getShipMethod());
            text(sh, R_PAY, C_VAL, o.getPayTerms());
            text(sh, R_SPECIAL, C_VAL, o.getSpecialNote());

            // ---- 품목표 + 사양 줄: 양식의 견본 값을 모두 지우고 다시 쓴다
            CellStyle[] itemSt = styles(sh, R_ITEM), specSt = styles(sh, R_SPEC_TPL), blankSt = styles(sh, R_BLANK_TPL);
            // 줄 높이 — 양식의 26행은 품목과 사양 사이 얇은 띄움 줄이라 두 번째 품목이 거기 오면 글자가 잘린다
            short hItem = row(sh, R_ITEM).getHeight(), hGap = row(sh, R_ITEM + 1).getHeight(),
                  hSpec = row(sh, R_SPEC_TPL).getHeight(), hBlank = row(sh, R_BLANK_TPL).getHeight();
            for (int r = R_ITEM; r <= R_ITEM_LAST; r++) row(sh, r).setHeight(hBlank);
            for (int i = sh.getNumMergedRegions() - 1; i >= 0; i--) {
                CellRangeAddress m = sh.getMergedRegion(i);
                if (m.getFirstRow() >= R_ITEM && m.getLastRow() <= R_ITEM_LAST) sh.removeMergedRegion(i);
            }
            for (int r = R_ITEM; r <= R_ITEM_LAST; r++)
                for (int c = C_NO; c <= C_SUM; c++) { Cell x = cell(sh, r, c); clear(x); x.setCellStyle(blankSt[c]); }

            List<DomOrderItem> items = o.getItems();
            List<String> specs = new ArrayList<>();
            // 세트 발주는 상세 사양 줄을 넣지 않는다 (화면에서도 뺐다)
            if (!o.isSetForm() && o.getSpecNote() != null)
                for (String line : o.getSpecNote().split("\\r?\\n")) if (!line.isBlank()) specs.add(line.trim().replaceFirst("^-\\s*", ""));
            int room = R_ITEM_LAST - R_ITEM + 1;
            int need = items.size() + (o.isSetForm() ? 1 + o.setHeads().size() : 0)
                    + (specs.isEmpty() ? 0 : 1 + specs.size());
            if (need > room) warn.add("양식 칸(" + room + "줄)이 모자라 품목·사양 일부가 빠졌습니다. 사양을 줄이거나 나눠서 발주하세요.");

            int r = o.isSetForm() ? writeSet(wb, sh, o, itemSt, hItem) : writeNormal(wb, sh, items, itemSt, hItem);
            if (!specs.isEmpty() && r <= R_ITEM_LAST) row(sh, r++).setHeight(hGap);   // 품목과 사양 사이 한 줄 띄움 (양식과 같게)
            for (String s : specs) {
                if (r > R_ITEM_LAST) break;
                for (int c = C_NO; c <= C_SUM; c++) cell(sh, r, c).setCellStyle(specSt[c]);
                row(sh, r).setHeight(hSpec);
                text(sh, r, C_NO, "-");
                text(sh, r, C_PRODUCT, s);
                r++;
            }

            // 품목표 마지막 줄 아래의 굵은 선 (공급가 위 선) — 칸을 비우면서 지워지므로 다시 그린다
            bottomLine(wb, sh, R_ITEM_LAST);

            // ---- 합계 (VAT 10%)
            BigDecimal vat = supply.multiply(BigDecimal.valueOf(0.1)).setScale(0, RoundingMode.HALF_UP);
            num(sh, R_SUPPLY, C_TOT, supply);
            num(sh, R_VAT, C_TOT, vat);
            num(sh, R_TOTAL, C_TOT, supply.add(vat));

            // ---- 결재란은 넣지 않는다 (양식에 그려진 칸을 지운다). 결재 기록은 프로그램 안에만 남는다
            clearApproval(wb, sh);

            wb.setForceFormulaRecalculation(true);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            wb.write(out);
            return new Result(out.toByteArray(), warn);
        }
    }

    /** 일반 발주 — 품목을 번호 순서대로 적는다 (제품명은 여러 줄 가능) */
    private static int writeNormal(Workbook wb, Sheet sh, List<DomOrderItem> items, CellStyle[] itemSt, short hItem) {
        int r = R_ITEM;
        for (int i = 0; i < items.size() && r <= R_ITEM_LAST; i++, r++) {
            DomOrderItem it = items.get(i);
            line(sh, r, itemSt, hItem);
            text(sh, r, C_NO, (i + 1) + ".");
            multi(wb, sh, r, it.getProduct(), itemSt, hItem);
            text(sh, r, C_SPEC, it.getSpec());
            qty(sh, r, it);
            num(sh, r, C_PRICE, it.getUnitPrice());
            num(sh, r, C_SUM, it.getAmount());
        }
        return r;
    }

    /**
     * 세트 발주 —
     *  · <b>세트 머리줄</b>(* RF System ...): 수량(3 sets) · 단가(블록 단가를 모두 더한 1세트 값) · 합계(단가 x 세트 수)
     *  · <b>블록 머리줄</b>(1. *Source ...): 번호 · 이름 · 단가(그 블록 품목 단가의 합) — <b>합계는 비운다</b>
     *  · <b>품목줄</b>: 1) · 품명(여러 줄 가능) · 규격 · 1 ea · 단가
     */
    private static int writeSet(Workbook wb, Sheet sh, DomOrder o, CellStyle[] itemSt, short hItem) {
        int r = R_ITEM;
        // 세트 머리줄 — 수량 · 단가 · 합계는 여기에만 적는다
        if (r <= R_ITEM_LAST) {
            String head = o.getSetTitle() != null && !o.getSetTitle().isBlank() ? o.getSetTitle() : o.titleText();
            line(sh, r, itemSt, hItem);
            if (head != null && !head.isBlank())
                text(sh, r, C_PRODUCT, "*" + head.replaceFirst("^\\*\\s*", ""));
            BigDecimal sets = o.sets(), unit = o.setUnit();
            text(sh, r, C_QTY, plain(sets) + " sets");
            num(sh, r, C_PRICE, unit);
            num(sh, r, C_SUM, unit.multiply(sets));
            r++;
        }
        for (DomOrderItem head : o.setHeads()) {
            if (r > R_ITEM_LAST) break;
            line(sh, r, itemSt, hItem);
            text(sh, r, C_NO, head.getNoText());
            multi(wb, sh, r, head.getProduct(), itemSt, hItem);
            num(sh, r, C_PRICE, o.blockUnit(head));                           // 블록은 단가만 (합계는 비운다)
            r++;
            for (DomOrderItem it : o.blockItems(head)) {
                if (r > R_ITEM_LAST) break;
                line(sh, r, itemSt, hItem);
                text(sh, r, C_NO, it.getNoText());
                multi(wb, sh, r, it.getProduct(), itemSt, hItem);              // 제품명은 여러 줄 가능
                text(sh, r, C_SPEC, it.getSpec());
                qty(sh, r, it);
                num(sh, r, C_PRICE, it.getUnitPrice());
                r++;
            }
            if (r <= R_ITEM_LAST) r++;                                        // 블록 사이 한 줄 띄움
        }
        return r;
    }

    /**
     * 품명 칸에 <b>여러 줄</b>로 적는다 — 줄 수만큼 줄 높이를 늘리고 「줄 바꿈」 서식을 준다.
     * 한 줄이면 평소와 같다.
     */
    private static void multi(Workbook wb, Sheet sh, int r, String v, CellStyle[] itemSt, short hItem) {
        String t = v == null ? "" : v.replace("\r\n", "\n").replace("\r", "\n").trim();
        if (t.isEmpty()) { text(sh, r, C_PRODUCT, null); return; }
        int lines = t.split("\n", -1).length;
        if (lines <= 1) { text(sh, r, C_PRODUCT, t); return; }
        Cell x = cell(sh, r, C_PRODUCT);
        CellStyle cs = wb.createCellStyle();
        cs.cloneStyleFrom(itemSt[C_PRODUCT]);
        cs.setWrapText(true);
        cs.setVerticalAlignment(VerticalAlignment.CENTER);
        x.setCellStyle(cs);
        clear(x);
        x.setCellValue(t);
        row(sh, r).setHeight((short) Math.min(hItem + (lines - 1) * 290, 4000));   // 늘어난 줄만큼만 키운다
    }

    /** 품목 한 줄의 서식 · 줄 높이 · 품명 칸 병합 */
    private static void line(Sheet sh, int r, CellStyle[] itemSt, short hItem) {
        for (int c = C_NO; c <= C_SUM; c++) cell(sh, r, c).setCellStyle(itemSt[c]);
        row(sh, r).setHeight(hItem);
        sh.addMergedRegion(new CellRangeAddress(r, r, C_PRODUCT, C_PRODUCT + 1));
    }

    private static void qty(Sheet sh, int r, DomOrderItem it) {
        if (it.getQtyNum() != null && (it.getQtyUnit() == null || it.getQtyUnit().isBlank())) num(sh, r, C_QTY, it.getQtyNum());
        else text(sh, r, C_QTY, it.qtyText());
    }

    private static String plain(BigDecimal v) { return v == null ? "" : v.stripTrailingZeros().toPlainString(); }

    /**
     * 양식 아래쪽 <b>결재란</b>(48~51행 A~F열: 결 재 · 담당 · 대리 · 부장 · 사장)을 지운다.
     * <p>발주서 엑셀에는 결재칸을 넣지 않는다 — 글자 · 테두리 · 병합을 모두 없애 아무것도 보이지 않게 한다.
     * 결재(승인) 기록은 프로그램 안에만 남는다.
     */
    private static void clearApproval(Workbook wb, Sheet sh) {
        for (int i = sh.getNumMergedRegions() - 1; i >= 0; i--) {
            CellRangeAddress m = sh.getMergedRegion(i);
            if (m.getFirstRow() >= R_AP_TITLE && m.getLastRow() <= R_AP_LAST) sh.removeMergedRegion(i);
        }
        CellStyle plain = wb.createCellStyle();                       // 아무 서식 없는 빈 칸
        for (int r = R_AP_TITLE; r <= R_AP_LAST; r++)
            for (int c = 0; c <= C_AP_TO + 1; c++) { Cell x = cell(sh, r, c); clear(x); x.setCellStyle(plain); }
    }

    /** 결재란에 찍을 내용 — 어느 칸(title)에 누구(name)와 언제(date) */
    public record Mark(String title, String name, String date, String role, boolean matched) {
        public String note() {
            return "결재 기록 — [" + title + "] " + name + " " + date
                    + " (발주서 엑셀에는 결재칸을 넣지 않습니다)";
        }
    }

    /** 결재자의 직책으로 결재란 칸을 고른다 — 없는 직책이면 [담당] */
    public Mark mark(DomOrder o) {
        String by = nz(o.getApprovedBy());
        kr.co.dss.biz.domain.Approver a = approvers.byUserId(by).orElse(null);
        String name = (a != null && a.getName() != null && !a.getName().isBlank()) ? a.getName().trim() : by;
        String role = a == null || a.getRoleName() == null ? "" : a.getRoleName().trim();
        boolean matched = AP_TITLES.contains(role.replace(" ", ""));
        String date = o.getApprovedAt() == null ? ""
                : o.getApprovedAt().format(java.time.format.DateTimeFormatter.ofPattern("yy-MM-dd"));
        return new Mark(matched ? role.replace(" ", "") : AP_TITLES.get(0), name, date, role, matched);
    }

    /** 한 줄의 아래 테두리를 양식과 같은 굵기로 다시 그린다 */
    private static void bottomLine(Workbook wb, Sheet sh, int r) {
        Map<Short, CellStyle> made = new HashMap<>();
        for (int c = C_NO; c <= C_SUM; c++) {
            Cell x = cell(sh, r, c);
            CellStyle base = x.getCellStyle();
            if (base.getBorderBottom() == BorderStyle.MEDIUM) continue;
            x.setCellStyle(made.computeIfAbsent(base.getIndex(), i -> {
                CellStyle cs = wb.createCellStyle();
                cs.cloneStyleFrom(base);
                cs.setBorderBottom(BorderStyle.MEDIUM);
                return cs;
            }));
        }
    }

    private static CellStyle[] styles(Sheet sh, int r) {
        CellStyle[] st = new CellStyle[C_SUM + 1];
        for (int c = 0; c <= C_SUM; c++) st[c] = cell(sh, r, c).getCellStyle();
        return st;
    }

    /** 수식이 있던 칸이면 수식째 지운다 — 수식 칸에 값을 넣으면 캐시값만 바뀌고 엑셀이 다시 계산해 버린다 */
    private static void clear(Cell c) { c.setBlank(); }

    private static void text(Sheet sh, int r, int c, String v) {
        Cell x = cell(sh, r, c);
        clear(x);
        if (v != null && !v.isBlank()) x.setCellValue(v);
    }

    private static void num(Sheet sh, int r, int c, BigDecimal v) {
        Cell x = cell(sh, r, c);
        clear(x);
        if (v != null) x.setCellValue(v.doubleValue());
    }

    private static Row row(Sheet sh, int r) {
        Row row = sh.getRow(r);
        return row == null ? sh.createRow(r) : row;
    }

    private static Cell cell(Sheet sh, int r, int c) {
        Row row = row(sh, r);
        Cell cell = row.getCell(c);
        return cell == null ? row.createCell(c) : cell;
    }

    private static String nz(String s) { return s == null ? "" : s; }
}
