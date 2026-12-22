package kr.co.dss.biz.service;

import kr.co.dss.biz.auth.UserContext;
import kr.co.dss.biz.domain.CsItem;
import kr.co.dss.biz.domain.CsMove;
import kr.co.dss.biz.repo.Repos.CsItemRepo;
import kr.co.dss.biz.repo.Repos.CsMoveRepo;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * CS 재고 관리 — 품목 · 입출고 · 조정(실사) · 엑셀 일괄 등록 / 내보내기.
 * 수량은 품목에 현재값을 두고, 바뀔 때마다 cs_move 에 이력을 남긴다.
 */
@Service
public class CsStockService {
    /** 기본 분류 — 원본 엑셀 시트 순서. 부속 케이블은 RF · 60kW Source/Bias 를 한 분류로 묶고 세부 분류로 나눈다 */
    public static final List<String> CATEGORIES = List.of("부속 케이블",
            "RF SYSTEM 부품", "JUSUNG Cable", "ICD 피팅", "동축케이블");
    /** 부속 케이블의 세부 분류 순서 */
    public static final List<String> CABLE_SUBS = List.of("RF", "60kW Source/Bias");
    public static final List<String> OWNERS = List.of("ICD", "INVENIA", "JUSUNG", "기타", "고장");

    private final CsItemRepo items;
    private final CsMoveRepo moves;

    public CsStockService(CsItemRepo items, CsMoveRepo moves) { this.items = items; this.moves = moves; }

    // ---------------------------------------------------------------- 조회
    /** 분류는 원본 엑셀 시트 순서(CATEGORIES), 새로 만든 분류는 그 뒤 — 분류 안에서는 등록 순서 */
    public List<CsItem> all() {
        List<CsItem> l = new ArrayList<>(items.findAllActive());
        l.sort(Comparator.comparingInt((CsItem i) -> {
                    int k = CATEGORIES.indexOf(i.getCategory());
                    return k < 0 ? CATEGORIES.size() : k;
                }).thenComparing(CsItem::getCategory)
                // 세부 분류끼리 모아서 (부속 케이블: RF 먼저, 그다음 60kW Source/Bias)
                .thenComparingInt(i -> {
                    String s = i.getSubCategory();
                    if (s == null || s.isBlank()) return -1;
                    int k = CABLE_SUBS.indexOf(s);
                    return k < 0 ? CABLE_SUBS.size() : k;
                })
                .thenComparing(i -> i.getSubCategory() == null ? "" : i.getSubCategory())
                .thenComparing(CsItem::getSort).thenComparing(CsItem::getId));
        return l;
    }

    public Optional<CsItem> get(Long id) { return items.findById(id).filter(i -> i.getDeletedAt() == null); }

    /** 분류 — 기본 분류 + 새로 쓴 분류 (등록 순서 유지) */
    public List<String> categories() {
        LinkedHashSet<String> s = new LinkedHashSet<>(CATEGORIES);
        all().forEach(i -> s.add(i.getCategory()));
        return new ArrayList<>(s);
    }

    /** 한 분류 안의 세부 분류 (없으면 빈 목록) — 부속 케이블은 정해진 순서대로 */
    public List<String> subs(String category) {
        LinkedHashSet<String> s = new LinkedHashSet<>();
        all().stream().filter(i -> i.getCategory().equals(category))
                .map(CsItem::getSubCategory).filter(x -> x != null && !x.isBlank())
                .sorted(Comparator.comparingInt(x -> CABLE_SUBS.indexOf(x) < 0 ? CABLE_SUBS.size() : CABLE_SUBS.indexOf(x)))
                .forEach(s::add);
        return new ArrayList<>(s);
    }

    /** 검색어가 있으면 분류를 가리지 않고 모두 찾는다. filter 는 쓰지 않는다 (부족 · 없음 · 미확인 보기를 없앴다) */
    public List<CsItem> list(String category, String sub, String q, String filter) {
        String kw = q == null ? "" : q.trim().toLowerCase();
        boolean searching = !kw.isEmpty();
        return all().stream()
                .filter(i -> searching || category == null || category.isBlank() || category.equals(i.getCategory()))
                .filter(i -> searching || sub == null || sub.isBlank() || sub.equals(i.getSubCategory()))
                .filter(i -> kw.isEmpty() || text(i).contains(kw))
                .toList();
    }

    private static String text(CsItem i) {
        return String.join(" ", nz(i.getCategory()), nz(i.getSubCategory()), nz(i.getName()), nz(i.getPartNo()), nz(i.getSpec()), nz(i.getMaker()),
                nz(i.getOwner()), nz(i.getSerialNo()), nz(i.getLocation()), nz(i.getNote())).toLowerCase();
    }

    public List<CsMove> history(Long itemId) { return moves.findByItemIdOrderByMoveDateDescIdDesc(itemId); }

    public List<CsMove> history(LocalDate from, LocalDate to) { return moves.findBetween(from, to); }

    /** 이력 화면에 품목 이름을 붙이기 위한 맵 (지운 품목 포함) */
    public Map<Long, CsItem> itemMap(Collection<Long> ids) {
        Map<Long, CsItem> m = new HashMap<>();
        items.findAllById(ids).forEach(i -> m.put(i.getId(), i));
        return m;
    }

    // ---------------------------------------------------------------- 입출고
    /**
     * 입고 · 출고는 amount 만큼 더하거나 뺀다. 조정은 amount 를 새 수량(실사 수량)으로 둔다.
     * 출고로 수량이 0 아래로 내려가면 막는다. 수량 미확인 품목은 조정으로 먼저 수량을 정해야 한다.
     * @return 화면 메시지
     */
    @Transactional
    public String move(Long itemId, String kind, BigDecimal amount, LocalDate date, String partner, String dealNo, String memo) {
        CsItem it = get(itemId).orElseThrow(() -> new IllegalArgumentException("없는 품목입니다: " + itemId));
        BigDecimal before = it.getQty();
        if ((CsMove.IN.equals(kind) || CsMove.OUT.equals(kind)) && before == null)
            throw new IllegalStateException("'" + it.getName() + "' 은 수량이 정해지지 않았습니다(" + nz(it.getNote())
                    + "). 먼저 [조정]으로 실제 수량을 넣으세요.");
        if (CsMove.ADJUST.equals(kind) && before != null && amount != null && before.compareTo(amount) == 0)
            return "수량이 같아 바꾸지 않았습니다 — " + label(it) + " " + it.qtyText() + it.unitText();
        String msg = addMove(itemId, kind, amount, date, partner, dealNo, memo);
        return before == null ? msg
                : kind + " " + plain(amount) + " — " + label(it) + " : " + plain(before) + " → "
                  + (it.getQty() == null ? "?" : plain(it.getQty())) + it.unitText();
    }

    /**
     * 이력 한 줄 추가 — 지난 날짜로도 넣을 수 있다. 넣은 뒤 그 품목의 이력을 날짜 순으로 다시 계산한다.
     * 조정(실사)은 qty 가 '그 날의 실제 수량', 입고 · 출고는 '늘거나 줄어든 양' 이다.
     */
    @Transactional
    public String addMove(Long itemId, String kind, BigDecimal qty, LocalDate date, String partner, String dealNo, String memo) {
        CsItem it = get(itemId).orElseThrow(() -> new IllegalArgumentException("없는 품목입니다: " + itemId));
        checkKind(kind);
        if (qty == null || qty.signum() < 0 || (qty.signum() == 0 && !CsMove.ADJUST.equals(kind)))
            throw new IllegalArgumentException("수량을 바르게 넣으세요.");
        if ((CsMove.IN.equals(kind) || CsMove.OUT.equals(kind)) && it.getQty() == null)
            throw new IllegalStateException("'" + it.getName() + "' 은 수량이 정해지지 않았습니다(" + nz(it.getNote())
                    + "). 먼저 [조정]으로 실제 수량을 넣으세요.");
        ensureOpening(it, date == null ? LocalDate.now() : date);
        CsMove m = new CsMove();
        m.setItemId(it.getId());
        m.setMoveDate(date == null ? LocalDate.now() : date);
        m.setKind(kind);
        m.setQty(CsMove.OUT.equals(kind) ? qty.negate() : qty);
        m.setAfterQty(qty);                                 // 조정 · 등록은 '목표 수량', 입·출고는 다시 계산한다
        m.setPartner(t(partner)); m.setDealNo(t(dealNo)); m.setMemo(t(memo));
        m.setCreatedAt(LocalDateTime.now());
        m.setCreatedBy(UserContext.id());
        moves.save(m);
        BigDecimal after = recalc(it);
        return kind + " " + plain(qty) + " — " + label(it) + " : 현재 " + (after == null ? "?" : plain(after)) + it.unitText();
    }

    /** 이력 한 줄 수정 — 수정한 뒤 그 품목의 이력을 다시 계산한다 */
    @Transactional
    public String editMove(Long moveId, String kind, BigDecimal qty, LocalDate date, String partner, String dealNo, String memo) {
        CsMove m = moves.findById(moveId).orElseThrow(() -> new IllegalArgumentException("없는 이력입니다: " + moveId));
        checkKind(kind);
        if (qty == null || qty.signum() < 0 || (qty.signum() == 0 && !CsMove.ADJUST.equals(kind) && !CsMove.INIT.equals(kind)))
            throw new IllegalArgumentException("수량을 바르게 넣으세요.");
        CsItem it = get(m.getItemId()).orElseThrow(() -> new IllegalArgumentException("품목이 지워졌습니다."));
        ensureOpening(it, date == null ? m.getMoveDate() : date);     // 기준 줄이 없으면 지금 수량을 기초 재고로 남긴다
        m.setKind(kind);
        m.setMoveDate(date == null ? m.getMoveDate() : date);
        m.setQty(CsMove.OUT.equals(kind) ? qty.negate() : qty);
        m.setAfterQty(qty);
        m.setPartner(t(partner)); m.setDealNo(t(dealNo)); m.setMemo(t(memo));
        moves.save(m);
        BigDecimal after = recalc(it);
        return "이력을 고쳤습니다 — " + label(it) + " : 현재 " + (after == null ? "?" : plain(after)) + it.unitText();
    }

    /** 이력 한 줄 지우기 — 지운 뒤 그 품목의 이력을 다시 계산한다 */
    @Transactional
    public String deleteMove(Long moveId) {
        CsMove m = moves.findById(moveId).orElseThrow(() -> new IllegalArgumentException("없는 이력입니다: " + moveId));
        Optional<CsItem> it = get(m.getItemId());
        it.ifPresent(x -> ensureOpening(x, m.getMoveDate()));
        moves.delete(m);
        if (it.isEmpty()) return "이력을 지웠습니다 (품목은 이미 지워져 있습니다).";
        BigDecimal after = recalc(it.get());
        return "이력을 지웠습니다 — " + label(it.get()) + " : 현재 " + (after == null ? "?" : plain(after)) + it.get().unitText();
    }

    /**
     * 수량의 기준이 되는 줄(등록 · 조정)이 하나도 없으면, 지금 수량에서 남은 이력의 변동을 뺀 값을
     * '등록(기초 재고)' 한 줄로 남긴다. 이력 초기화 뒤에도 현재 수량이 그대로 이어지게 하는 장치다.
     * @param atLeast 이 날짜보다 앞(또는 같은 날)에 둬야 한다
     */
    private void ensureOpening(CsItem it, LocalDate atLeast) {
        if (it.getQty() == null) return;                      // 수량 미확인 품목은 조정으로 먼저 정한다
        List<CsMove> list = moves.findByItemIdOrderByMoveDateDescIdDesc(it.getId());
        if (list.stream().anyMatch(x -> CsMove.INIT.equals(x.getKind()) || CsMove.ADJUST.equals(x.getKind()))) return;
        BigDecimal net = list.stream().map(x -> x.getQty() == null ? BigDecimal.ZERO : x.getQty())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal opening = it.getQty().subtract(net);
        if (opening.signum() < 0) opening = BigDecimal.ZERO;
        LocalDate d = atLeast;
        for (CsMove x : list) if (x.getMoveDate().isBefore(d)) d = x.getMoveDate();
        CsMove m = new CsMove();
        m.setItemId(it.getId()); m.setMoveDate(d); m.setKind(CsMove.INIT);
        m.setQty(opening); m.setBeforeQty(null); m.setAfterQty(opening);
        m.setMemo("기초 재고 (이력 이전 수량)");
        m.setCreatedAt(LocalDateTime.now()); m.setCreatedBy(UserContext.id());
        moves.save(m);
    }

    /**
     * 한 품목의 이력을 날짜(같은 날은 입력 순) 순서로 다시 계산한다.
     * 등록 · 조정은 그 줄의 수량을 '그때의 실제 수량' 으로 보고, 입고 · 출고는 앞 수량에 더하거나 뺀다.
     * 중간에 수량이 음수가 되면 바꾸지 않고 막는다(트랜잭션 되돌림).
     * @return 마지막 수량 (이력이 없으면 null)
     */
    @Transactional
    public BigDecimal recalc(CsItem it) {
        List<CsMove> list = new ArrayList<>(moves.findByItemIdOrderByMoveDateDescIdDesc(it.getId()));
        list.sort(Comparator.comparing(CsMove::getMoveDate).thenComparing(CsMove::getId));
        BigDecimal run = null;
        for (CsMove m : list) {
            BigDecimal before = run, after;
            if (CsMove.INIT.equals(m.getKind()) || CsMove.ADJUST.equals(m.getKind())) {
                after = m.getAfterQty() == null ? BigDecimal.ZERO : m.getAfterQty();
            } else {
                BigDecimal base = before == null ? BigDecimal.ZERO : before;
                BigDecimal amt = m.getQty() == null ? BigDecimal.ZERO : m.getQty().abs();
                after = CsMove.IN.equals(m.getKind()) ? base.add(amt) : base.subtract(amt);
                if (after.signum() < 0)
                    throw new IllegalStateException(m.getMoveDate() + " " + m.getKind() + " " + plain(amt)
                            + " 에서 재고가 " + plain(after) + " (음수)가 됩니다 — 수량 · 날짜를 다시 확인하세요.");
            }
            m.setBeforeQty(before);
            m.setAfterQty(after);
            m.setQty(before == null ? after : after.subtract(before));
            moves.save(m);
            run = after;
        }
        it.setQty(run);
        touch(it);
        items.save(it);
        return run;
    }

    private static void checkKind(String kind) {
        if (!List.of(CsMove.IN, CsMove.OUT, CsMove.ADJUST, CsMove.INIT).contains(kind))
            throw new IllegalArgumentException("알 수 없는 구분: " + kind);
    }

    // ---------------------------------------------------------------- 품목 저장
    /** 새 품목이면 처음 수량을 '등록' 이력으로 남긴다. 기존 품목의 수량은 여기서 바꾸지 않는다 (입출고 · 조정으로만) */
    @Transactional
    public CsItem save(Long id, CsItem in, BigDecimal initialQty) {
        CsItem it = id == null ? new CsItem() : get(id).orElseThrow(() -> new IllegalArgumentException("없는 품목입니다: " + id));
        if (t(in.getName()) == null) throw new IllegalArgumentException("모델 / 품명을 넣으세요.");
        if (t(in.getCategory()) == null) throw new IllegalArgumentException("분류를 고르세요.");
        it.setCategory(t(in.getCategory())); it.setSubCategory(t(in.getSubCategory())); it.setName(t(in.getName())); it.setPartNo(t(in.getPartNo()));
        it.setSpec(t(in.getSpec())); it.setMaker(t(in.getMaker())); it.setUnit(t(in.getUnit()));
        it.setOwner(t(in.getOwner())); it.setSerialNo(t(in.getSerialNo()));
        it.setLocation(t(in.getLocation())); it.setNote(t(in.getNote()));
        if (id == null) {
            it.setCreatedAt(LocalDateTime.now()); it.setCreatedBy(UserContext.id());
            it.setSort(all().stream().filter(x -> x.getCategory().equals(it.getCategory())).mapToInt(CsItem::getSort).max().orElse(0) + 1);
            it.setQty(initialQty);
        }
        touch(it);
        CsItem saved = items.save(it);
        if (id == null) initMove(saved, "품목 등록");
        return saved;
    }

    @Transactional
    public void delete(Long id) {
        get(id).ifPresent(i -> { i.setDeletedAt(LocalDateTime.now()); touch(i); });
    }

    private void initMove(CsItem it, String memo) {
        CsMove m = new CsMove();
        m.setItemId(it.getId()); m.setMoveDate(LocalDate.now()); m.setKind(CsMove.INIT);
        m.setQty(it.getQty() == null ? BigDecimal.ZERO : it.getQty());
        m.setBeforeQty(null); m.setAfterQty(it.getQty()); m.setMemo(memo);
        m.setCreatedAt(LocalDateTime.now()); m.setCreatedBy(UserContext.id());
        moves.save(m);
    }

    // ---------------------------------------------------------------- 엑셀
    /** 일괄 등록 양식 칸 — 첫 줄 제목, 둘째 줄부터 품목 */
    public static final List<String> COLS = List.of("분류", "세부분류", "모델/품명", "품번", "길이/규격", "제조사", "수량", "단위",
            "소유", "S/N", "보관위치", "비고");

    public byte[] template() throws IOException {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet s = wb.createSheet("CS재고 일괄등록");
            header(wb, s);
            Row r = s.createRow(1);
            String[] ex = {"부속 케이블", "RF", "Interface Cable B", "KR16840YA598", "25m", "", "34", "개", "", "", "A동 선반1", "예시 줄 — 지우고 쓰세요"};
            for (int i = 0; i < ex.length; i++) r.createCell(i).setCellValue(ex[i]);
            widths(s);
            return bytes(wb);
        }
    }

    public record ImportResult(int added, int skipped, List<String> messages) {}

    /**
     * 일괄 등록 — 제목 줄의 칸 이름으로 찾아 읽는다. 수량 칸에 '多' 처럼 숫자가 아닌 값이 있으면 수량 미확인으로 두고 비고에 적는다.
     * 같은 분류 · 모델 · 품번 · 길이 · S/N 품목이 이미 있으면 그 개수만큼 건너뛴다 (두 번 올려도 겹치지 않게).
     * 파일 안에 똑같은 줄이 여러 개면 — 예: 낱개로 관리하는 같은 규격 동축케이블 — 모두 따로 등록한다.
     */
    @Transactional
    public ImportResult importXlsx(InputStream in) throws IOException {
        List<String> msg = new ArrayList<>();
        int added = 0, skipped = 0;
        Map<String, Integer> exist = new HashMap<>();                   // 이미 있는 품목 — 키별 개수
        all().forEach(i -> exist.merge(key(i.getCategory(), i.getName(), i.getPartNo(), i.getSpec(), i.getSerialNo()), 1, Integer::sum));
        DataFormatter fmt = new DataFormatter();
        try (Workbook wb = WorkbookFactory.create(in)) {
            Sheet s = wb.getSheetAt(0);
            Row h = s.getRow(s.getFirstRowNum());
            if (h == null) throw new IllegalArgumentException("빈 파일입니다.");
            Map<String, Integer> col = new HashMap<>();
            for (Cell c : h) col.put(fmt.formatCellValue(c).replace(" ", "").trim(), c.getColumnIndex());
            for (String need : List.of("분류", "모델/품명"))
                if (!col.containsKey(need)) throw new IllegalArgumentException("제목 줄에 '" + need + "' 칸이 없습니다. [양식 받기]로 받은 양식을 쓰세요.");
            Map<String, Integer> sortNext = new HashMap<>();
            all().forEach(i -> sortNext.merge(i.getCategory(), i.getSort() + 1, Math::max));
            for (int r = h.getRowNum() + 1; r <= s.getLastRowNum(); r++) {
                Row row = s.getRow(r);
                if (row == null) continue;
                java.util.function.Function<String, String> v = k -> {
                    Integer ci = col.get(k.replace(" ", ""));
                    if (ci == null) return null;
                    String x = fmt.formatCellValue(row.getCell(ci)).trim();
                    return x.isEmpty() ? null : x;
                };
                String cat = v.apply("분류"), name = v.apply("모델/품명");
                if (cat == null && name == null) continue;
                if (cat == null || name == null) { msg.add((r + 1) + "행: 분류 · 모델/품명이 비어 건너뜀"); skipped++; continue; }
                String k = key(cat, name, v.apply("품번"), v.apply("길이/규격"), v.apply("S/N"));
                if (exist.getOrDefault(k, 0) > 0) { exist.merge(k, -1, Integer::sum); skipped++; continue; }
                CsItem it = new CsItem();
                it.setCategory(cat); it.setSubCategory(v.apply("세부분류")); it.setName(name);
                it.setPartNo(v.apply("품번")); it.setSpec(v.apply("길이/규격"));
                it.setMaker(v.apply("제조사")); it.setUnit(v.apply("단위")); it.setOwner(v.apply("소유"));
                it.setSerialNo(v.apply("S/N")); it.setLocation(v.apply("보관위치"));
                String note = v.apply("비고");
                String q = v.apply("수량");
                BigDecimal qty = num(q);
                if (q != null && qty == null) note = (note == null ? "" : note + " / ") + "원본 수량: " + q;
                it.setQty(qty);
                it.setNote(note);
                it.setSort(sortNext.merge(cat, 1, Integer::sum));
                it.setCreatedAt(LocalDateTime.now()); it.setCreatedBy(UserContext.id());
                touch(it);
                initMove(items.save(it), "엑셀 일괄 등록");
                added++;
            }
        }
        return new ImportResult(added, skipped, msg);
    }

    /** 현재 재고 (분류 · 품목 · 수량) + 입출고 이력 */
    public byte[] export(List<CsItem> list, List<CsMove> hist) throws IOException {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet s = wb.createSheet("CS 재고");
            header(wb, s);
            int r = 1;
            for (CsItem i : list) {
                Row row = s.createRow(r++);
                String[] v = {i.getCategory(), nz(i.getSubCategory()), i.getName(), nz(i.getPartNo()), nz(i.getSpec()), nz(i.getMaker()), null, nz(i.getUnit()),
                        nz(i.getOwner()), nz(i.getSerialNo()), nz(i.getLocation()), nz(i.getNote())};
                for (int c = 0; c < v.length; c++) if (v[c] != null) row.createCell(c).setCellValue(v[c]);
                if (i.getQty() != null) row.createCell(6).setCellValue(i.getQty().doubleValue());
            }
            widths(s);
            s.createFreezePane(0, 1);

            Sheet h = wb.createSheet("입출고 이력");
            String[] hh = {"날짜", "구분", "분류", "세부분류", "모델/품명", "품번", "길이/규격", "변동", "이전", "이후", "거래처·사이트", "관련 번호", "메모", "입력자", "입력 시각"};
            Row hr = h.createRow(0);
            CellStyle hs = headStyle(wb);
            for (int c = 0; c < hh.length; c++) { Cell x = hr.createCell(c); x.setCellValue(hh[c]); x.setCellStyle(hs); }
            Map<Long, CsItem> im = itemMap(hist.stream().map(CsMove::getItemId).toList());
            r = 1;
            for (CsMove m : hist) {
                CsItem i = im.get(m.getItemId());
                Row row = h.createRow(r++);
                String[] v = {m.getMoveDate().toString(), m.getKind(), i == null ? "" : i.getCategory(), i == null ? "" : nz(i.getSubCategory()),
                        i == null ? "(삭제된 품목)" : i.getName(),
                        i == null ? "" : nz(i.getPartNo()), i == null ? "" : nz(i.getSpec()), m.qtyText(), m.beforeText(), m.afterText(),
                        nz(m.getPartner()), nz(m.getDealNo()), nz(m.getMemo()), nz(m.getCreatedBy()), m.getCreatedAt() == null ? "" : m.getCreatedAt().toString().replace('T', ' ')};
                for (int c = 0; c < v.length; c++) row.createCell(c).setCellValue(v[c]);
            }
            int[] w = {11, 6, 16, 14, 26, 18, 16, 7, 7, 7, 16, 14, 30, 10, 18};
            for (int c = 0; c < w.length; c++) h.setColumnWidth(c, w[c] * 256);
            return bytes(wb);
        }
    }

    // ---------------------------------------------------------------- 도우미
    private static void header(Workbook wb, Sheet s) {
        Row r = s.createRow(0);
        CellStyle st = headStyle(wb);
        for (int i = 0; i < COLS.size(); i++) { Cell c = r.createCell(i); c.setCellValue(COLS.get(i)); c.setCellStyle(st); }
    }
    private static CellStyle headStyle(Workbook wb) {
        CellStyle st = wb.createCellStyle();
        Font f = wb.createFont(); f.setBold(true); st.setFont(f);
        st.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex()); st.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        return st;
    }
    private static CellStyle fill(Workbook wb, IndexedColors c) {
        CellStyle cs = wb.createCellStyle();
        cs.setFillForegroundColor(c.getIndex()); cs.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        return cs;
    }
    private static void widths(Sheet s) {
        int[] w = {16, 16, 28, 20, 18, 12, 7, 6, 10, 16, 14, 40};
        for (int i = 0; i < w.length; i++) s.setColumnWidth(i, w[i] * 256);
    }
    private static byte[] bytes(Workbook wb) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        wb.write(out);
        return out.toByteArray();
    }

    private static final Pattern NUM = Pattern.compile("^(-?\\d+(?:\\.\\d+)?)\\s*(개|게|ea|EA|set|SET|세트)?$");
    /** "34" · "34개" · "189ea" → 숫자, "-" → 0, 그 밖(多 등) → null */
    public static BigDecimal num(String s) {
        if (s == null) return null;
        String x = s.replace(",", "").trim();
        if (x.isEmpty()) return null;
        if (x.equals("-") || x.equals("－")) return BigDecimal.ZERO;
        Matcher m = NUM.matcher(x);
        return m.matches() ? new BigDecimal(m.group(1)) : null;
    }
    private static String key(String... parts) {
        StringBuilder sb = new StringBuilder();
        for (String p : parts) sb.append(p == null ? "" : p.trim().toLowerCase()).append('|');
        return sb.toString();
    }
    private void touch(CsItem it) { it.setUpdatedAt(LocalDateTime.now()); it.setUpdatedBy(UserContext.id()); }
    public static String label(CsItem i) {
        return String.join(" ", List.of(nz(i.getName()), nz(i.getPartNo()), nz(i.getSpec())).stream().filter(x -> !x.isBlank()).toList());
    }
    private static String plain(BigDecimal v) { return v.stripTrailingZeros().toPlainString(); }
    private static String nz(String s) { return s == null ? "" : s; }
    private static String t(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
