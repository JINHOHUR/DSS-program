package kr.co.dss.biz.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * 국내 발주 품목 한 줄 — 제품명·제품번호 / 수량 / 단가 / 금액(VAT 별도).
 *  · SET  — 세트 발주의 블록 머리줄 (*Source(13.56MHz) · 수량 3 sets · 단가는 아래 품목 합)
 *  · ITEM — 품목 줄
 *  · NOTE — 설명만 적는 줄
 */
@Entity
@Table(name = "biz_order_item")
@Getter @Setter
public class DomOrderItem {
    public static final String SET = "SET", ITEM = "ITEM", NOTE = "NOTE";

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "order_id", nullable = false)
    private DomOrder order;

    @Column(nullable = false) private Integer seq = 0;
    /** 줄 종류 — SET(블록 머리줄) · ITEM · NOTE */
    @Column(nullable = false, length = 10) private String kind = ITEM;
    /** 줄 번호 표기 — "1." · "1)" */
    @Column(name = "no_text", length = 20) private String noText;
    @Column(length = 300) private String product;
    @Column(length = 200) private String spec;                           // 규격
    /** 케이블 길이(m) — 단가표에서 단가를 찾은 길이 */
    @Column(name = "len_m", precision = 10, scale = 2) private java.math.BigDecimal lenM;
    @Column(name = "qty_num", precision = 12, scale = 2) private BigDecimal qtyNum;
    @Column(name = "qty_unit", length = 10) private String qtyUnit;
    @Column(name = "unit_price", precision = 18, scale = 2) private BigDecimal unitPrice;
    @Column(precision = 18, scale = 2) private BigDecimal amount;
    /** 세트 블록 머리줄에 적는 '이 블록의 목표 금액'(1세트 기준) — 넣으면 하위 단가를 단가표 비율로 나눠 적는다 */
    @Column(name = "target_amount", precision = 18, scale = 2) private BigDecimal targetAmount;
    /** 단가를 직접 적어 고정한 줄 — 목표 금액을 나눌 때 건드리지 않는다 (DB 에 두지 않는 화면 값) */
    @Transient private Boolean fixed;

    public boolean isSet() { return SET.equals(kind); }
    public boolean isNote() { return NOTE.equals(kind); }

    public String qtyText() {
        if (qtyNum == null) return qtyUnit == null ? "" : qtyUnit;
        String n = qtyNum.stripTrailingZeros().toPlainString();
        return qtyUnit == null ? n : n + qtyUnit;
    }
    public String amountText() { return kr.co.dss.biz.service.Dates.money(amount); }
    /** 엑셀 한 줄 표기 — "O-ring 5-1340 / 13ea" */
    public String line() {
        // 제품명이 여러 줄이면 목록에서는 한 줄로 이어 보여 준다
        String p = product == null ? "" : product.replace("\r", " ").replace("\n", " · ").trim();
        String q = qtyText();
        return q.isBlank() ? p : p + " / " + q;
    }
}
