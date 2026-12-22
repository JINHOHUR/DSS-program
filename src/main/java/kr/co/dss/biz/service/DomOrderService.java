package kr.co.dss.biz.service;

import kr.co.dss.biz.auth.UserContext;
import kr.co.dss.biz.domain.DomOrder;
import kr.co.dss.biz.domain.DomOrderItem;
import kr.co.dss.biz.repo.Repos.DomOrderRepo;
import kr.co.dss.biz.web.OrderForm;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Map;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** 국내 발주 대장 — 목록 · 저장 · 엑셀(「국내발주 부품목록.xlsx」 형식) */
@Service
public class DomOrderService {
    private static final DateTimeFormatter DOT = DateTimeFormatter.ofPattern("yyyy.MM.dd");
    public static final List<String> STATES = List.of("도착 대기", "납기 임박", "납기 경과", "도착 · 미송금", "송금 완료");

    private final DomOrderRepo repo;
    private final ArchiveService archive;
    private final SettingService settings;
    public DomOrderService(DomOrderRepo repo, ArchiveService archive, SettingService settings) {
        this.repo = repo; this.archive = archive; this.settings = settings;
    }

    // ---------------------------------------------------------------- 발주서 (.xls)
    /**
     * 발주서를 둘 연도 폴더 — 「NN. 2026 발주서」 처럼 연도로 끝나는 폴더가 있으면 그곳,
     * 없으면 기존 번호 규칙(2006 = 1번)대로 새로 만든다.
     */
    public String yearFolder(LocalDate d) {
        int y = (d == null ? LocalDate.now() : d).getYear();
        String base = settings.domOrderFolder();
        for (ArchiveService.Entry e : archive.list(base).entries())
            if (e.dir() && e.name().matches("(\\d+\\.\\s*)?" + y + "\\s*발주서")) return e.rel();
        return base + "/" + (y - 2005) + ". " + y + " 발주서";
    }

    /** 발주서 이름 — 기존 관례 「DSS 2026 PO-0911 용진일레콤 RFG INPUT CABLE 10m 1ea」 */
    public static String poBaseName(DomOrder o) {
        String vendor = o.getVendorName() == null ? "" : o.getVendorName()
                .replace("㈜", "").replace("(주)", "").replace("주식회사", "").trim();
        String s = String.join(" ", List.of(nz(o.getOrderNo()), vendor, o.titleText()).stream()
                .filter(x -> !x.isBlank()).toList());
        s = s.replaceAll("[\\\\/:*?\"<>|\\r\\n\\t]", " ").replaceAll("\\s+", " ").trim();
        if (s.length() > 120) s = s.substring(0, 120).trim();
        return s.isEmpty() ? "발주서" : s;
    }

    /**
     * 발주서를 저장한다 — 발주서마다 폴더를 하나 만들고 그 안에 .xls 를 둔다 (기존 NAS 정리 방식).
     * NAS 폴더(설정 dom_order_nas)가 있으면 그곳 연도 폴더에, 닿지 않으면 자료방 연도 폴더에 저장한다.
     * 같은 이름이 있으면 덮어쓴다 (고친 내용으로 다시 만든 것이므로).
     */
    @Transactional
    public String savePo(Long id, byte[] xls) throws IOException {
        DomOrder o = get(id).orElseThrow(() -> new IllegalArgumentException("없는 발주입니다: " + id));
        String name = poBaseName(o);
        java.nio.file.Path nas = nasYearFolder(o.getOrderDate());
        java.nio.file.Path dir = nas != null ? nas.resolve(name)
                                             : archive.resolve(yearFolder(o.getOrderDate()) + "/" + name);
        java.nio.file.Files.createDirectories(dir);
        // 같은 이름의 발주서가 이미 있으면 「이름 -1.xls」 「이름 -2.xls」 로 남긴다 (먼저 보낸 발주서를 덮지 않는다)
        java.nio.file.Path file = freeName(dir, name);
        java.nio.file.Files.write(file, xls);
        o.setPoPath(nas != null ? file.toString() : archive.rel(file));
        repo.save(o);
        return o.getPoPath();
    }

    /** 「이름.xls」 가 비어 있으면 그대로, 이미 있으면 「이름 -1.xls」 「이름 -2.xls」 … */
    private static java.nio.file.Path freeName(java.nio.file.Path dir, String name) {
        java.nio.file.Path p = dir.resolve(name + ".xls");
        if (!java.nio.file.Files.exists(p)) return p;
        for (int i = 1; ; i++) {
            java.nio.file.Path q = dir.resolve(name + " -" + i + ".xls");
            if (!java.nio.file.Files.exists(q)) return q;
        }
    }

    /** 그 발주서 폴더에 쌓인 발주서 파일 (새 것부터) — 화면에서 지난 발주서를 보여 준다 */
    public List<java.nio.file.Path> poFiles(DomOrder o) {
        String name = poBaseName(o);
        java.nio.file.Path nas = nasYearFolder(o.getOrderDate());
        java.nio.file.Path dir;
        try {
            dir = nas != null ? nas.resolve(name) : archive.resolve(yearFolder(o.getOrderDate()) + "/" + name);
        } catch (RuntimeException e) { return List.of(); }
        if (!java.nio.file.Files.isDirectory(dir)) return List.of();
        try (var st = java.nio.file.Files.list(dir)) {
            return st.filter(java.nio.file.Files::isRegularFile)
                    .filter(f -> f.getFileName().toString().toLowerCase().endsWith(".xls"))
                    .sorted(Comparator.comparing((java.nio.file.Path f) -> {
                        try { return java.nio.file.Files.getLastModifiedTime(f).toMillis(); }
                        catch (IOException e) { return 0L; }
                    }).reversed())
                    .toList();
        } catch (IOException e) { return List.of(); }
    }

    /** 설정한 NAS 폴더의 연도 폴더 (없으면 만든다). NAS 가 없거나 닿지 않으면 null → 자료방에 저장한다 */
    public java.nio.file.Path nasYearFolder(LocalDate d) {
        String root = settings.domOrderNas();
        if (root == null || root.isBlank()) return null;
        java.nio.file.Path base;
        try { base = java.nio.file.Paths.get(root.replace('/', java.io.File.separatorChar)); }
        catch (Exception e) { return null; }
        if (!java.nio.file.Files.isDirectory(base)) return null;
        int y = (d == null ? LocalDate.now() : d).getYear();
        try (var st = java.nio.file.Files.list(base)) {
            var hit = st.filter(java.nio.file.Files::isDirectory)
                    .filter(p -> p.getFileName().toString().trim().matches("(\\d+\\.\\s*)?" + y + "\\s*발주서"))
                    .findFirst();
            if (hit.isPresent()) return hit.get();
        } catch (IOException e) { return null; }
        java.nio.file.Path made = base.resolve((y - 2005) + ". " + y + " 발주서");
        try { java.nio.file.Files.createDirectories(made); } catch (IOException e) { return null; }
        return made;
    }

    /** 저장한 발주서 파일의 실제 경로 — NAS 절대경로이거나 자료방 상대경로 */
    public java.nio.file.Path poFile(DomOrder o) {
        String p = o.getPoPath();
        if (p == null || p.isBlank()) return null;
        try {
            java.nio.file.Path abs = java.nio.file.Paths.get(p);
            if (abs.isAbsolute()) return abs;
        } catch (Exception ignore) {}
        try { return archive.resolve(p); } catch (RuntimeException e) { return null; }
    }

    /** 새 발주에 발주서를 만들어 둘 폴더 (화면 안내용) */
    public String poFolderText(LocalDate d) {
        java.nio.file.Path nas = nasYearFolder(d);
        return nas != null ? nas.toString() : "자료방 / " + yearFolder(d);
    }

    /** 같은 공급자로 마지막에 적은 연락처 — 새 발주에서 공급자 이름을 고르면 채워 준다 */
    public Map<String, String> vendorInfo(String name) {
        Map<String, String> m = new HashMap<>();
        if (name == null || name.isBlank()) return m;
        for (DomOrder o : repo.findAllActive()) {                 // 최근 발주부터
            if (!name.trim().equals(o.getVendorName())) continue;
            if (!m.containsKey("tel") && o.getVendorTel() != null) m.put("tel", o.getVendorTel());
            if (!m.containsKey("fax") && o.getVendorFax() != null) m.put("fax", o.getVendorFax());
            if (!m.containsKey("payTerms") && o.getPayTerms() != null) m.put("payTerms", o.getPayTerms());
        }
        return m;
    }
    private static String nz(String s) { return s == null ? "" : s; }
    /** 목록 한 줄 — NO 는 그 해 발주일 순번 (엑셀 A열) */
    public record Line(int no, DomOrder o) {}

    public List<Integer> years() {
        TreeSet<Integer> ys = new TreeSet<>(Comparator.reverseOrder());
        ys.add(LocalDate.now().getYear());
        for (DomOrder o : repo.findAllActive()) if (o.getOrderDate() != null) ys.add(o.getOrderDate().getYear());
        return new ArrayList<>(ys);
    }

    public List<String> vendorNames() { return repo.vendorNames(); }

    /** year 가 null 이면 전체. 결과는 발주일 최근 순 */
    public List<Line> list(Integer year, String category, String q, String state) {
        List<DomOrder> all = new ArrayList<>(repo.findAllActive());
        // NO 매기기 — 해마다 발주일 · 등록 순으로 1부터
        all.sort(Comparator.comparing(DomOrder::getOrderDate, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(DomOrder::getId));
        Map<Long, Integer> no = new HashMap<>();
        Map<Integer, Integer> cnt = new HashMap<>();
        for (DomOrder o : all) {
            int y = o.getOrderDate() == null ? 0 : o.getOrderDate().getYear();
            no.put(o.getId(), cnt.merge(y, 1, Integer::sum));
        }
        String kw = q == null ? "" : q.trim().toLowerCase();
        List<Line> out = new ArrayList<>();
        for (int i = all.size() - 1; i >= 0; i--) {
            DomOrder o = all.get(i);
            if (year != null && (o.getOrderDate() == null ? year != LocalDate.now().getYear() : o.getOrderDate().getYear() != year)) continue;
            if (category != null && !category.isBlank() && !category.equals(o.getCategory())) continue;
            if (state != null && !state.isBlank() && !state.equals(o.state())) continue;
            if (!kw.isEmpty() && !matches(o, kw)) continue;
            out.add(new Line(no.get(o.getId()), o));
        }
        return out;
    }

    private static boolean matches(DomOrder o, String kw) {
        StringBuilder sb = new StringBuilder();
        for (String s : new String[]{o.getOrderNo(), o.getVendorName(), o.getOrderer(), o.getNote(),
                o.getCustomerName(), o.getQuoteNo(), o.getCustomerPo(), o.getDealNo()}) if (s != null) sb.append(s).append(' ');
        for (DomOrderItem it : o.getItems()) if (it.getProduct() != null) sb.append(it.getProduct()).append(' ');
        return sb.toString().toLowerCase().contains(kw);
    }

    public Optional<DomOrder> get(Long id) { return repo.findById(id).filter(o -> o.getDeletedAt() == null); }

    /** 발주번호 제안 — 발주서 양식 관례 「DSS 2026 PO-0918」, 같은 날 두 번째부터 -1, -2 … */
    public String suggestNo(LocalDate d) {
        if (d == null) d = LocalDate.now();
        String base = "DSS " + d.getYear() + " PO-" + String.format("%02d%02d", d.getMonthValue(), d.getDayOfMonth());
        Set<String> used = new HashSet<>();
        for (DomOrder o : repo.findAllActive()) if (o.getOrderNo() != null) used.add(o.getOrderNo().trim());
        if (!used.contains(base)) return base;
        for (int i = 1; ; i++) if (!used.contains(base + "-" + i)) return base + "-" + i;
    }

    /** 화면 값을 발주에 옮긴다 */
    private void apply(DomOrder o, OrderForm f) {
        o.setOrderNo(trim(f.getOrderNo())); o.setOrderDate(f.getOrderDate()); o.setCategory(trim(f.getCategory()));
        o.setVendorName(trim(f.getVendorName())); o.setOrderer(trim(f.getOrderer())); o.setNeedDate(f.getNeedDate());
        o.setArrivalDate(f.getArrivalDate()); o.setNote(trim(f.getNote())); o.setTaxDate(f.getTaxDate());
        o.setRemitDate(f.getRemitDate()); o.setCustomerName(trim(f.getCustomerName())); o.setQuoteNo(trim(f.getQuoteNo()));
        o.setCustomerPo(trim(f.getCustomerPo())); o.setDealNo(trim(f.getDealNo()));
        o.setTitle(trim(f.getTitle())); o.setVendorTel(trim(f.getVendorTel())); o.setVendorFax(trim(f.getVendorFax()));
        o.setShipMethod(trim(f.getShipMethod())); o.setPayTerms(trim(f.getPayTerms()));
        o.setSpecialNote(trim(f.getSpecialNote())); o.setSpecNote(trim(f.getSpecNote()));
        o.setFormType(DomOrder.SET.equals(f.getFormType()) ? DomOrder.SET : DomOrder.NORMAL);
        o.setSetTitle(trim(f.getSetTitle()));
        o.setSetCount(Dates.parseMoney(f.getSetCount()));

        o.getItems().clear();
        int seq = 0;
        for (OrderForm.Item x : f.getItems()) {
            if (x == null || x.isBlank()) continue;
            DomOrderItem it = new DomOrderItem();
            it.setOrder(o); it.setSeq(seq++);
            it.setKind(x.getKind() == null || x.getKind().isBlank() ? DomOrderItem.ITEM : x.getKind());
            it.setNoText(trim(x.getNoText()));
            it.setProduct(lines(x.getProduct()));          // 제품명은 여러 줄로 적을 수 있다
            it.setSpec(trim(x.getSpec()));
            it.setLenM(Dates.parseMoney(x.getLenM()));
            it.setQtyNum(Dates.parseMoney(x.getQtyNum()));
            it.setQtyUnit(trim(x.getQtyUnit()));
            it.setUnitPrice(Dates.parseMoney(x.getUnitPrice()));
            BigDecimal amt = Dates.parseMoney(x.getAmount());
            if (amt == null && it.getQtyNum() != null && it.getUnitPrice() != null)
                amt = it.getQtyNum().multiply(it.getUnitPrice()).setScale(0, RoundingMode.HALF_UP);
            it.setAmount(amt);
            o.getItems().add(it);
        }
    }

    @Transactional
    public DomOrder save(Long id, OrderForm f) {
        DomOrder o = id == null ? new DomOrder() : get(id).orElseThrow(() -> new IllegalArgumentException("없는 발주입니다: " + id));
        LocalDateTime now = LocalDateTime.now();
        if (id == null) { o.setCreatedAt(now); o.setCreatedBy(UserContext.id()); }
        o.setUpdatedAt(now); o.setUpdatedBy(UserContext.id());
        apply(o, f);
        return repo.save(o);
    }

    /*
     * 세트 발주의 「목표 금액 비례 배분」은 걷어냈다 (2026-11-23).
     * 이제 세트 블록의 단가는 그 블록 품목 단가의 합(DomOrder.blockUnit)이고,
     * 금액은 그 합 × 세트 수(DomOrder.totalSet)다. 품목 단가는 손으로 적거나 단가표에서 고른다.
     */

    /** 발주서 결재 승인 · 취소 — 결재 권한이 있어야 한다 */
    @Transactional
    public String approve(Long id, boolean on, ApproverService approvers) {
        DomOrder o = get(id).orElseThrow(() -> new IllegalArgumentException("없는 발주입니다: " + id));
        if (!approvers.canOrderNow())
            throw new IllegalStateException("발주서 결재 권한이 없습니다 — [결재 권한] 화면에서 권한을 받으세요.");
        if (on) {
            o.setApprovedAt(LocalDateTime.now());
            o.setApprovedBy(UserContext.id());
        } else {
            o.setApprovedAt(null);
            o.setApprovedBy(null);
        }
        repo.save(o);
        return on ? "결재했습니다 — " + o.approvedText() : "결재를 취소했습니다.";
    }

    @Transactional
    public void delete(Long id) {
        get(id).ifPresent(o -> { o.setDeletedAt(LocalDateTime.now()); o.setUpdatedBy(UserContext.id()); });
    }

    public static BigDecimal sum(List<Line> lines) {
        return lines.stream().map(l -> l.o().total()).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    // ---------------------------------------------------------------- 엑셀
    private static final String[] HEAD = {"NO.", "DSS 발주서", "발주일", "구분", "제작사", "발주자", "제품명. 제품번호",
            "총금액 (VAT별도)", "희망 납기일", "DSS도착일", "비고", "세금계산서 발행일", "송금일", "고객사", "DSS 견적서", "설비사 PO"};
    private static final int COL_AMT = 7;

    public byte[] excel(List<Line> lines, String title) throws IOException {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet s = wb.createSheet(title);
            DataFormat df = wb.createDataFormat();

            Font bold = wb.createFont(); bold.setBold(true);
            CellStyle titleSt = wb.createCellStyle(); titleSt.setFont(bold); titleSt.setWrapText(true);
            titleSt.setVerticalAlignment(VerticalAlignment.CENTER);
            CellStyle head = border(wb); head.setFont(bold); head.setAlignment(HorizontalAlignment.CENTER);
            head.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex()); head.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            CellStyle txt = border(wb); txt.setWrapText(true); txt.setVerticalAlignment(VerticalAlignment.CENTER);
            CellStyle ctr = border(wb); ctr.setAlignment(HorizontalAlignment.CENTER); ctr.setVerticalAlignment(VerticalAlignment.CENTER);
            CellStyle num = border(wb); num.setDataFormat(df.getFormat("#,##0")); num.setVerticalAlignment(VerticalAlignment.CENTER);
            CellStyle numB = border(wb); numB.setDataFormat(df.getFormat("#,##0")); numB.setFont(bold);

            // 1행: 제목 + 구분 범례 / 합계
            Row r0 = s.createRow(0); r0.setHeightInPoints(48);
            StringBuilder legend = new StringBuilder("국내발주서 (부품 목록)    ");
            for (String k : DomOrder.CATEGORY_KEYS) legend.append(k).append(": ").append(DomOrder.CATEGORIES.get(k)).append("   ");
            Cell t = r0.createCell(1); t.setCellValue(legend.toString().trim()); t.setCellStyle(titleSt);
            s.addMergedRegion(new CellRangeAddress(0, 0, 1, 6));
            Cell tot = r0.createCell(COL_AMT); tot.setCellValue(sum(lines).doubleValue()); tot.setCellStyle(numB);

            Row r1 = s.createRow(1);
            for (int i = 0; i < HEAD.length; i++) { Cell c = r1.createCell(i); c.setCellValue(HEAD[i]); c.setCellStyle(head); }

            // 발주일 순서(오래된 것 위)로 쓴다 — 엑셀 대장과 같은 방향
            List<Line> asc = new ArrayList<>(lines);
            Collections.reverse(asc);
            int r = 2;
            for (Line l : asc) {
                DomOrder o = l.o();
                List<DomOrderItem> items = o.getItems().isEmpty() ? List.of(new DomOrderItem()) : o.getItems();
                int first = r;
                for (int i = 0; i < items.size(); i++) {
                    Row row = s.createRow(r++);
                    for (int c = 0; c < HEAD.length; c++) row.createCell(c).setCellStyle(c == COL_AMT ? num : (c == 6 || c == 10 ? txt : ctr));
                    DomOrderItem it = items.get(i);
                    row.getCell(6).setCellValue(it.line());
                    if (it.getAmount() != null) row.getCell(COL_AMT).setCellValue(it.getAmount().doubleValue());
                    if (i > 0) continue;
                    row.getCell(0).setCellValue(l.no());
                    set(row, 1, o.getOrderNo()); set(row, 2, dot(o.getOrderDate())); set(row, 3, o.getCategory());
                    set(row, 4, o.getVendorName()); set(row, 5, o.getOrderer()); set(row, 8, dot(o.getNeedDate()));
                    set(row, 9, dot(o.getArrivalDate())); set(row, 10, o.getNote()); set(row, 11, dot(o.getTaxDate()));
                    set(row, 12, dot(o.getRemitDate())); set(row, 13, o.getCustomerName()); set(row, 14, o.getQuoteNo());
                    set(row, 15, o.getCustomerPo());
                }
                if (r - first > 1)       // 품목이 여러 줄이면 머리 칸은 세로로 합친다
                    for (int c = 0; c < HEAD.length; c++)
                        if (c != 6 && c != COL_AMT) s.addMergedRegion(new CellRangeAddress(first, r - 1, c, c));
            }
            Row sumRow = s.createRow(r);
            Cell sl = sumRow.createCell(6); sl.setCellValue("합계 (VAT 별도)"); sl.setCellStyle(head);
            Cell sv = sumRow.createCell(COL_AMT); sv.setCellValue(sum(lines).doubleValue()); sv.setCellStyle(numB);

            int[] w = {6, 20, 12, 6, 20, 10, 44, 16, 13, 13, 30, 14, 12, 14, 16, 18};
            for (int i = 0; i < w.length; i++) s.setColumnWidth(i, w[i] * 256);
            s.createFreezePane(0, 2);

            ByteArrayOutputStream out = new ByteArrayOutputStream();
            wb.write(out);
            return out.toByteArray();
        }
    }

    private static CellStyle border(Workbook wb) {
        CellStyle cs = wb.createCellStyle();
        cs.setBorderTop(BorderStyle.THIN); cs.setBorderBottom(BorderStyle.THIN);
        cs.setBorderLeft(BorderStyle.THIN); cs.setBorderRight(BorderStyle.THIN);
        return cs;
    }
    private static void set(Row r, int c, String v) { r.getCell(c).setCellValue(v == null ? "" : v); }
    private static String dot(LocalDate d) { return d == null ? "" : d.format(DOT); }
    private static String trim(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    /** 여러 줄 글(제품명 등) — 줄 바꿈은 그대로 두고 윈도 줄 바꿈만 가지런히 한다 */
    private static String lines(String s) {
        if (s == null || s.isBlank()) return null;
        return s.replace("\r\n", "\n").replace("\r", "\n").trim();
    }
}
