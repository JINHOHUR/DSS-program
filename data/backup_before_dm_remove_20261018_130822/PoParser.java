package kr.co.dss.biz.service;

import org.apache.poi.ss.usermodel.*;
import org.springframework.stereotype.Service;

import java.io.File;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 발주서(엑셀) 읽기.
 *
 * 두 가지 모양을 모두 받는다.
 *  1. 표 형식 — 내자 수주 관리 엑셀처럼 머리글 한 줄(순번·고객사·발주서번호…) 아래로 줄이 이어지는 것
 *  2. 라벨-값 형식 — 단일 발주서처럼 '발주번호' 옆 칸에 값이 있는 것
 *
 * 읽기만 한다. 어느 줄을 쓸지, 무엇을 덮어쓸지는 사람이 화면에서 고른다.
 */
@Service
public class PoParser {

    /** 채울 수 있는 칸과 엑셀에서 찾을 머리글 이름들 (앞에 있는 것이 우선) */
    public static final LinkedHashMap<String, List<String>> FIELDS = new LinkedHashMap<>();
    public static final LinkedHashMap<String, String> LABELS = new LinkedHashMap<>();
    static {
        put("customer", "고객사", "고객사", "발주처", "거래처", "수요처", "업체명", "발주업체");
        put("site", "납품장소", "납품장소", "납품처", "납입장소", "인도장소", "배송지", "SHIP TO", "DELIVERY PLACE");
        put("customerPic", "고객사 담당자", "고객사담당자", "발주담당자", "발주담당", "구매담당자", "구매담당");
        put("poNo", "발주서번호", "발주서번호", "발주번호", "주문번호", "PO번호", "P.O", "PO NO", "PO No.");
        put("pjt", "PJT", "PJT", "프로젝트", "PJT번호");
        put("poDate", "발주발행일", "발주발행일", "발주일", "발행일", "주문일", "발주일자");
        put("needDate", "납기요청일", "납기요청일", "요청납기", "납기일", "납기", "희망납기");
        put("receiptNo", "인수번호", "인수번호", "인수No", "인수 번호");
        put("model", "형식 / 품명", "형식", "품명", "모델", "제품명", "품목", "기종");
        put("lotNo", "L/N", "L/N", "LN", "LOT", "LOT NO", "로트");
        put("serialNo", "S/N", "S/N", "SN", "SERIAL", "시리얼");
        put("qty", "수량", "수량", "QTY", "Q'TY");
        put("trouble", "고장내역", "고장내역", "증상", "고장 내역", "불량내역");
        put("quoteDate", "견적발행일", "견적발행일", "견적일", "견적 발행일");
        put("quoteNo", "견적서번호", "견적서번호", "견적번호", "견적 번호");
        put("status", "현황", "현황", "상태", "진행현황");
        put("deliveryDate", "납품일", "납품일", "납입일", "출하일", "납품 일자");
        put("amount", "금액", "금액(VAT별도)", "금액", "공급가액", "합계금액", "총액");
    }
    private static void put(String key, String label, String... aliases) {
        LABELS.put(key, label);
        FIELDS.put(key, List.of(aliases));
    }

    /** 읽어낸 한 줄 */
    public record PoRow(int index, String sheet, int rowNo, Map<String, String> values) {
        public String get(String k) { return values.getOrDefault(k, ""); }
        public boolean has(String k) { return !get(k).isBlank(); }
        /** 목록에서 한눈에 보이는 요약 */
        public String summary() {
            List<String> p = new ArrayList<>();
            for (String k : List.of("customer", "poNo", "model", "serialNo"))
                if (has(k)) p.add(get(k));
            return String.join(" · ", p);
        }
    }

    /** preview — 아무것도 못 읽었을 때 원문을 보여줘 손으로라도 옮길 수 있게 한다 */
    public record Scan(boolean ok, String error, String fileName, String mode,
                       List<String> found, List<PoRow> rows, int total, String preview) {
        public Scan(boolean ok, String error, String fileName, String mode,
                    List<String> found, List<PoRow> rows, int total) {
            this(ok, error, fileName, mode, found, rows, total, null);
        }
        public boolean hasPreview() { return preview != null && !preview.isBlank(); }
    }

    // ---- 읽기 ------------------------------------------------------------------
    public Scan scan(Path file, String q, int limit) {
        if (file == null) return new Scan(false, "발주서 파일이 등록되지 않았습니다.", "", "", List.of(), List.of(), 0);
        String name = file.getFileName().toString();
        String lower = name.toLowerCase();
        if (lower.endsWith(".pdf")) return scanPdf(file, name, q, limit);
        if (!(lower.endsWith(".xlsx") || lower.endsWith(".xlsm") || lower.endsWith(".xls")))
            return new Scan(false, "엑셀(.xlsx · .xls) 또는 PDF 발주서만 읽을 수 있습니다. 지금 파일: " + name,
                    name, "", List.of(), List.of(), 0);

        List<PoRow> all = new ArrayList<>();
        Set<String> found = new LinkedHashSet<>();
        String mode = "표";
        try (Workbook wb = WorkbookFactory.create(new File(file.toString()), null, true)) {
            DataFormatter fmt = new DataFormatter(Locale.KOREA);
            for (int s = 0; s < wb.getNumberOfSheets(); s++) {
                Sheet sh = wb.getSheetAt(s);
                Map<String, Integer> cols = headerRow(sh, fmt);
                if (cols != null) {
                    found.addAll(cols.keySet());
                    readTable(sh, cols, fmt, all);
                } else {
                    List<PoRow> one = readLabels(sh, fmt);
                    if (!one.isEmpty()) { mode = "라벨"; found.addAll(one.get(0).values().keySet()); all.addAll(one); }
                }
            }
        } catch (Exception e) {
            return new Scan(false, "발주서를 읽지 못했습니다: " + e.getMessage(), name, "", List.of(), List.of(), 0);
        }

        int total = all.size();
        List<PoRow> rows = filter(all, q);
        if (rows.size() > limit) rows = rows.subList(0, limit);
        if (total == 0)
            return new Scan(false, "발주서에서 읽을 내용을 찾지 못했습니다. 머리글(고객사·발주서번호·형식 등)이 있는지 확인하세요.",
                    name, mode, List.of(), List.of(), 0);
        return new Scan(true, null, name, mode, new ArrayList<>(found), rows, total);
    }

    private static List<PoRow> filter(List<PoRow> all, String q) {
        if (q == null || q.isBlank()) return all;
        String qq = q.trim().toLowerCase();
        List<PoRow> out = new ArrayList<>();
        for (PoRow r : all)
            if (String.join(" ", r.values().values()).toLowerCase().contains(qq)) out.add(r);
        return out;
    }

    /** 표 머리글 찾기 — 아는 이름이 3개 이상 있는 줄 */
    private Map<String, Integer> headerRow(Sheet sh, DataFormatter fmt) {
        int last = Math.min(sh.getLastRowNum(), 40);
        for (int i = sh.getFirstRowNum(); i <= last; i++) {
            Row row = sh.getRow(i);
            if (row == null) continue;
            Map<String, Integer> cols = new LinkedHashMap<>();
            for (int c = row.getFirstCellNum(); c >= 0 && c < row.getLastCellNum(); c++) {
                String t = norm(text(row.getCell(c), fmt));
                if (t.isEmpty()) continue;
                String key = keyOf(t);
                if (key != null) cols.putIfAbsent(key, c);
            }
            if (cols.size() >= 3) { cols.put("#header", i); return cols; }
        }
        return null;
    }

    /** 머리글 이름 → 필드 키. 정확히 같거나, 머리글이 별칭으로 시작하면 인정 */
    private static String keyOf(String header) {
        for (Map.Entry<String, List<String>> e : FIELDS.entrySet())
            for (String a : e.getValue()) {
                String an = norm(a);
                if (header.equals(an)) return e.getKey();
            }
        for (Map.Entry<String, List<String>> e : FIELDS.entrySet())
            for (String a : e.getValue()) {
                String an = norm(a);
                if (an.length() >= 2 && header.startsWith(an)) return e.getKey();
            }
        return null;
    }

    private void readTable(Sheet sh, Map<String, Integer> cols, DataFormatter fmt, List<PoRow> out) {
        int header = cols.get("#header");
        for (int i = header + 1; i <= sh.getLastRowNum(); i++) {
            Row row = sh.getRow(i);
            if (row == null) continue;
            Map<String, String> v = new LinkedHashMap<>();
            for (Map.Entry<String, Integer> e : cols.entrySet()) {
                if (e.getKey().startsWith("#")) continue;
                String t = text(row.getCell(e.getValue()), fmt).trim();
                if (!t.isEmpty()) v.put(e.getKey(), t);
            }
            // 발주번호나 형식 중 하나는 있어야 한 건으로 본다
            if (!v.containsKey("poNo") && !v.containsKey("model")) continue;
            out.add(new PoRow(out.size(), sh.getSheetName(), i + 1, v));
        }
    }

    /** 라벨-값 형식 — '발주번호' 칸 오른쪽(없으면 아래)을 값으로 본다 */
    private List<PoRow> readLabels(Sheet sh, DataFormatter fmt) {
        Map<String, String> v = new LinkedHashMap<>();
        int last = Math.min(sh.getLastRowNum(), 80);
        for (int i = sh.getFirstRowNum(); i <= last; i++) {
            Row row = sh.getRow(i);
            if (row == null) continue;
            for (int c = row.getFirstCellNum(); c >= 0 && c < row.getLastCellNum(); c++) {
                String key = keyOf(norm(text(row.getCell(c), fmt)));
                if (key == null || v.containsKey(key)) continue;
                String val = "";
                for (int k = c + 1; k <= c + 3 && val.isBlank(); k++) val = text(row.getCell(k), fmt).trim();
                if (val.isBlank() && sh.getRow(i + 1) != null) val = text(sh.getRow(i + 1).getCell(c), fmt).trim();
                if (!val.isBlank() && keyOf(norm(val)) == null) v.put(key, val);
            }
        }
        if (v.size() < 2) return List.of();
        return List.of(new PoRow(0, sh.getSheetName(), 0, v));
    }

    // ---- PDF ------------------------------------------------------------------
    /**
     * PDF 발주서. 글자가 들어 있는 PDF만 읽을 수 있다 (스캔한 그림 PDF는 글자가 없어 못 읽는다).
     * 줄 단위로 '라벨 값' 을 찾고, 그래도 못 찾으면 원문을 보여준다.
     */
    private Scan scanPdf(Path file, String name, String q, int limit) {
        String text;
        try (org.apache.pdfbox.pdmodel.PDDocument doc =
                     org.apache.pdfbox.Loader.loadPDF(new File(file.toString()))) {
            org.apache.pdfbox.text.PDFTextStripper s = new org.apache.pdfbox.text.PDFTextStripper();
            s.setSortByPosition(true);
            s.setStartPage(1);
            s.setEndPage(Math.min(doc.getNumberOfPages(), 10));
            text = s.getText(doc);
        } catch (Exception e) {
            return new Scan(false, "PDF 를 읽지 못했습니다: " + e.getMessage(), name, "PDF", List.of(), List.of(), 0);
        }

        String preview = preview(text);
        boolean noText = text.replaceAll("\\s", "").length() < 20;
        if (noText) {
            // 스캔한 그림 PDF. 그래도 파일명에서 발주번호·발주일은 건질 수 있다.
            Map<String, String> fn = new LinkedHashMap<>();
            fromFileName(name, fn);
            String why = "이 PDF 에는 글자가 없습니다 (스캔한 그림으로 보입니다).";
            if (fn.isEmpty())
                return new Scan(false, why + " 파일을 열어 손으로 넣어 주세요.", name, "PDF", List.of(), List.of(), 0, preview);
            return new Scan(true, null, name, "PDF(파일명)", new ArrayList<>(fn.keySet()),
                    filter(List.of(new PoRow(0, "파일명", 0, fn)), q), 1,
                    why + " 파일 이름에서 읽은 것만 아래에 있습니다 — 나머지는 파일을 열어 손으로 넣어 주세요.");
        }

        Map<String, String> v = fromPdfText(text);
        // 파일명·폴더명에서도 줍는다 — 'Purchase Order_250217_JUSUNG_4500345452.pdf' 같은 이름이 많다
        fromFileName(name, v);

        if (v.isEmpty())
            return new Scan(false, "PDF 에서 발주 내용을 찾지 못했습니다. 아래 원문을 보고 손으로 넣어 주세요.",
                    name, "PDF", List.of(), List.of(), 0, preview);

        // 원문은 '_text' 로 함께 넘긴다 — 고객사는 등록된 거래처 이름이 원문에 있는지로 찾는다 (PoImportService)
        List<String> found = new ArrayList<>(v.keySet());
        Map<String, String> vals = new LinkedHashMap<>(v);
        vals.put("_text", text);
        PoRow row = new PoRow(0, "PDF", 0, vals);
        List<PoRow> rows = filter(List.of(row), q);
        // PDF 는 표가 아니라 확실한 것만 뽑으므로 원문을 늘 함께 보여준다
        return new Scan(true, null, name, "PDF", found, rows, 1, preview);
    }

    /**
     * PDF 글자에서 값 뽑기.
     * PDF 는 'th e', 'A ttn' 처럼 낱자가 벌어져 나오는 일이 잦다. 그래서
     *  · 라벨은 <b>공백을 지운 줄</b>에서 찾고
     *  · 뽑은 값은 <b>형식 검사를 통과할 때만</b> 받아들인다 (날짜는 날짜로, 금액은 숫자로 읽히는지)
     * 이렇게 하면 라벨을 헐겁게 찾아도 엉뚱한 값이 들어가지 않는다.
     */
    private Map<String, String> fromPdfText(String text) {
        Map<String, String> v = new LinkedHashMap<>();
        String[] lines = text.split("\\R");

        for (String raw : lines) {
            String line = raw.replaceAll("\\s+", " ").trim();
            if (line.isEmpty()) continue;
            String sq = line.replaceAll("\\s", "").toUpperCase();   // 공백만 지운다 (기호는 남긴다)

            grab(v, sq, "poNo", PDF_PO_NO, PoParser::okPoNo);
            grab(v, sq, "poDate", PDF_PO_DATE, PoParser::okDate);
            grab(v, sq, "needDate", PDF_NEED_DATE, PoParser::okDate);
            grab(v, sq, "amount", PDF_AMOUNT, PoParser::okMoney);
            grab(v, sq, "qty", PDF_QTY, PoParser::okQty);
            grab(v, sq, "pjt", PDF_PJT, PoParser::okCode);
            grab(v, sq, "quoteNo", PDF_QUOTE_NO, PoParser::okCode);
            grab(v, sq, "serialNo", PDF_SERIAL, PoParser::okCode);
            grab(v, sq, "lotNo", PDF_LOT, PoParser::okCode);
        }
        // 통화는 금액 옆에 붙어 나온다
        Matcher cur = Pattern.compile("(JPY|USD|KRW|EUR)").matcher(text.toUpperCase());
        if (v.containsKey("amount") && cur.find()) v.putIfAbsent("currency", cur.group(1));

        // ---- 표 모양 발주서는 라벨과 값이 다른 줄에 있다 (주성 · 아이씨디 P.O)
        for (String raw : lines) {                                   // 발주담당자 : 지준구 / 발주담당 김정현
            if (v.containsKey("customerPic")) break;
            Matcher m = PDF_PIC.matcher(raw);
            if (m.find()) v.put("customerPic", m.group(1));
        }
        if (!v.containsKey("needDate")) needDateFromTable(v, lines);
        if (!v.containsKey("qty")) {                                // '1 EA 1 2026-09-02' / 'TOTAL(…) 1 16,300,000'
            for (Pattern p : List.of(PDF_QTY_EA, PDF_QTY_TOTAL)) {
                Matcher m = p.matcher(text);
                if (m.find() && okQty(m.group(1))) { v.put("qty", m.group(1)); break; }
            }
        }
        if (!v.containsKey("model")) {                              // 교산 형식 — MBK200-JS2 · CFK300FH-IC2
            Matcher m = KYOSAN_MODEL.matcher(text.toUpperCase());
            if (m.find()) v.put("model", m.group(1));
        }
        return v;
    }

    /** 표 머리글(납기일 · 수량/단가/금액이 함께 있는 줄) 아래에서 처음 나오는 날짜를 납기로 본다 */
    private static void needDateFromTable(Map<String, String> v, String[] lines) {
        for (int i = 0; i < lines.length; i++) {
            String l = lines[i];
            if (!l.contains("납기일") || !(l.contains("수량") || l.contains("단가") || l.contains("금액"))) continue;
            for (int k = i + 1; k < Math.min(lines.length, i + 12); k++) {
                Matcher m = ANY_DATE.matcher(lines[k]);
                if (m.find() && okDate(m.group(1))) { v.put("needDate", m.group(1)); return; }
            }
        }
    }

    private static final Pattern PDF_PIC = Pattern.compile("(?:발주|구매)\\s*담당(?:자)?\\s*[:：]?\\s*([가-힣]{2,4})(?![가-힣])");
    private static final Pattern ANY_DATE = Pattern.compile("(20\\d{2}[./\\-]\\d{1,2}[./\\-]\\d{1,2})");
    private static final Pattern PDF_QTY_EA = Pattern.compile("(?<![A-Za-z])EA\\s+(\\d{1,5})(?![\\d,.])");
    private static final Pattern PDF_QTY_TOTAL = Pattern.compile("TOTAL\\S*\\s+(\\d{1,5})\\s+\\d{1,3}(?:,\\d{3})+");
    private static final Pattern KYOSAN_MODEL = Pattern.compile(
            "(?<![A-Z0-9])([A-Z]{2,4}\\d{3}[A-Z]{0,3}-[A-Z]{2}\\d(?:[A-Z](?![A-Z]))?)");

    // 라벨 뒤의 값 — 공백을 지운 줄에서 찾는다.
    // 공백이 없으니 'PO250701005REVISIONDATE' 처럼 뒷말이 붙는다. 글자 4자 이상이 이어지면 거기서 끊는다.
    private static final String CODE = "([A-Z]{0,5}[0-9][A-Z0-9\\-]{2,20}?)(?=[A-Z]{4,}|[^A-Z0-9\\-]|$)";

    private static final Pattern PDF_PO_NO = Pattern.compile(
            "(?:P/?ONO\\.?|PONO\\.?|CONTROLNO\\.?|ORDERNO\\.?|발주서번호|발주번호|주문번호)[:=]?" + CODE);
    private static final Pattern PDF_PO_DATE = Pattern.compile(
            "(?:ORDERDATE|발주일자|발주발행일|발주일|주문일|DATE)[:=]?([0-9]{4}[./\\-][0-9]{1,2}[./\\-][0-9]{1,2})");
    private static final Pattern PDF_NEED_DATE = Pattern.compile(
            "(?:REQUIREDDATE|DELIVERYDATE|납기요청일|납기일|납기)[:=]?([0-9]{4}[./\\-][0-9]{1,2}[./\\-][0-9]{1,2})");
    private static final Pattern PDF_AMOUNT = Pattern.compile(
            "(?:TOTALAMOUNT|합계금액|공급가액|총액|금액)[:=]?(?:JPY|USD|KRW|EUR|₩|\\$)?([0-9][0-9,]{2,}(?:\\.[0-9]{1,2})?)");
    private static final Pattern PDF_QTY = Pattern.compile(
            "(?:QUANTITY|Q'TY|QTY|수량)[:=]?([0-9]{1,6})(?![0-9])");
    private static final Pattern PDF_PJT = Pattern.compile(
            "(?:PROJECTNO\\.?|PROJECT|PJT)[:=]?" + CODE);
    private static final Pattern PDF_QUOTE_NO = Pattern.compile(
            "(?:QUOTATIONNO\\.?|QUOTENO\\.?|견적서번호|견적번호)[:=]?" + CODE);
    private static final Pattern PDF_SERIAL = Pattern.compile("(?:S/N|SERIALNO\\.?)[:=]?" + CODE);
    private static final Pattern PDF_LOT = Pattern.compile("(?:L/N|LOTNO\\.?)[:=]?" + CODE);

    private static void grab(Map<String, String> v, String squeezed, String key,
                             Pattern p, java.util.function.Predicate<String> ok) {
        if (v.containsKey(key)) return;
        Matcher m = p.matcher(squeezed);
        while (m.find()) {
            String val = m.group(1).trim();
            if (ok.test(val)) { v.put(key, val); return; }
        }
    }

    private static boolean okPoNo(String s) { return s.matches(".*[0-9].*") && s.length() >= 5; }
    private static boolean okCode(String s) { return s.matches(".*[0-9A-Z].*") && s.length() >= 4; }
    private static boolean okDate(String s) { return date(s) != null; }
    private static boolean okMoney(String s) {
        BigDecimal m = money(s);
        return m != null && m.compareTo(BigDecimal.ONE) > 0;
    }
    private static boolean okQty(String s) {
        BigDecimal q = money(s);
        return q != null && q.compareTo(BigDecimal.ZERO) > 0 && q.compareTo(new BigDecimal("100000")) <= 0;
    }

    /** 읽을 수 있는 발주서 파일인가 (엑셀 · PDF) */
    public static boolean readable(String name) {
        String l = name == null ? "" : name.toLowerCase();
        return l.endsWith(".pdf") || l.endsWith(".xlsx") || l.endsWith(".xlsm") || l.endsWith(".xls");
    }

    /** 파일 이름에 든 발주번호 (없으면 "") — 여러 줄 엑셀에서 줄을 좁힐 때 쓴다 */
    public static String poNoFromFileName(String name) {
        Map<String, String> v = new LinkedHashMap<>();
        fromFileName(Path.of(name).getFileName().toString(), v);
        return v.getOrDefault("poNo", "");
    }

    /** 'Purchase Order_250217_JUSUNG_4500345452 (2).pdf' → 발주번호 4500345452, 발주일 2025-02-17 */
    private static void fromFileName(String name, Map<String, String> v) {
        String base = name.replaceAll("\\.[A-Za-z]{3,4}$", "");
        Matcher po = Pattern.compile("(?<![0-9])(45\\d{8}|P\\d{11}|PO\\d{9})(?![0-9])").matcher(base);
        if (po.find()) v.putIfAbsent("poNo", po.group(1));
        Matcher d8 = Pattern.compile("(?<![0-9])(20[2-3][0-9])(0[1-9]|1[0-2])(0[1-9]|[12][0-9]|3[01])(?![0-9])").matcher(base);
        if (d8.find()) v.putIfAbsent("poDate", d8.group(1) + "-" + d8.group(2) + "-" + d8.group(3));
        else {
            Matcher d6 = Pattern.compile("_(2[0-9])(0[1-9]|1[0-2])(0[1-9]|[12][0-9]|3[01])_").matcher(base);
            if (d6.find()) v.putIfAbsent("poDate", "20" + d6.group(1) + "-" + d6.group(2) + "-" + d6.group(3));
        }
        // '… - 16,300,000원 - 有印.pdf' 처럼 파일 이름에 적어 둔 금액
        Matcher won = Pattern.compile("(?<![0-9,])([0-9]{1,3}(?:,[0-9]{3})+|[0-9]{4,})\\s*원").matcher(base);
        if (won.find()) v.putIfAbsent("amount", won.group(1));
        productFromName(base, v);
    }

    // ---- 제품 정보 (모델 · S/N · L/N · 수량) --------------------------------------------
    /**
     * 'MBK200-JS2_WN1182_1708075' · 'CMK300M-IC2 WT8718 2203067' — 모델 다음에 S/N(영문 2자 + 숫자 4자), L/N(숫자 6~8자).
     * 아이씨디 발주서에 'L/N 1612027, S/N WU8042' 로 적혀 있어 이 순서로 본다.
     */
    private static final Pattern MSL = Pattern.compile(
            "(?<![A-Za-z0-9\\-])((?=[A-Za-z0-9\\-]*\\d)[A-Z][A-Za-z0-9\\-]{3,})[\\s_]+([A-Z]{2}\\d{4})[\\s_,]+(\\d{6,8})(?!\\d)");
    private static final Pattern QTY_EA = Pattern.compile("(?i)(?<![0-9A-Za-z])(\\d{1,4})\\s*(?:ea|set|세트)(?![A-Za-z])");
    private static final String DSS_NO_STR = "(DSS\\s*\\d{4}\\s*-\\s*\\d{3}(?:-\\d+)?(?:R\\d+)?)";
    private static final Pattern DSS_NO = Pattern.compile(DSS_NO_STR);

    /** 파일 이름에서 모델 · S/N · L/N · 수량 · 견적번호(DSS 2026-074) */
    private static void productFromName(String base, Map<String, String> v) {
        Matcher m = MSL.matcher(base);
        if (m.find()) { v.putIfAbsent("model", m.group(1)); v.putIfAbsent("serialNo", m.group(2)); v.putIfAbsent("lotNo", m.group(3)); }
        Matcher q = QTY_EA.matcher(base);
        if (q.find()) v.putIfAbsent("qty", q.group(1));
        Matcher dss = DSS_NO.matcher(base);
        if (dss.find()) v.putIfAbsent("quoteNo", normDss(dss.group(1)));
    }

    /** 'DSS2026 - 074' → 'DSS 2026-074' */
    private static String normDss(String s) { return s.replaceAll("\\s+", "").replaceFirst("^DSS", "DSS "); }

    // ---- 견적서 --------------------------------------------------------------------
    private static final Pattern Q_DATE = Pattern.compile("발\\s*행\\s*일\\s*자\\s*[:：]?\\s*(\\S.*)");
    private static final Pattern Q_NO = Pattern.compile("발\\s*행\\s*번\\s*호\\s*[:：]?\\s*" + DSS_NO_STR);
    private static final Pattern Q_ITEM = Pattern.compile("품\\s*명\\s*[:：]\\s*(\\S.*)");

    /**
     * DSS 견적서 읽기 — 발행일자 · 발행번호 · 품명 줄에서 견적서 번호 · 일자와 제품 정보(모델 · S/N · L/N · 수량)를 뽑는다.
     * 엑셀(.xls · .xlsx)과 글자가 있는 PDF 를 읽고, 도장 찍은 스캔 PDF 는 파일 이름에서만 줍는다.
     */
    public Scan scanQuote(Path file) {
        if (file == null) return new Scan(false, "견적서 파일이 없습니다.", "", "", List.of(), List.of(), 0);
        String name = file.getFileName().toString(), lower = name.toLowerCase();
        String text = "";
        try {
            if (lower.endsWith(".pdf")) text = pdfText(file);
            else if (lower.endsWith(".xlsx") || lower.endsWith(".xlsm") || lower.endsWith(".xls")) text = excelText(file);
            else return new Scan(false, "엑셀 · PDF 견적서만 읽을 수 있습니다. 지금 파일: " + name, name, "", List.of(), List.of(), 0);
        } catch (Exception e) { text = ""; }                          // 못 읽어도 파일 이름에서는 줍는다
        Map<String, String> v = new LinkedHashMap<>();
        quoteFromText(text, v);
        productFromName(name.replaceAll("\\.[A-Za-z]{3,4}$", ""), v);
        if (v.isEmpty())
            return new Scan(false, "견적서에서 제품 정보를 찾지 못했습니다" + (text.isBlank() ? " (글자가 없는 스캔 PDF 로 보입니다)" : ""),
                    name, "견적서", List.of(), List.of(), 0);
        return new Scan(true, null, name, text.isBlank() ? "견적서(파일명)" : "견적서",
                new ArrayList<>(v.keySet()), List.of(new PoRow(0, "견적서", 0, v)), 1);
    }

    private static void quoteFromText(String text, Map<String, String> v) {
        String item = null;
        for (String raw : text.split("\\R")) {
            String line = raw.replaceAll("\\s+", " ").trim();
            Matcher m;
            if (!v.containsKey("quoteDate") && (m = Q_DATE.matcher(line)).find()) {
                LocalDate d = date(m.group(1));
                if (d != null) v.put("quoteDate", d.toString());
            }
            if (!v.containsKey("quoteNo") && (m = Q_NO.matcher(line)).find()) v.put("quoteNo", normDss(m.group(1)));
            if (item == null && (m = Q_ITEM.matcher(line)).find()) item = m.group(1).trim();
        }
        if (item == null) return;
        Matcher msl = MSL.matcher(item);
        if (msl.find()) {                                           // 수리품 — 시리얼이 있으면 한 대
            v.put("model", msl.group(1)); v.put("serialNo", msl.group(2)); v.put("lotNo", msl.group(3));
            v.putIfAbsent("qty", "1");
            return;
        }
        Matcher q = QTY_EA.matcher(item);                           // 'INPUT CABLE(RFG) 25M - 2ea'
        if (q.find()) v.put("qty", q.group(1));
        String model = item.replaceAll("(?i)\\s*-?\\s*\\d{1,4}\\s*(ea|set|세트)\\s*$", "")
                           .replaceAll("\\s*(수리\\s*)?견적서\\s*$", "").trim();
        if (!model.isEmpty()) v.put("model", model);
    }

    // ---- 견적서 금액 ----------------------------------------------------------------
    private static final String MONEY_STR = "([0-9][0-9,]{2,}(?:\\.[0-9]{1,2})?)";
    private static final Pattern Q_SUPPLY = Pattern.compile("(?:공\\s*급\\s*가\\s*액|공\\s*급\\s*가|소\\s*계|금\\s*액\\s*계)\\s*[.:：]?\\s*(?:₩|W|KRW)?\\s*" + MONEY_STR);
    private static final Pattern Q_TOTAL = Pattern.compile("(?:합\\s*계\\s*금\\s*액|총\\s*금\\s*액|합\\s*계|총\\s*액|TOTAL)\\s*[.:：]?\\s*(?:₩|W|KRW)?\\s*" + MONEY_STR);
    private static final Pattern Q_VAT = Pattern.compile("(?:부\\s*가\\s*세|부가가치세|V\\.?A\\.?T)\\s*[.:：]?\\s*(?:₩|W|KRW)?\\s*" + MONEY_STR);
    private static final Pattern Q_AMOUNT_LINE = Pattern.compile("금\\s*액\\s*[:：]\\s*(?:₩|W|KRW)?\\s*" + MONEY_STR);

    /**
     * 견적서에서 금액을 뽑는다 — <b>VAT 별도(공급가액)</b> 기준.
     * DSS 견적서는 머리에 "금 액 : 936,460 (V.A.T. 별도)" 처럼 적혀 있고, 아래 표에는 공급가액 · 부가세 · 합계가 있다.
     * 공급가액이 없으면 합계 − 부가세, 그것도 없으면 합계가 VAT 포함으로 보일 때 1.1 로 나눈다.
     * @return 못 찾으면 null
     */
    public BigDecimal quoteAmount(Path file) {
        if (file == null) return null;
        String name = file.getFileName().toString().toLowerCase(), text;
        try {
            if (name.endsWith(".pdf")) text = pdfText(file);
            else if (name.endsWith(".xlsx") || name.endsWith(".xlsm") || name.endsWith(".xls")) text = excelText(file);
            else return null;
        } catch (Exception e) { return null; }
        if (text == null || text.isBlank()) return null;
        String flat = text.replace(' ', ' ');

        Matcher m = Q_AMOUNT_LINE.matcher(flat);                        // 머리의 "금 액 : … (V.A.T. 별도)"
        if (m.find()) { BigDecimal v = money(m.group(1)); if (v != null) return v; }
        BigDecimal supply = lastMoney(Q_SUPPLY, flat), total = lastMoney(Q_TOTAL, flat), vat = lastMoney(Q_VAT, flat);
        if (supply != null) return supply;
        if (total != null && vat != null) return total.subtract(vat);
        if (total != null) {
            BigDecimal net = total.divide(new BigDecimal("1.1"), 0, java.math.RoundingMode.HALF_UP);
            if (net.multiply(new BigDecimal("1.1")).subtract(total).abs().compareTo(new BigDecimal("2")) <= 0) return net;
            return total;
        }
        return null;
    }

    /** 표 아래쪽 합계가 진짜 합계다 — 마지막에 나온 값을 쓴다 */
    private static BigDecimal lastMoney(Pattern p, String text) {
        Matcher m = p.matcher(text);
        BigDecimal v = null;
        while (m.find()) { BigDecimal x = money(m.group(1)); if (x != null) v = x; }
        return v;
    }
    /** 엑셀 첫 시트를 줄마다 칸을 이어 글자로 (라벨과 값이 다른 칸에 있어도 한 줄로 읽힌다) */
    private static String excelText(Path file) throws Exception {
        StringBuilder sb = new StringBuilder();
        try (Workbook wb = WorkbookFactory.create(new File(file.toString()), null, true)) {
            DataFormatter fmt = new DataFormatter(Locale.KOREA);
            Sheet sh = wb.getSheetAt(0);
            for (int i = Math.max(0, sh.getFirstRowNum()); i <= Math.min(sh.getLastRowNum(), 60); i++) {
                Row row = sh.getRow(i);
                if (row == null) continue;
                List<String> cells = new ArrayList<>();
                for (int c = Math.max(0, row.getFirstCellNum()); c < row.getLastCellNum(); c++) {
                    String t = text(row.getCell(c), fmt);
                    if (!t.isBlank()) cells.add(t);
                }
                if (!cells.isEmpty()) sb.append(String.join(" ", cells)).append('\n');
            }
        }
        return sb.toString();
    }

    /** PDF 글자 (글자가 거의 없으면 스캔 PDF 로 보고 빈 글자) */
    private static String pdfText(Path file) throws Exception {
        try (org.apache.pdfbox.pdmodel.PDDocument doc = org.apache.pdfbox.Loader.loadPDF(new File(file.toString()))) {
            org.apache.pdfbox.text.PDFTextStripper s = new org.apache.pdfbox.text.PDFTextStripper();
            s.setSortByPosition(true);
            s.setEndPage(Math.min(doc.getNumberOfPages(), 5));
            String t = s.getText(doc);
            return t.replaceAll("\\s", "").length() < 20 ? "" : t;
        }
    }

    private static String preview(String text) {
        String[] lines = text.split("\\R");
        StringBuilder sb = new StringBuilder();
        int n = 0;
        for (String l : lines) {
            if (l.isBlank()) continue;
            sb.append(l.strip()).append('\n');
            if (++n >= 60) { sb.append("…"); break; }
        }
        return sb.toString();
    }

    // ---- 값 다듬기 --------------------------------------------------------------
    private static final Pattern DATE = Pattern.compile(
            "(20\\d{2})\\s*[.\\-/년]\\s*(\\d{1,2})\\s*[.\\-/월]\\s*(\\d{1,2})");

    /** "2026.01.09 1월 23일로 연장" → 2026-01-09 */
    public static LocalDate date(String s) {
        if (s == null) return null;
        String t = s.trim();
        try { return LocalDate.parse(t); } catch (Exception ignore) {}
        if (t.matches("\\d{5}(\\.0+)?")) {                          // 엑셀 날짜 숫자 (46240 → 2026-08-06)
            int n = Integer.parseInt(t.replaceAll("\\..*", ""));
            if (n > 30000 && n < 80000) return LocalDate.of(1899, 12, 30).plusDays(n);
        }
        Matcher m = DATE.matcher(t);
        if (m.find()) {
            try {
                return LocalDate.of(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)));
            } catch (Exception ignore) {}
        }
        if (t.matches("\\d{8}")) {
            try {
                return LocalDate.of(Integer.parseInt(t.substring(0, 4)), Integer.parseInt(t.substring(4, 6)),
                        Integer.parseInt(t.substring(6, 8)));
            } catch (Exception ignore) {}
        }
        return null;
    }

    /** "16,720,000" / "16720000원" → 16720000 */
    public static BigDecimal money(String s) {
        if (s == null) return null;
        String t = s.replaceAll("[^0-9.\\-]", "");
        if (t.isEmpty() || t.equals("-") || t.equals(".")) return null;
        try { return new BigDecimal(t); } catch (NumberFormatException e) { return null; }
    }

    private static String text(Cell c, DataFormatter fmt) {
        if (c == null) return "";
        // 수식 칸은 수식 글자("I53") 말고 엑셀이 저장해 둔 계산 결과를 쓴다 — 견적서 금액이 수식인 경우가 많다
        CellType type = c.getCellType() == CellType.FORMULA ? c.getCachedFormulaResultType() : c.getCellType();
        if (type == CellType.NUMERIC && DateUtil.isCellDateFormatted(c)) {
            Date d = c.getDateCellValue();
            return d == null ? "" : d.toInstant().atZone(ZoneId.systemDefault()).toLocalDate().toString();
        }
        if (c.getCellType() == CellType.FORMULA) {
            try {
                return switch (type) {
                    case NUMERIC -> new java.math.BigDecimal(String.valueOf(c.getNumericCellValue()))
                            .stripTrailingZeros().toPlainString();
                    case STRING -> c.getStringCellValue().replace('\n', ' ').trim();
                    case BOOLEAN -> String.valueOf(c.getBooleanCellValue());
                    default -> "";
                };
            } catch (Exception e) { return ""; }
        }
        try { return fmt.formatCellValue(c).replace('\n', ' ').trim(); }
        catch (Exception e) { return ""; }
    }

    /** 머리글 비교용 — 공백·괄호·기호를 없애고 대문자로 */
    private static String norm(String s) {
        return s == null ? "" : s.replaceAll("[\\s()（）\\[\\].·:：_-]", "").toUpperCase();
    }
}
