package kr.co.dss.biz.domain;

import jakarta.persistence.*;
import kr.co.dss.biz.service.Dates;
import lombok.Getter;
import lombok.Setter;
import org.springframework.format.annotation.DateTimeFormat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 케이블 발주 진행 한 건 — 고객 요청 접수부터 제작사 발주 · 입고 · 납품까지.
 * 관리 번호는 <b>케이블 견적번호</b>. 단계는 각 단계의 날짜가 채워지면 자동으로 올라간다.
 */
@Entity
@Table(name = "biz_cable")
@Getter @Setter
public class Cable {
    /** 6단계 이름 (0~5) */
    public static final List<String> STEPS = List.of(
            "요청 · 사양 접수", "견적 제출", "고객 P.O 수령", "제작사 발주", "입고 · 검사", "납품 · 정산");
    public static final List<String> SHORT = List.of("접수", "견적", "P.O", "발주", "입고", "납품");
    public static final List<String> STATUSES = List.of("진행중", "보류", "완료", "취소");

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 케이블 견적번호 — 이 번호로 건을 찾는다 */
    @Column(name = "quote_no", nullable = false, length = 60) private String quoteNo;
    @Column(nullable = false, length = 10) private String status = "진행중";

    // 0 요청 · 사양 접수
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Column(name = "request_date") private LocalDate requestDate;
    @Column(length = 100) private String customer;
    @Column(length = 100) private String site;
    @Column(length = 200) private String product;
    @Column(length = 300) private String spec;
    @Column(name = "qty_num", precision = 12, scale = 2) private BigDecimal qtyNum;
    @Column(name = "qty_unit", length = 20) private String qtyUnit;
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Column(name = "need_date") private LocalDate needDate;

    // 1 견적 제출
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Column(name = "quote_date") private LocalDate quoteDate;
    @Column(name = "quote_amount", precision = 18, scale = 2) private BigDecimal quoteAmount;

    // 2 고객 P.O 수령
    @Column(name = "po_no", length = 60) private String poNo;
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Column(name = "po_date") private LocalDate poDate;
    @Column(name = "order_amount", precision = 18, scale = 2) private BigDecimal orderAmount;

    // 3 제작사 발주 (국내 발주 대장 연결)
    @Column(name = "order_id") private Long orderId;
    @Column(name = "vendor_name", length = 100) private String vendorName;
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Column(name = "order_date") private LocalDate orderDate;

    // 4 입고 · 검사
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Column(name = "arrival_date") private LocalDate arrivalDate;
    @Column(name = "arrival_qty", precision = 12, scale = 2) private BigDecimal arrivalQty;
    @Column(name = "check_note", length = 300) private String checkNote;

    // 5 납품 · 정산
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Column(name = "delivery_date") private LocalDate deliveryDate;
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Column(name = "tax_date") private LocalDate taxDate;

    @Column(length = 50) private String owner;
    @Column(length = 500) private String note;

    @Column(name = "created_at") private LocalDateTime createdAt;
    @Column(name = "created_by", length = 50) private String createdBy;
    @Column(name = "updated_at") private LocalDateTime updatedAt;
    @Column(name = "updated_by", length = 50) private String updatedBy;
    @Column(name = "deleted_at") private LocalDateTime deletedAt;

    // ---- 단계 --------------------------------------------------------------
    /** 단계별 완료 여부 — 그 단계의 날짜(또는 연결)가 있으면 완료 */
    public boolean stepDone(int no) {
        return switch (no) {
            case 0 -> requestDate != null || customer != null;
            case 1 -> quoteDate != null;
            case 2 -> poDate != null || (poNo != null && !poNo.isBlank());
            case 3 -> orderId != null || orderDate != null;
            case 4 -> arrivalDate != null;
            case 5 -> deliveryDate != null;
            default -> false;
        };
    }

    /** 끝낸 단계 수 */
    public int doneCount() {
        int n = 0;
        for (int i = 0; i < STEPS.size(); i++) if (stepDone(i)) n++;
        return n;
    }

    /** 지금 해야 할 단계 (다 끝났으면 null) */
    public Integer nextStep() {
        for (int i = 0; i < STEPS.size(); i++) if (!stepDone(i)) return i;
        return null;
    }

    public String nextText() {
        Integer n = nextStep();
        return n == null ? "완료" : n + ". " + STEPS.get(n);
    }

    public String progress() { return doneCount() + "/" + STEPS.size(); }

    public boolean isClosed() { return "완료".equals(status) || "취소".equals(status); }

    /** 다음 할 일의 기한 — 견적 전이면 필요시기, 발주 뒤면 납품 기준이 없어 필요시기를 쓴다 */
    public LocalDate dueDate() {
        if (deliveryDate != null) return null;
        return needDate;
    }

    public Integer dday() { return isClosed() ? null : Dates.dday(dueDate()); }
    public String ddayText() { return Dates.ddayText(dday()); }

    /** 줄 색상 — 늦음 · 임박 · 완료 */
    public String tag() {
        if ("취소".equals(status)) return "done";
        if (deliveryDate != null || "완료".equals(status)) return "ok";
        Integer n = dday();
        if (n == null) return "";
        return n < 0 ? "late" : (n <= 7 ? "soon" : "");
    }

    public String qtyText() {
        if (qtyNum == null) return "";
        return qtyNum.stripTrailingZeros().toPlainString() + (qtyUnit == null || qtyUnit.isBlank() ? "" : " " + qtyUnit);
    }
    public String quoteAmountText() { return Dates.money(quoteAmount); }
    public String orderAmountText() { return Dates.money(orderAmount); }
    /** 견적 ↔ 수주 금액 차이 (둘 다 있을 때만) */
    public String amountDiffText() {
        if (quoteAmount == null || orderAmount == null) return "";
        BigDecimal d = orderAmount.subtract(quoteAmount);
        if (d.signum() == 0) return "같음";
        return (d.signum() > 0 ? "+" : "") + Dates.money(d);
    }
    public String productText() {
        String a = product == null ? "" : product, b = spec == null ? "" : spec;
        return (a + (b.isBlank() ? "" : "  " + b)).trim();
    }
}
