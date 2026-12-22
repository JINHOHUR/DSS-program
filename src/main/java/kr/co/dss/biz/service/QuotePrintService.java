package kr.co.dss.biz.service;

import kr.co.dss.biz.domain.Quote;
import kr.co.dss.biz.domain.QuoteItem;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * 내자 견적서 — 회사 양식(resources/forms/dm_quote.xls)을 열어 값만 채운다.
 * 머리(D15~D24) · 품목표(29~46행: 번호 C · 품명 D · 규격 E · 수량 G · 단가 H · 합계 I)
 * · 공급가/부가세/합계(I47~I49, 양식의 수식 그대로).
 */
@Service
public class QuotePrintService {
    private static final String FORM = "forms/dm_quote.xls";
    /** 세트 견적 양식 — 「* RF System 부속케이블 …」 머리줄 + Source · Bias 블록 */
    private static final String FORM_SET = "forms/dm_quote_set.xls";
    /** 0부터 센 행 번호 */
    private static final int R_DATE = 14, R_NO = 15, R_CUST = 16, R_TITLE = 17, R_AMOUNT = 18,
            R_VALID = 19, R_DUE = 20, R_PAY = 21, R_SPECIAL = 23;
    private static final int C_VAL = 3;                                   // D 열
    private static final int R_ITEM = 28, R_ITEM_LAST = 45;               // 29행 ~ 46행
    private static final int R_HEAD_SAMPLE = 25, R_ITEM_SAMPLE = 29;      // 서식 본보기 줄
    private static final int C_NO = 2, C_NAME = 3, C_SPEC = 4, C_QTY = 6, C_PRICE = 7, C_SUM = 8;

    public record Result(byte[] bytes, List<String> warnings) {}

    public Result build(Quote q) throws IOException {
        return q.isSetForm() ? buildSet(q) : buildNormal(q);
    }

    // ---------------------------------------------------------------- 세트 견적
    /** 세트 양식 — 머리(C12~C21) · 전체 머리줄(C23) · 블록(27행부터) · 공급가/부가세/합계(H51~H53) */
    private static final int S_DATE = 11, S_NO = 12, S_CUST = 13, S_TITLE = 14, S_AMOUNT = 15,
            S_VALID = 16, S_DUE = 17, S_PAY = 18, S_SPECIAL = 20;
    private static final int S_C_VAL = 2;                                  // C 열
    private static final int S_HEADLINE = 22;                              // 23행 전체 머리줄
    private static final int S_ITEM = 26, S_ITEM_LAST = 45;                // 27행 ~ 46행
    private static final int S_SET_SAMPLE = 26, S_ROW_SAMPLE = 27;         // 서식 본보기 (세트 머리 · 품목)
    private static final int S_NO_C = 1, S_NAME = 2, S_SPEC = 3, S_UNIT = 4, S_QTY = 5, S_PRICE = 6, S_SUM = 7;
    private static final int S_SUPPLY = 50, S_VAT = 51, S_TOTAL = 52;      // 51 · 52 · 53행

    private Result buildSet(Quote q) throws IOException {
        List<String> warn = new ArrayList<>();
        try (InputStream in = new ClassPathResource(FORM_SET).getInputStream(); HSSFWorkbook wb = new HSSFWorkbook(in)) {
            Sheet sh = wb.getSheetAt(0);

            Cell date = cell(sh, S_DATE, S_C_VAL);
            clear(date);
            if (q.getIssueDate() != null) {
                date.setCellValue(q.getIssueDate());
                CellStyle ds = wb.createCellStyle();
                ds.cloneStyleFrom(date.getCellStyle());
                ds.setDataFormat(wb.createDataFormat().getFormat("yyyy\"년\" m\"월\" d\"일\""));
                date.setCellStyle(ds);
            }
            text(sh, S_NO, S_C_VAL, q.getQuoteNo());
            text(sh, S_CUST, S_C_VAL, q.getCustomer());
            text(sh, S_TITLE, S_C_VAL, q.getTitle());
            text(sh, S_VALID, S_C_VAL, q.getValidTerm());
            text(sh, S_DUE, S_C_VAL, q.getDueTerm());
            text(sh, S_PAY, S_C_VAL, q.getPayTerms());
            text(sh, S_SPECIAL, S_C_VAL, q.getSpecialNote());

            CellStyle[] setSt = styles(sh, S_SET_SAMPLE, S_SUM), rowSt = styles(sh, S_ROW_SAMPLE, S_SUM);
            for (int i = sh.getNumMergedRegions() - 1; i >= 0; i--) {
                CellRangeAddress m = sh.getMergedRegion(i);
                if (m.getFirstRow() >= S_ITEM && m.getLastRow() <= S_ITEM_LAST) sh.removeMergedRegion(i);
            }
            // 전체 머리줄 (23행) — 「* RF System 부속케이블 30kW(Source)+20kW(Bias) 3세트」
            String head = q.getSetTitle();
            if (head != null && !head.isBlank()) text(sh, S_HEADLINE, S_NAME, head.startsWith("*") ? head : "* " + head);
            else clear(cell(sh, S_HEADLINE, S_NAME));
            // 24 · 25행(양식의 본보기 줄)과 품목 영역을 비운다
            for (int r = S_HEADLINE + 1; r <= S_ITEM_LAST; r++)
                for (int c = S_NO_C; c <= S_SUM; c++) { Cell x = cell(sh, r, c); clear(x); x.setCellStyle(rowSt[c]); }

            java.math.BigDecimal supply = java.math.BigDecimal.ZERO;
            int r = S_ITEM, n = 0;
            for (QuoteItem h : q.getItems()) {
                if (!h.isSet()) continue;
                if (r > S_ITEM_LAST) { warn.add("양식 줄이 모자라 일부 블록이 빠졌습니다."); break; }
                n++;
                java.math.BigDecimal unit = q.blockUnit(h);                       // 세트 1개 값
                java.math.BigDecimal sets = h.getQtyNum() == null ? q.sets() : h.getQtyNum();
                java.math.BigDecimal amt = unit.multiply(sets);
                supply = supply.add(amt);
                for (int c = S_NO_C; c <= S_SUM; c++) cell(sh, r, c).setCellStyle(setSt[c]);
                text(sh, r, S_NO_C, h.getNoText() == null ? n + "." : h.getNoText());
                multi(wb, sh, r, S_NAME, h.getName());
                text(sh, r, S_UNIT, h.getQtyUnit() == null ? "sets" : h.getQtyUnit());
                num(sh, r, S_QTY, sets);
                num(sh, r, S_PRICE, unit);
                num(sh, r, S_SUM, amt);
                r++;
                int k = 0;
                for (QuoteItem it : q.blockItems(h)) {
                    if (r > S_ITEM_LAST) break;
                    k++;
                    for (int c = S_NO_C; c <= S_SUM; c++) cell(sh, r, c).setCellStyle(rowSt[c]);
                    text(sh, r, S_NO_C, it.getNoText() == null ? k + ")" : it.getNoText());
                    multi(wb, sh, r, S_NAME, it.getName());
                    text(sh, r, S_SPEC, it.getSpec());
                    text(sh, r, S_UNIT, it.getQtyUnit() == null ? "ea" : it.getQtyUnit());
                    if (it.getQtyNum() != null) num(sh, r, S_QTY, it.getQtyNum());
                    if (it.getPriceText() != null && !it.getPriceText().isBlank())
                        text(sh, r, S_PRICE, it.getPriceText());
                    else num(sh, r, S_PRICE, it.getUnitPrice());
                    r++;
                }
                if (r <= S_ITEM_LAST) r++;                                        // 블록 사이 빈 줄
            }
            // 공급가 · 부가세 · 합계 (양식의 수식 대신 값으로 — 블록 위치가 달라져도 맞게)
            java.math.BigDecimal vat = supply.multiply(new java.math.BigDecimal("0.1"))
                    .setScale(0, java.math.RoundingMode.HALF_UP);
            num(sh, S_SUPPLY, S_SUM, supply);
            num(sh, S_VAT, S_SUM, vat);
            num(sh, S_TOTAL, S_SUM, supply.add(vat));
            num(sh, S_AMOUNT, S_C_VAL, supply);                                   // 머리의 금액 칸
            if (n == 0) warn.add("세트 블록(구분을 '세트'로 둔 줄)이 없습니다 — Source · Bias 머리줄을 넣어 주세요.");

            wb.setForceFormulaRecalculation(true);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            wb.write(out);
            return new Result(out.toByteArray(), warn);
        }
    }

    private static CellStyle[] styles(Sheet sh, int r, int last) {
        CellStyle[] st = new CellStyle[last + 1];
        for (int c = 0; c <= last; c++) st[c] = cell(sh, r, c).getCellStyle();
        return st;
    }

    // ---------------------------------------------------------------- 일반 견적
    private Result buildNormal(Quote q) throws IOException {
        List<String> warn = new ArrayList<>();
        try (InputStream in = new ClassPathResource(FORM).getInputStream(); HSSFWorkbook wb = new HSSFWorkbook(in)) {
            Sheet sh = wb.getSheetAt(0);

            // ---- 머리
            Cell date = cell(sh, R_DATE, C_VAL);
            clear(date);
            if (q.getIssueDate() != null) {
                date.setCellValue(q.getIssueDate());
                CellStyle ds = wb.createCellStyle();
                ds.cloneStyleFrom(date.getCellStyle());
                ds.setDataFormat(wb.createDataFormat().getFormat("yyyy\"년\" m\"월\" d\"일\""));
                date.setCellStyle(ds);
            }
            text(sh, R_NO, C_VAL, q.getQuoteNo());
            text(sh, R_CUST, C_VAL, q.getCustomer());
            text(sh, R_TITLE, C_VAL, q.getTitle());
            text(sh, R_VALID, C_VAL, q.getValidTerm());
            text(sh, R_DUE, C_VAL, q.getDueTerm());
            text(sh, R_PAY, C_VAL, q.getPayTerms());
            text(sh, R_SPECIAL, C_VAL, q.getSpecialNote());
            // 금액 칸은 양식의 수식(=I47) 을 그대로 둔다

            // ---- 품목표: 양식의 본보기 값을 지우고 다시 쓴다
            CellStyle[] setSt = styles(sh, R_HEAD_SAMPLE), itemSt = styles(sh, R_ITEM_SAMPLE);
            for (int i = sh.getNumMergedRegions() - 1; i >= 0; i--) {
                CellRangeAddress m = sh.getMergedRegion(i);
                if (m.getFirstRow() >= R_HEAD_SAMPLE && m.getLastRow() <= R_ITEM_LAST) sh.removeMergedRegion(i);
            }
            for (int r = R_HEAD_SAMPLE; r <= R_ITEM_LAST; r++)
                for (int c = C_NO; c <= C_SUM; c++) { Cell x = cell(sh, r, c); clear(x); x.setCellStyle(itemSt[c]); }
            // 양식의 29행은 1.5pt 로 눌려 있어 첫 품목이 찌그러진다 — 30행과 같은 줄 높이로 맞춘다
            short h = row(sh, R_ITEM_SAMPLE).getHeight();
            row(sh, R_ITEM).setHeight(h);

            List<QuoteItem> items = q.getItems();
            int room = R_ITEM_LAST - R_ITEM + 1;
            if (items.size() > room) warn.add("양식 칸(" + room + "줄)이 모자라 품목 일부가 빠졌습니다 — 줄을 줄이거나 나눠서 견적하세요.");

            int r = R_ITEM;
            for (QuoteItem it : items) {
                if (r > R_ITEM_LAST) break;
                CellStyle[] st = it.isSet() ? setSt : itemSt;
                for (int c = C_NO; c <= C_SUM; c++) cell(sh, r, c).setCellStyle(st[c]);
                text(sh, r, C_NO, it.getNoText());
                multi(wb, sh, r, C_NAME, it.getName());
                text(sh, r, C_SPEC, it.getSpec());
                if (it.getQtyNum() != null) num(sh, r, C_QTY, it.getQtyNum());
                else text(sh, r, C_QTY, it.getQtyUnit());
                if (it.getPriceText() != null && !it.getPriceText().isBlank()) text(sh, r, C_PRICE, it.getPriceText());
                else num(sh, r, C_PRICE, it.getUnitPrice());
                if (!it.isNote()) num(sh, r, C_SUM, it.lineAmount());
                r++;
            }

            wb.setForceFormulaRecalculation(true);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            wb.write(out);
            return new Result(out.toByteArray(), warn);
        }
    }

    private static CellStyle[] styles(Sheet sh, int r) {
        CellStyle[] st = new CellStyle[C_SUM + 1];
        for (int c = 0; c <= C_SUM; c++) st[c] = cell(sh, r, c).getCellStyle();
        return st;
    }

    /**
     * 품명 칸에 <b>여러 줄</b>로 적는다 — 줄 수만큼 줄 높이를 늘리고 「줄 바꿈」 서식을 준다.
     * 한 줄이면 평소와 같다.
     */
    private static void multi(Workbook wb, Sheet sh, int r, int c, String v) {
        String t = v == null ? "" : v.replace("\r\n", "\n").replace("\r", "\n").trim();
        if (t.isEmpty()) { text(sh, r, c, null); return; }
        int lines = t.split("\n", -1).length;
        if (lines <= 1) { text(sh, r, c, t); return; }
        Cell x = cell(sh, r, c);
        CellStyle cs = wb.createCellStyle();
        cs.cloneStyleFrom(x.getCellStyle());
        cs.setWrapText(true);
        cs.setVerticalAlignment(VerticalAlignment.CENTER);
        x.setCellStyle(cs);
        clear(x);
        x.setCellValue(t);
        Row row = row(sh, r);
        int base = Math.max(row.getHeight(), 255);
        row.setHeight((short) Math.min(base + (lines - 1) * 290, 4000));   // 늘어난 줄만큼만 키운다
    }

    private static void clear(Cell c) { c.setBlank(); }

    private static void text(Sheet sh, int r, int c, String v) {
        Cell x = cell(sh, r, c);
        clear(x);
        if (v != null && !v.isBlank()) x.setCellValue(v);
    }

    private static void num(Sheet sh, int r, int c, java.math.BigDecimal v) {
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
}
