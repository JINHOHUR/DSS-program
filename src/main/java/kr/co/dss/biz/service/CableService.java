package kr.co.dss.biz.service;

import kr.co.dss.biz.auth.UserContext;
import kr.co.dss.biz.domain.Cable;
import kr.co.dss.biz.domain.DomOrder;
import kr.co.dss.biz.repo.Repos.CableRepo;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

/**
 * 케이블 발주 진행 — 고객 요청 접수 → 견적 제출 → 고객 P.O → 제작사 발주 → 입고·검사 → 납품·정산.
 * 관리 번호는 케이블 견적번호. 제작사 발주는 국내 발주 대장(DomOrder) 건을 연결해 쓴다.
 */
@Service
public class CableService {
    private final CableRepo repo;
    private final DomOrderService orders;

    public CableService(CableRepo repo, DomOrderService orders) { this.repo = repo; this.orders = orders; }

    public List<Cable> all() { return repo.findAllActive(); }

    public Optional<Cable> get(Long id) { return repo.findById(id).filter(c -> c.getDeletedAt() == null); }

    /** 단계별 '지금 해야 할 건' 수 — 카드에 쓴다 */
    public int[] stepCounts() {
        int[] n = new int[Cable.STEPS.size()];
        for (Cable c : all()) {
            if (c.isClosed()) continue;
            Integer s = c.nextStep();
            if (s != null) n[s]++;
        }
        return n;
    }

    /** 목록 — step: "" 전체, "진행중", "완료", 또는 "0".."5" (그 단계를 해야 할 건) */
    public List<Cable> list(String step, String customer, String q) {
        String kw = q == null ? "" : q.trim().toLowerCase();
        return all().stream()
                .filter(c -> match(c, step))
                .filter(c -> customer == null || customer.isBlank() || customer.equals(c.getCustomer()))
                .filter(c -> kw.isEmpty() || text(c).contains(kw))
                .sorted(Comparator
                        .comparing((Cable c) -> c.isClosed() ? 1 : 0)
                        .thenComparing(c -> c.dueDate() == null ? LocalDate.MAX : c.dueDate())
                        .thenComparing(c -> c.getQuoteNo() == null ? "" : c.getQuoteNo(), Comparator.reverseOrder()))
                .toList();
    }

    private static boolean match(Cable c, String step) {
        if (step == null || step.isBlank() || "전체".equals(step)) return true;
        if ("진행중".equals(step)) return !c.isClosed() && c.getDeliveryDate() == null;
        if ("완료".equals(step)) return c.isClosed() || c.getDeliveryDate() != null;
        try {
            int n = Integer.parseInt(step.trim());
            return !c.isClosed() && Objects.equals(c.nextStep(), n);
        } catch (NumberFormatException e) { return true; }
    }

    private static String text(Cable c) {
        return String.join(" ", nz(c.getQuoteNo()), nz(c.getCustomer()), nz(c.getSite()), nz(c.getProduct()),
                nz(c.getSpec()), nz(c.getPoNo()), nz(c.getVendorName()), nz(c.getOwner()), nz(c.getNote()))
                .toLowerCase();
    }

    public List<String> customers() {
        return all().stream().map(Cable::getCustomer).filter(x -> x != null && !x.isBlank())
                .distinct().sorted().toList();
    }

    /** 견적번호 제안 — 「DSS-C-2026-001」 (올해 건 다음 번호) */
    public String suggestNo(LocalDate d) {
        int y = (d == null ? LocalDate.now() : d).getYear();
        String prefix = "DSS-C-" + y + "-";
        int max = 0;
        for (Cable c : all()) {
            String no = c.getQuoteNo();
            if (no == null || !no.startsWith(prefix)) continue;
            try { max = Math.max(max, Integer.parseInt(no.substring(prefix.length()).trim())); } catch (Exception ignore) {}
        }
        return prefix + String.format("%03d", max + 1);
    }

    // ---------------------------------------------------------------- 저장
    @Transactional
    public Cable save(Long id, Cable in) {
        Cable c = id == null ? new Cable() : get(id).orElseThrow(() -> new IllegalArgumentException("없는 건입니다: " + id));
        if (t(in.getQuoteNo()) == null) throw new IllegalArgumentException("케이블 견적번호를 넣으세요.");
        String no = t(in.getQuoteNo());
        for (Cable x : all())
            if (no.equalsIgnoreCase(nz(x.getQuoteNo()).trim()) && !x.getId().equals(id))
                throw new IllegalArgumentException("같은 케이블 견적번호가 이미 있습니다: " + no);
        c.setQuoteNo(no);
        c.setStatus(t(in.getStatus()) == null ? "진행중" : in.getStatus().trim());
        c.setRequestDate(in.getRequestDate()); c.setCustomer(t(in.getCustomer())); c.setSite(t(in.getSite()));
        c.setProduct(t(in.getProduct())); c.setSpec(t(in.getSpec()));
        c.setQtyNum(in.getQtyNum()); c.setQtyUnit(t(in.getQtyUnit())); c.setNeedDate(in.getNeedDate());
        c.setQuoteDate(in.getQuoteDate()); c.setQuoteAmount(in.getQuoteAmount());
        c.setPoNo(t(in.getPoNo())); c.setPoDate(in.getPoDate()); c.setOrderAmount(in.getOrderAmount());
        c.setOrderId(in.getOrderId()); c.setVendorName(t(in.getVendorName())); c.setOrderDate(in.getOrderDate());
        c.setArrivalDate(in.getArrivalDate()); c.setArrivalQty(in.getArrivalQty()); c.setCheckNote(t(in.getCheckNote()));
        c.setDeliveryDate(in.getDeliveryDate()); c.setTaxDate(in.getTaxDate());
        c.setOwner(t(in.getOwner()) == null ? UserContext.id() : t(in.getOwner()));
        c.setNote(t(in.getNote()));
        // 연결한 국내 발주에서 제작사 · 발주일을 가져와 채운다
        if (c.getOrderId() != null) {
            orders.get(c.getOrderId()).ifPresent(o -> {
                if (c.getVendorName() == null) c.setVendorName(o.getVendorName());
                if (c.getOrderDate() == null) c.setOrderDate(o.getOrderDate());
                if (c.getArrivalDate() == null && o.getArrivalDate() != null) c.setArrivalDate(o.getArrivalDate());
            });
        }
        if (c.getDeliveryDate() != null && "진행중".equals(c.getStatus())) c.setStatus("완료");
        if (id == null) { c.setCreatedAt(LocalDateTime.now()); c.setCreatedBy(UserContext.id()); }
        touch(c);
        return repo.save(c);
    }

    @Transactional
    public void delete(Long id) {
        get(id).ifPresent(c -> { c.setDeletedAt(LocalDateTime.now()); touch(c); repo.save(c); });
    }

    /** 한 단계만 날짜를 찍어 넘긴다 (목록의 [다음 단계] 버튼) */
    @Transactional
    public String advance(Long id, LocalDate when) {
        Cable c = get(id).orElseThrow(() -> new IllegalArgumentException("없는 건입니다: " + id));
        Integer s = c.nextStep();
        if (s == null) return "이미 모든 단계가 끝났습니다 — " + c.getQuoteNo();
        LocalDate d = when == null ? LocalDate.now() : when;
        switch (s) {
            case 0 -> c.setRequestDate(d);
            case 1 -> c.setQuoteDate(d);
            case 2 -> c.setPoDate(d);
            case 3 -> c.setOrderDate(d);
            case 4 -> c.setArrivalDate(d);
            case 5 -> { c.setDeliveryDate(d); c.setStatus("완료"); }
            default -> { }
        }
        touch(c);
        repo.save(c);
        return s + ". " + Cable.STEPS.get(s) + " 를 " + d + " 로 표시했습니다 — " + c.getQuoteNo()
                + " (다음: " + c.nextText() + ")";
    }

    private void touch(Cable c) { c.setUpdatedAt(LocalDateTime.now()); c.setUpdatedBy(UserContext.id()); }

    /** 연결할 수 있는 국내 발주 건 (최근 것부터) */
    public List<DomOrder> linkable() {
        return orders.list(null, null, null, null).stream().map(DomOrderService.Line::o).limit(300).toList();
    }

    public Optional<DomOrder> order(Cable c) {
        return c.getOrderId() == null ? Optional.empty() : orders.get(c.getOrderId());
    }

    // ---------------------------------------------------------------- 엑셀
    public byte[] excel(List<Cable> rows) throws IOException {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet s = wb.createSheet("케이블 발주 진행");
            CellStyle head = wb.createCellStyle();
            Font hf = wb.createFont(); hf.setBold(true); head.setFont(hf);
            head.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
            head.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            CellStyle late = fill(wb, IndexedColors.ROSE), soon = fill(wb, IndexedColors.LEMON_CHIFFON),
                    ok = fill(wb, IndexedColors.LIGHT_GREEN);
            String[] h = {"케이블 견적번호", "상태", "진척", "다음 단계", "고객처", "사이트", "품명", "사양", "수량",
                    "요청 접수일", "필요시기", "견적일", "견적금액", "P.O 번호", "수주일", "수주금액",
                    "제작사", "발주일", "DSS 발주번호", "입고일", "입고수량", "검사", "납품일", "세금계산서", "담당", "비고"};
            Row hr = s.createRow(0);
            for (int i = 0; i < h.length; i++) { Cell c = hr.createCell(i); c.setCellValue(h[i]); c.setCellStyle(head); }
            int r = 1;
            for (Cable c : rows) {
                Row row = s.createRow(r++);
                String orderNo = order(c).map(DomOrder::getOrderNo).orElse("");
                String[] v = {nz(c.getQuoteNo()), nz(c.getStatus()), c.progress(), c.nextText(), nz(c.getCustomer()),
                        nz(c.getSite()), nz(c.getProduct()), nz(c.getSpec()), c.qtyText(),
                        Dates.iso(c.getRequestDate()), Dates.iso(c.getNeedDate()),
                        Dates.iso(c.getQuoteDate()), Dates.money(c.getQuoteAmount()),
                        nz(c.getPoNo()), Dates.iso(c.getPoDate()), Dates.money(c.getOrderAmount()),
                        nz(c.getVendorName()), Dates.iso(c.getOrderDate()), orderNo,
                        Dates.iso(c.getArrivalDate()),
                        c.getArrivalQty() == null ? "" : c.getArrivalQty().stripTrailingZeros().toPlainString(),
                        nz(c.getCheckNote()), Dates.iso(c.getDeliveryDate()), Dates.iso(c.getTaxDate()),
                        nz(c.getOwner()), nz(c.getNote())};
                for (int i = 0; i < v.length; i++) row.createCell(i).setCellValue(v[i]);
                CellStyle cs = switch (c.tag()) { case "late" -> late; case "soon" -> soon; case "ok" -> ok; default -> null; };
                if (cs != null) for (Cell x : row) x.setCellStyle(cs);
            }
            int[] w = {18, 8, 7, 18, 12, 12, 22, 30, 10, 12, 12, 12, 14, 16, 12, 14, 14, 12, 16, 12, 10, 20, 12, 12, 10, 30};
            for (int i = 0; i < w.length; i++) s.setColumnWidth(i, w[i] * 256);
            s.createFreezePane(1, 1);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            wb.write(out);
            return out.toByteArray();
        }
    }

    private static CellStyle fill(Workbook wb, IndexedColors c) {
        CellStyle cs = wb.createCellStyle();
        cs.setFillForegroundColor(c.getIndex()); cs.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        return cs;
    }

    private static String nz(String s) { return s == null ? "" : s; }
    private static String t(String s) { return s == null || s.isBlank() ? null : s.replaceAll("\\s+", " ").trim(); }
}
