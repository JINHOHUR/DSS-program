package kr.co.dss.biz.service;

import kr.co.dss.biz.domain.Approval;
import kr.co.dss.biz.domain.Deal;
import kr.co.dss.biz.domain.Delivery;
import kr.co.dss.biz.domain.Shipment;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 출하증 엑셀 — 회사 양식(resources/forms/shipment.xlsx = 바탕화면 출하증.xlsx)을 그대로 열어 값만 채운다.
 * 양식 한 장에 품목 4줄. 넘치면 시트를 복사해 다음 장으로 이어 쓴다.
 * 확인란(10행)에는 체크한 사람 이름과 날짜를 적는다.
 */
@Service
public class ShipmentPrintService {
    private static final String FORM = "forms/shipment.xlsx";
    private static final int PER_PAGE = 4, FIRST_ITEM_ROW = 3;          // 4행부터 품목 (0부터 세면 3)
    // 품목 칸: 번호 B · 인수번호 C · 품명 D · 모델 E(E:G) · L/N H · S/N I · 수량 J · 출고처 K(K:L) · 발주번호 M(M:N) · 유/무상 O
    private static final int C_NO = 1, C_RECEIPT = 2, C_PRODUCT = 3, C_MODEL = 4, C_LOT = 7, C_SERIAL = 8,
                             C_QTY = 9, C_SHIPTO = 10, C_ORDER = 12, C_CHARGE = 14;
    private static final int DATE_ROW = 1, DATE_COL = 14;               // O2
    private static final int REMARK_ROW = 7, REMARK_COL = 1;            // B8 (B8:O8)
    /** 확인란 서명 칸 (10행): 수리소 담당 D · 납품담당 I · 차장 J · 부장 L · 대표이사 N */
    private static final int SIGN_ROW = 9;
    private static final int[] SIGN_COLS = {3, 8, 9, 11, 13};

    public String fileName(Deal d, Shipment s) {
        return "출하증_" + d.getDocNo() + "_" + s.no()
                + (s.getShipDate() == null ? "" : "_" + s.getShipDate().toString().replace("-", "")) + ".xlsx";
    }

    public byte[] build(Shipment s, List<Delivery> items, List<Approval> line) throws IOException {
        try (InputStream in = new ClassPathResource(FORM).getInputStream(); XSSFWorkbook wb = new XSSFWorkbook(in)) {
            int pages = Math.max(1, (items.size() + PER_PAGE - 1) / PER_PAGE);
            XSSFSheet first = wb.getSheetAt(0);
            for (int p = 1; p < pages; p++) copyPrint(first, wb.cloneSheet(0));
            Map<Short, CellStyle> wrapped = new HashMap<>();
            for (int p = 0; p < pages; p++) {
                XSSFSheet sh = wb.getSheetAt(p);
                wb.setSheetName(p, pages == 1 ? "출하증" : "출하증 " + (p + 1));
                sh.setSelected(p == 0);                                   // 복사한 시트까지 함께 선택되면 엑셀이 '그룹' 으로 연다
                int from = p * PER_PAGE;
                fill(wb, sh, s, items.subList(from, Math.min(items.size(), from + PER_PAGE)), from, line, wrapped);
            }
            wb.setActiveSheet(0);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            wb.write(out);
            return out.toByteArray();
        }
    }

    private void fill(Workbook wb, Sheet sh, Shipment s, List<Delivery> rows, int base,
                      List<Approval> line, Map<Short, CellStyle> wrapped) {
        if (s.getShipDate() != null) text(sh, DATE_ROW, DATE_COL, s.dateText());
        for (int i = 0; i < PER_PAGE; i++) {
            int r = FIRST_ITEM_ROW + i;
            Delivery x = i < rows.size() ? rows.get(i) : null;             // 남는 줄은 양식의 안내 글자까지 비운다
            text(sh, r, C_NO, x == null ? "" : String.valueOf(base + i + 1));
            text(sh, r, C_RECEIPT, x == null ? "" : nz(x.getReceiptNo()));
            text(sh, r, C_PRODUCT, x == null ? "" : nz(x.getProduct()));
            text(sh, r, C_MODEL, x == null ? "" : nz(x.getModel()));
            text(sh, r, C_LOT, x == null ? "" : nz(x.getLotNo()));
            text(sh, r, C_SERIAL, x == null ? "" : nz(x.getSerialNo()));
            text(sh, r, C_QTY, x == null || x.getQtyNum() == null ? "" : x.getQtyNum().stripTrailingZeros().toPlainString());
            text(sh, r, C_SHIPTO, x == null ? "" : x.shipToName());
            text(sh, r, C_ORDER, x == null ? "" : nz(x.getOrderNo()));
            text(sh, r, C_CHARGE, x == null ? "" : nz(x.getChargeType()));
        }
        text(sh, REMARK_ROW, REMARK_COL, "특이사항 : " + nz(s.getRemark()) + "\n\n납품자: " + nz(s.getDeliverer()));
        text(sh, SIGN_ROW - 1, SIGN_COLS[1], "납품담당");                  // 양식의 '납품당당' 오타를 바로잡는다
        for (int k = 0; k < SIGN_COLS.length && k < line.size(); k++) {
            Approval a = line.get(k);
            Cell c = cell(sh, SIGN_ROW, SIGN_COLS[k]);
            c.setCellValue(a.isDone() ? "✔ " + a.whoText() + "\n" + a.whenText() : "");
            CellStyle base0 = c.getCellStyle();
            c.setCellStyle(wrapped.computeIfAbsent(base0.getIndex(), idx -> {
                CellStyle cs = wb.createCellStyle();
                cs.cloneStyleFrom(base0);
                cs.setWrapText(true);
                cs.setAlignment(HorizontalAlignment.CENTER);
                cs.setVerticalAlignment(VerticalAlignment.CENTER);
                return cs;
            }));
        }
    }

    /** 시트를 복사하면 인쇄 설정(가로 · A4 · 여백)이 빠질 수 있어 원본에서 다시 옮긴다 */
    private static void copyPrint(Sheet src, Sheet dst) {
        PrintSetup a = src.getPrintSetup(), b = dst.getPrintSetup();
        b.setLandscape(a.getLandscape());
        b.setPaperSize(a.getPaperSize());
        for (PageMargin m : PageMargin.values()) dst.setMargin(m, src.getMargin(m));
    }

    private static void text(Sheet sh, int r, int c, String v) { cell(sh, r, c).setCellValue(v); }

    private static Cell cell(Sheet sh, int r, int c) {
        Row row = sh.getRow(r);
        if (row == null) row = sh.createRow(r);
        Cell cell = row.getCell(c);
        return cell == null ? row.createCell(c) : cell;
    }

    private static String nz(String s) { return s == null ? "" : s; }
}
