package kr.co.dss.biz.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

/** 단가표의 길이별 단가 한 칸 (0.5M · 1M · … · 40M) */
@Entity
@Table(name = "biz_cable_price_len")
@Getter @Setter
public class CablePriceLen {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "price_id", nullable = false)
    private CablePrice price;

    @Column(name = "len_m", nullable = false, precision = 10, scale = 2) private BigDecimal lenM;
    @Column(name = "unit_price", nullable = false, precision = 18, scale = 2) private BigDecimal unitPrice;

    public String lenText() {
        return (lenM == null ? "" : lenM.stripTrailingZeros().toPlainString() + "M");
    }
}
