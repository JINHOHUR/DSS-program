package kr.co.dss.biz.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** CS 재고 품목 한 줄 — AS센터 「RF SYSTEM Cable 및 부품.xlsx」 의 한 칸 (모델 · 품번 · 길이마다 한 줄) */
@Entity
@Table(name = "cs_item")
@Getter @Setter
public class CsItem {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 50) private String category;
    /** 세부 분류 — 한 분류 안에서 다시 나눌 때 (부속 케이블의 RF · 60kW Source/Bias) */
    @Column(name = "sub_category", length = 50) private String subCategory;
    @Column(nullable = false, length = 200) private String name;
    @Column(name = "part_no", length = 100) private String partNo;
    @Column(length = 200) private String spec;
    @Column(length = 100) private String maker;
    @Column(length = 10) private String unit;
    /** 현재 수량 — null 이면 '수량 미확인' (원본의 多 등) */
    @Column(precision = 12, scale = 2) private BigDecimal qty;
    @Column(name = "min_qty", precision = 12, scale = 2) private BigDecimal minQty;
    /** 세트당 필요 수량 — ICD 피팅처럼 세트로 만드는 품목 (몇 세트를 만들 수 있는지 계산에 쓴다) */
    @Column(name = "per_set", precision = 12, scale = 2) private BigDecimal perSet;
    @Column(length = 50) private String owner;
    @Column(name = "serial_no", length = 100) private String serialNo;
    @Column(length = 100) private String location;
    @Column(length = 500) private String note;
    @Column(nullable = false) private Integer sort = 0;

    @Column(name = "created_at") private LocalDateTime createdAt;
    @Column(name = "created_by", length = 50) private String createdBy;
    @Column(name = "updated_at") private LocalDateTime updatedAt;
    @Column(name = "updated_by", length = 50) private String updatedBy;
    @Column(name = "deleted_at") private LocalDateTime deletedAt;

    // ---- 화면용 -------------------------------------------------------------
    public String qtyText() { return qty == null ? "?" : qty.stripTrailingZeros().toPlainString(); }
    public String minText() { return minQty == null ? "" : minQty.stripTrailingZeros().toPlainString(); }
    public String perSetText() { return perSet == null ? "" : perSet.stripTrailingZeros().toPlainString(); }

    /** 이 품목만 놓고 볼 때 만들 수 있는 세트 수 (세트당 필요 수량이 없거나 수량 미확인이면 null) */
    public Integer sets() {
        if (perSet == null || perSet.signum() <= 0 || qty == null) return null;
        return qty.divideToIntegralValue(perSet).intValue();
    }
    public String unitText() { return unit == null ? "" : unit; }

    /** 상태 — 화면에서는 쓰지 않는다 (부족 · 없음 · 미확인 표시를 뺐다). 나중에 되살릴 때를 위해 남겨 둔다 */
    public String state() {
        if (qty == null) return "미확인";
        if (qty.signum() <= 0) return "없음";
        if (minQty != null && qty.compareTo(minQty) < 0) return "부족";
        return "정상";
    }
    public String tag() {
        return switch (state()) { case "없음" -> "late"; case "부족" -> "soon"; default -> ""; };
    }
}
