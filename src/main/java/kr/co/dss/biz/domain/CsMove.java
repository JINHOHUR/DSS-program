package kr.co.dss.biz.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.springframework.format.annotation.DateTimeFormat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/** CS 재고 입출고 이력 한 줄 — 입고 · 출고 · 조정(실사) · 등록 */
@Entity
@Table(name = "cs_move")
@Getter @Setter
public class CsMove {
    public static final String IN = "입고", OUT = "출고", ADJUST = "조정", INIT = "등록";

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "item_id", nullable = false) private Long itemId;
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    @Column(name = "move_date", nullable = false) private LocalDate moveDate;
    @Column(nullable = false, length = 10) private String kind;
    /** 바뀐 양 — 늘면 +, 줄면 − */
    @Column(nullable = false, precision = 12, scale = 2) private BigDecimal qty;
    @Column(name = "before_qty", precision = 12, scale = 2) private BigDecimal beforeQty;
    @Column(name = "after_qty", precision = 12, scale = 2) private BigDecimal afterQty;
    @Column(length = 100) private String partner;
    @Column(name = "deal_no", length = 30) private String dealNo;
    @Column(length = 300) private String memo;
    @Column(name = "created_at") private LocalDateTime createdAt;
    @Column(name = "created_by", length = 50) private String createdBy;

    public String qtyText() {
        String n = qty.stripTrailingZeros().toPlainString();
        return qty.signum() > 0 ? "+" + n : n;
    }
    /** 수정 칸에 넣을 값 — 입고 · 출고는 변동량(부호 없이), 조정 · 등록은 그때의 실제 수량 */
    public String inputQty() {
        BigDecimal v = (IN.equals(kind) || OUT.equals(kind)) ? (qty == null ? null : qty.abs()) : afterQty;
        return v == null ? "" : v.stripTrailingZeros().toPlainString();
    }
    public String beforeText() { return beforeQty == null ? "?" : beforeQty.stripTrailingZeros().toPlainString(); }
    public String afterText() { return afterQty == null ? "?" : afterQty.stripTrailingZeros().toPlainString(); }
    public String whenText() { return createdAt == null ? "" : createdAt.format(DateTimeFormatter.ofPattern("MM-dd HH:mm")); }
    public String tag() {
        return switch (kind) { case IN -> "ok"; case OUT -> "soon"; case ADJUST -> "late"; default -> ""; };
    }
}
