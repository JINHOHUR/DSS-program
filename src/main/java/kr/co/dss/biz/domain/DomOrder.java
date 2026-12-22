package kr.co.dss.biz.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.springframework.format.annotation.DateTimeFormat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 국내 발주 대장 한 건 (「국내발주 부품목록.xlsx」 한 칸).
 * 안건과 따로 관리한다 — 소모품 · 교정 · 운송비처럼 안건이 없는 발주도 담는다.
 * 품목은 여러 줄 ({@link DomOrderItem}), 총금액은 품목 금액의 합 (VAT 별도).
 */
@Entity
@Table(name = "biz_order")
@Getter @Setter
public class DomOrder {
    /** 양식 — 일반 발주 · 세트 발주(Source + Bias 블록) */
    public static final String NORMAL = "NORMAL", SET = "SET";

    /** 구분 A~E — 엑셀 제목줄의 범례 그대로 */
    public static final Map<String, String> CATEGORIES = Map.of(
            "A", "케이블 관련", "B", "그 외", "C", "수리소용 (기기 교정 등)", "D", "기타", "E", "운송건");
    public static final List<String> CATEGORY_KEYS = List.of("A", "B", "C", "D", "E");
    public record Cat(String key, String label) {}
    public static List<Cat> categoryList() {
        return CATEGORY_KEYS.stream().map(k -> new Cat(k, CATEGORIES.get(k))).toList();
    }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "order_no", length = 50) private String orderNo;
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Column(name = "order_date") private LocalDate orderDate;
    @Column(length = 2) private String category;
    @Column(name = "vendor_name", length = 100) private String vendorName;
    @Column(length = 50) private String orderer;
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Column(name = "need_date") private LocalDate needDate;
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Column(name = "arrival_date") private LocalDate arrivalDate;
    @Column(length = 1000) private String note;
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Column(name = "tax_date") private LocalDate taxDate;
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Column(name = "remit_date") private LocalDate remitDate;
    @Column(name = "customer_name", length = 100) private String customerName;
    @Column(name = "quote_no", length = 50) private String quoteNo;
    @Column(name = "customer_po", length = 50) private String customerPo;
    @Column(name = "deal_no", length = 20) private String dealNo;

    // ---- 양식 (일반 발주 · 세트 발주) ------------------------------------------
    @Column(name = "form_type", nullable = false, length = 10) private String formType = NORMAL;
    /** 세트 발주의 머리줄 — "RF System 부속케이블 30kW(Source)+20kW(Bias) 3세트" */
    @Column(name = "set_title", length = 300) private String setTitle;
    /** 세트 수 (3세트) */
    @Column(name = "set_count", precision = 10, scale = 2) private BigDecimal setCount;

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("seq asc, id asc")
    private List<DomOrderItem> items = new ArrayList<>();

    // ---- 발주서 양식(.xls)에 들어가는 칸 -------------------------------------------
    @Column(length = 200) private String title;                           // 6. 품명 (요약)
    @Column(name = "vendor_tel", length = 50) private String vendorTel;   // 5. 연락처 Tel
    @Column(name = "vendor_fax", length = 50) private String vendorFax;   //          Fax
    @Column(name = "ship_method", length = 100) private String shipMethod; // 9. 배송방법
    @Column(name = "pay_terms", length = 100) private String payTerms;    // 10. 결재조건
    @Column(name = "special_note", length = 300) private String specialNote; // 11. 특이사항
    @Column(name = "spec_note", length = 1000) private String specNote;   // 품목 아래 "- " 사양 줄
    // ---- (사용 안 함) 공급사 견적서 칸 — 화면에서 뺐다. 값은 DB 에 그대로 둔다 -----------------
    @Column(name = "vq_no", length = 60) private String vqNo;
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Column(name = "vq_date") private LocalDate vqDate;
    @Column(name = "vq_amount", precision = 18, scale = 2) private BigDecimal vqAmount;
    @Column(name = "vq_file", length = 500) private String vqFile;
    @Column(name = "vq_memo", length = 200) private String vqMemo;

    // ---- 발주서 결재 (결재 권한을 가진 관리자만) ------------------------------------
    @Column(name = "approved_at") private LocalDateTime approvedAt;
    @Column(name = "approved_by", length = 50) private String approvedBy;

    /** 자료방에 마지막으로 저장한 발주서(.xls) — 자료방 루트 기준 상대경로 */
    @Column(name = "po_path", length = 500) private String poPath;

    @Column(name = "created_at") private LocalDateTime createdAt;
    @Column(name = "created_by", length = 50) private String createdBy;
    @Column(name = "updated_at") private LocalDateTime updatedAt;
    @Column(name = "updated_by", length = 50) private String updatedBy;
    @Column(name = "deleted_at") private LocalDateTime deletedAt;

    // ---- 양식 · 금액 ----------------------------------------------------------
    public boolean isSetForm() { return SET.equals(formType); }
    public String formName() { return isSetForm() ? "세트 발주" : "일반 발주"; }
    public BigDecimal sets() { return setCount == null ? BigDecimal.ONE : setCount; }

    /** 총금액 — 세트 발주는 (블록 단가 합 × 세트 수)의 합, 일반 발주는 품목 금액의 합 */
    public BigDecimal total() {
        if (isSetForm()) return totalSet();
        return items.stream().map(DomOrderItem::getAmount).filter(Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** 세트 발주 총금액 = 1세트 단가(블록 단가의 합) × 세트 수 */
    public BigDecimal totalSet() {
        return setUnit().multiply(sets()).setScale(0, java.math.RoundingMode.HALF_UP);
    }

    /**
     * <b>1세트 값</b> — 블록(머리줄) 단가를 모두 더한 값.
     * <p>발주서 세트 머리줄의 「단가」 칸에 들어가고, 여기에 세트 수를 곱한 값이 「합계」 가 된다.
     * 블록 머리줄이 없으면 품목 단가를 모두 더한다.
     */
    public BigDecimal setUnit() {
        BigDecimal t = BigDecimal.ZERO;
        List<DomOrderItem> heads = setHeads();
        if (heads.isEmpty()) {
            for (DomOrderItem i : items)
                if (!i.isSet() && !i.isNote() && i.getUnitPrice() != null) t = t.add(i.getUnitPrice());
            return t;
        }
        for (DomOrderItem h : heads) t = t.add(blockUnit(h));
        return t;
    }

    /** 세트 블록(머리줄) 아래 품목 단가의 합 = 그 세트 1개 값 */
    public BigDecimal blockUnit(DomOrderItem head) {
        BigDecimal t = BigDecimal.ZERO;
        boolean on = false;
        for (DomOrderItem i : items) {
            if (i == head) { on = true; continue; }
            if (!on) continue;
            if (i.isSet()) break;
            if (i.getUnitPrice() != null) t = t.add(i.getUnitPrice());
        }
        return t;
    }

    /** 세트 블록 아래 품목들 */
    public List<DomOrderItem> blockItems(DomOrderItem head) {
        List<DomOrderItem> out = new ArrayList<>();
        boolean on = false;
        for (DomOrderItem i : items) {
            if (i == head) { on = true; continue; }
            if (!on) continue;
            if (i.isSet()) break;
            if (!i.isNote()) out.add(i);
        }
        return out;
    }

    public List<DomOrderItem> setHeads() {
        List<DomOrderItem> out = new ArrayList<>();
        for (DomOrderItem i : items) if (i.isSet()) out.add(i);
        return out;
    }

    // ---- 화면용 -------------------------------------------------------------
    /** 양식의 품명 — 비워 두면 첫 품목 (+ 외 n건) */
    public String titleText() {
        if (title != null && !title.isBlank()) return title;
        if (isSetForm() && setTitle != null && !setTitle.isBlank()) return setTitle;
        if (items.isEmpty() || items.get(0).getProduct() == null) return "";
        return items.get(0).getProduct() + (items.size() > 1 ? " 외 " + (items.size() - 1) + "건" : "");
    }
    public boolean isApproved() { return approvedAt != null; }
    public String approvedText() {
        return approvedAt == null ? "" : approvedBy + " " + approvedAt.format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"));
    }
    public String poName() {
        if (poPath == null) return "";
        return poPath.substring(Math.max(poPath.lastIndexOf('/'), poPath.lastIndexOf('\\')) + 1);
    }
    public String totalText() { return kr.co.dss.biz.service.Dates.money(total()); }
    public String categoryText() {
        return category == null || category.isBlank() ? "" : category + " " + CATEGORIES.getOrDefault(category, "");
    }
    /** 진행 상태 — 도착 전이면 희망 납기 기준으로 지연·임박을 가린다 */
    public String state() {
        if (arrivalDate == null) {
            if (needDate == null) return "도착 대기";
            long n = java.time.temporal.ChronoUnit.DAYS.between(LocalDate.now(), needDate);
            return n < 0 ? "납기 경과" : (n <= 7 ? "납기 임박" : "도착 대기");
        }
        return remitDate == null ? "도착 · 미송금" : "송금 완료";
    }
    public String tag() {
        return switch (state()) { case "납기 경과" -> "late"; case "납기 임박" -> "soon"; case "송금 완료" -> "ok"; default -> ""; };
    }
}
