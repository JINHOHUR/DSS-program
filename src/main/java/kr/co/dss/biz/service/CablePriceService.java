package kr.co.dss.biz.service;

import kr.co.dss.biz.auth.UserContext;
import kr.co.dss.biz.domain.CablePrice;
import kr.co.dss.biz.domain.CablePriceLen;
import kr.co.dss.biz.repo.Repos.CablePriceRepo;
import org.apache.poi.ss.usermodel.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 부속케이블 단가표 — 「(주)HTC_ DSS _ 부속케이블 단가표」 엑셀을 읽어 둔다.
 * 발주서 품목 줄에서 품명을 고르고 길이를 적으면 그 길이의 단가를 찾아 준다.
 */
@Service
public class CablePriceService {
    private final CablePriceRepo repo;
    private final SettingService settings;

    public CablePriceService(CablePriceRepo repo, SettingService settings) {
        this.repo = repo; this.settings = settings;
    }

    public List<CablePrice> all() { return repo.findAllSorted(); }

    public boolean isEmpty() { return repo.count() == 0; }

    public Path file() {
        String p = settings.cablePriceFile();
        return p == null || p.isBlank() ? null : Paths.get(p);
    }

    /** 품명(또는 "품명 (도면번호)") 과 길이로 단가를 찾는다 */
    public BigDecimal price(String name, BigDecimal lenM) {
        CablePrice p = find(name);
        return p == null ? null : p.priceOf(lenM);
    }

    /**
     * 품명(또는 "품명 (도면번호)" · 도면번호)으로 단가표 줄을 찾는다.
     * <b>품명이 먼저</b>다 — 도면번호가 같은 줄이 여럿이면(HTC 표와 제작처 표에 같은 도면이 있을 때)
     * 제작처가 준 표(HTC 외)를 먼저 쓴다. 지금 받은 단가표가 더 최신이기 때문이다.
     */
    public CablePrice find(String name) {
        if (name == null || name.isBlank()) return null;
        String k = norm(name);
        List<CablePrice> all = all();
        for (CablePrice p : all)                                        // 1) 품명 · "품명 (도면번호)"
            if (norm(p.getName()).equals(k) || norm(p.label()).equals(k)) return p;
        CablePrice byDraw = null;                                       // 2) 도면번호
        for (CablePrice p : all) {
            if (p.getDrawingNo() == null || !norm(p.getDrawingNo()).equals(k)) continue;
            if (byDraw == null || (byDraw.isFromExcel() && !p.isFromExcel())) byDraw = p;
        }
        return byDraw;
    }

    private static String norm(String s) { return s == null ? "" : s.replaceAll("\\s+", "").toLowerCase(); }

    /** 화면(JS)에 넘기는 단가표 — [{name,label,drawing,maker,lens:[[길이,단가],…]},…] */
    public String json() {
        StringBuilder sb = new StringBuilder("[");
        for (CablePrice p : all()) {
            if (sb.length() > 1) sb.append(',');
            sb.append("{\"name\":").append(q(p.getName()))
              .append(",\"label\":").append(q(p.label()))
              .append(",\"drawing\":").append(q(p.getDrawingNo()))
              .append(",\"maker\":").append(q(p.getMaker()))
              .append(",\"source\":").append(q(p.sourceText()))
              .append(",\"lens\":[");
            boolean first = true;
            for (CablePriceLen l : p.getLens()) {
                if (l.getLenM() == null || l.getUnitPrice() == null) continue;
                if (!first) sb.append(',');
                first = false;
                sb.append('[').append(l.getLenM().stripTrailingZeros().toPlainString())
                  .append(',').append(l.getUnitPrice().stripTrailingZeros().toPlainString()).append(']');
            }
            sb.append("]}");
        }
        return sb.append(']').toString();
    }

    private static String q(String s) {
        if (s == null) return "\"\"";
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ") + "\"";
    }

    // ---------------------------------------------------------------- 엑셀 가져오기
    public record ImportResult(int items, int prices, List<String> messages) {}

    @Transactional
    public ImportResult importFile() throws IOException {
        Path f = file();
        if (f == null) throw new IllegalStateException("설정에 단가표 엑셀 경로가 없습니다. [설정] 에서 넣어 주세요.");
        if (!Files.isRegularFile(f)) throw new IllegalStateException("단가표 엑셀을 찾을 수 없습니다: " + f);
        try (InputStream in = Files.newInputStream(f)) { return importXlsx(in); }
    }

    private static final Pattern LEN = Pattern.compile("^\\s*(\\d+(?:\\.\\d+)?)\\s*[mM]\\s*$");

    /**
     * 제목줄에서 「품명」 칸과 길이 칸(0.5M · 1M … 40M)을 찾아 읽는다.
     * 품명이 빈 줄(구분 제목 줄)과 단가가 하나도 없는 줄은 건너뛴다.
     * 같은 품명이 또 나오면 뒷 줄도 따로 넣는다 (가동/일반 · MOQ 같은 변형).
     */
    @Transactional
    public ImportResult importXlsx(InputStream in) throws IOException {
        List<String> msg = new ArrayList<>();
        DataFormatter fmt = new DataFormatter();
        List<CablePrice> made = new ArrayList<>();
        int lenCols;
        try (Workbook wb = WorkbookFactory.create(in)) {
            Sheet sh = wb.getSheetAt(0);
            int head = -1, cName = -1, cDraw = -1, cMaker = -1, cFreq = -1, cNote = -1;
            Map<Integer, BigDecimal> lens = new LinkedHashMap<>();         // 칸 번호 → 길이(m)
            for (int r = sh.getFirstRowNum(); r <= Math.min(sh.getLastRowNum(), 10) && head < 0; r++) {
                Row row = sh.getRow(r);
                if (row == null) continue;
                for (Cell c : row)
                    if ("품명".equals(fmt.formatCellValue(c).replace(" ", "").trim())) {
                        head = r; cName = c.getColumnIndex();
                    }
                if (head < 0) continue;
                for (Cell c : row) {
                    String v = fmt.formatCellValue(c).trim();
                    String k = v.replace(" ", "");
                    int i = c.getColumnIndex();
                    if ("도면번호".equals(k)) cDraw = i;
                    else if ("발주빈도수".equals(k)) cFreq = i;
                    else if ("비고".equals(k)) cNote = i;
                    else {
                        Matcher m = LEN.matcher(v);
                        if (m.matches()) lens.put(i, new BigDecimal(m.group(1)));
                    }
                }
                if (cDraw >= 0) cMaker = cDraw + 1;                        // 도면번호 다음 칸 = 구분 · 제작처
            }
            if (head < 0) throw new IllegalArgumentException("제목줄('품명')을 찾지 못했습니다 — 단가표 양식이 맞는지 확인하세요.");
            if (lens.isEmpty()) throw new IllegalArgumentException("길이 칸(0.5M · 1M … )을 찾지 못했습니다.");
            lenCols = lens.size();

            int sort = 0;
            for (int r = head + 1; r <= sh.getLastRowNum(); r++) {
                Row row = sh.getRow(r);
                if (row == null) continue;
                String name = text(row, cName, fmt);
                if (name == null || "단가".equals(name)) continue;          // 구분 제목 줄 · 둘째 제목 줄
                CablePrice p = new CablePrice();
                p.setName(name);
                p.setDrawingNo(text(row, cDraw, fmt));
                p.setMaker(text(row, cMaker, fmt));
                p.setFreq(text(row, cFreq, fmt));
                p.setNote(text(row, cNote, fmt));
                p.setSort(++sort);
                p.setSource("HTC");
                p.setCreatedAt(LocalDateTime.now());
                p.setCreatedBy(UserContext.id());
                for (Map.Entry<Integer, BigDecimal> e : lens.entrySet()) {
                    BigDecimal v = num(row, e.getKey(), fmt);
                    if (v == null || v.signum() <= 0) continue;
                    CablePriceLen l = new CablePriceLen();
                    l.setPrice(p); l.setLenM(e.getValue()); l.setUnitPrice(v);
                    p.getLens().add(l);
                }
                if (p.getLens().isEmpty()) { sort--; continue; }           // 단가가 없는 줄은 버린다
                made.add(p);
            }
        }
        if (made.isEmpty()) throw new IllegalArgumentException("읽을 품명이 없습니다 — 단가표 양식을 확인하세요.");
        // 단가표 엑셀에서 온 줄만 바꾼다 — 따로 넣어 둔 제작처 단가(용진일렉콤 …)는 그대로 둔다
        repo.deleteAll(repo.findBySource("HTC"));
        repo.saveAll(made);
        int cnt = made.stream().mapToInt(p -> p.getLens().size()).sum();
        msg.add("길이 " + lenCols + "종 (" + made.get(0).lenText() + ")");
        return new ImportResult(made.size(), cnt, msg);
    }

    private static String text(Row row, int c, DataFormatter fmt) {
        if (c < 0) return null;
        Cell x = row.getCell(c);
        if (x == null) return null;
        String v = fmt.formatCellValue(x).replaceAll("\\s+", " ").trim();
        return v.isEmpty() ? null : v;
    }

    private static BigDecimal num(Row row, int c, DataFormatter fmt) {
        if (c < 0) return null;
        Cell x = row.getCell(c);
        if (x == null) return null;
        try {
            if (x.getCellType() == CellType.NUMERIC) return BigDecimal.valueOf(x.getNumericCellValue());
            if (x.getCellType() == CellType.FORMULA && x.getCachedFormulaResultType() == CellType.NUMERIC)
                return BigDecimal.valueOf(x.getNumericCellValue());
        } catch (Exception ignore) { }
        String v = fmt.formatCellValue(x).replace(",", "").replace("원", "").trim();
        if (v.isEmpty()) return null;
        try { return new BigDecimal(v); } catch (NumberFormatException e) { return null; }
    }
}
