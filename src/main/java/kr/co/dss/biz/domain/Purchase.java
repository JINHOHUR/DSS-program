package kr.co.dss.biz.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.springframework.format.annotation.DateTimeFormat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 내자 외주·부품 발주 (DSS → 외주처). 한 안건에 품목별로 여러 건이 붙는다.
 * 돈이 나가는 건이라 담당 → 대리 → 과장 → 부장 → 대표 결재를 모두 받아야 '확정'된다.
 */
@Entity
@Table(name = "biz_purchase")
@Getter @Setter
public class Purchase {
    public static final String DRAFT = "작성중", ONGOING = "결재중", FIXED = "확정";

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "deal_id", nullable = false) private Long dealId;
    @Column(nullable = false) private Integer seq = 0;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    @Column(name = "purchase_date") private LocalDate purchaseDate;      // 발주일자

    @Column(name = "purchase_no", length = 50) private String purchaseNo; // 발주번호 DSS KPO…

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "vendor_code")
    private Company vendor;                                              // 외주처 · 구매처

    @Column(length = 200) private String product;                        // 품명
    @Column(length = 200) private String spec;                           // 규격 · 사양

    @Column(name = "qty_num", precision = 12, scale = 2) private BigDecimal qtyNum;
    @Column(name = "qty_unit", length = 10) private String qtyUnit;

    @Column(name = "unit_price", precision = 18, scale = 2) private BigDecimal unitPrice;
    @Column(precision = 18, scale = 2) private BigDecimal amount;
    @Column(length = 3) private String currency = "KRW";

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    @Column(name = "due_date") private LocalDate dueDate;                // 입고 요청일

    @Column(length = 20) private String kind;                            // 부품 / 가공 / 외주 / 기타
    @Column(nullable = false, length = 10) private String status = DRAFT;
    @Column(length = 300) private String note;

    @Column(name = "created_at") private LocalDateTime createdAt;
    @Column(name = "created_by", length = 50) private String createdBy;
    @Column(name = "updated_at") private LocalDateTime updatedAt;
    @Column(name = "updated_by", length = 50) private String updatedBy;

    // ---- 화면용 -------------------------------------------------------------
    public String vendorName() { return vendor == null ? "" : vendor.getName(); }
    public String vendorCode() { return vendor == null ? "" : vendor.getCode(); }
    public boolean isFixed()   { return FIXED.equals(status); }
    public String qtyText() {
        if (qtyNum == null) return qtyUnit == null ? "" : qtyUnit;
        String n = qtyNum.stripTrailingZeros().toPlainString();
        return qtyUnit == null ? n : n + qtyUnit;
    }
    public String tag() {
        return switch (status) { case FIXED -> "ok"; case ONGOING -> "soon"; default -> ""; };
    }
}
