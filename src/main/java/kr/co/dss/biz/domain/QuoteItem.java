package kr.co.dss.biz.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * 견적서 품목 한 줄.
 *  · SET  — 세트 머리줄 (*Sourse(13.56MHz) … 수량 7 sets · 단가는 아래 품목 합)
 *  · ITEM — 품목 줄 (INPUT CABLE (RFG) · KR16840YA408(40M) · 1ea · 단가)
 *  · NOTE — 설명만 적는 줄
 */
@Entity
@Table(name = "biz_quote_item")
@Getter @Setter
public class QuoteItem {
    public static final String SET = "SET", ITEM = "ITEM", NOTE = "NOTE";

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "quote_id", nullable = false)
    private Quote quote;

    @Column(nullable = false) private Integer seq = 0;
    @Column(nullable = false, length = 10) private String kind = ITEM;
    @Column(name = "no_text", length = 20) private String noText;
    @Column(length = 300) private String name;
    @Column(length = 300) private String spec;
    @Column(name = "len_m", precision = 10, scale = 2) private BigDecimal lenM;
    @Column(name = "qty_num", precision = 12, scale = 2) private BigDecimal qtyNum;
    @Column(name = "qty_unit", length = 20) private String qtyUnit;
    @Column(name = "unit_price", precision = 18, scale = 2) private BigDecimal unitPrice;
    @Column(precision = 18, scale = 2) private BigDecimal amount;
    /** 단가 대신 적는 글 — "귀사요청에 따라 제외" 처럼 */
    @Column(name = "price_text", length = 100) private String priceText;
    /** 세트 머리줄에 적는 '이 블록의 목표 금액'(1세트 기준) — 넣으면 하위 단가를 단가표 비율로 나눠 적는다 */
    @Column(name = "target_amount", precision = 18, scale = 2) private BigDecimal targetAmount;
    /** 단가를 직접 적어 고정한 줄 — 목표 금액을 나눌 때 건드리지 않는다 (DB 에 두지 않는 화면 값) */
    @Transient private Boolean fixed;

    public boolean isSet() { return SET.equals(kind); }
    public boolean isNote() { return NOTE.equals(kind); }

    /** 이 줄이 합계에 더하는 금액 — 금액 칸이 있으면 그 값, 없으면 수량 × 단가 */
    public BigDecimal lineAmount() {
        if (isNote()) return null;
        if (amount != null) return amount;
        if (qtyNum == null || unitPrice == null) return null;
        return qtyNum.multiply(unitPrice).setScale(0, java.math.RoundingMode.HALF_UP);
    }

    public String qtyText() {
        if (qtyNum == null) return qtyUnit == null ? "" : qtyUnit;
        String n = qtyNum.stripTrailingZeros().toPlainString();
        return qtyUnit == null || qtyUnit.isBlank() ? n : n + " " + qtyUnit;
    }
    public String priceView() {
        if (priceText != null && !priceText.isBlank()) return priceText;
        return unitPrice == null ? "" : kr.co.dss.biz.service.Dates.money(unitPrice);
    }
    public String amountText() { return kr.co.dss.biz.service.Dates.money(lineAmount()); }
    public String lenText() { return lenM == null ? "" : lenM.stripTrailingZeros().toPlainString(); }
}
