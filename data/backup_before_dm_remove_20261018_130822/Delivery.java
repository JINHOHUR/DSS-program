package kr.co.dss.biz.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.springframework.format.annotation.DateTimeFormat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 내자 납품 품목 한 줄 = 출하증(biz_shipment)의 한 줄.
 * 확인(체크)은 출하증 단위로 받고, 이 줄의 상태는 출하증 상태를 그대로 따라간다.
 */
@Entity
@Table(name = "biz_delivery")
@Getter @Setter
public class Delivery {
    public static final String DRAFT = "작성중", ONGOING = "결재중", FIXED = "확정";

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "deal_id", nullable = false)
    private Long dealId;

    /** 이 줄이 올라간 출하증 */
    @Column(name = "shipment_id")
    private Long shipmentId;

    @Column(nullable = false)
    private Integer seq = 0;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    @Column(name = "delivery_date") private LocalDate deliveryDate;

    @Column(name = "receipt_no", length = 50) private String receiptNo;
    @Column(length = 200) private String product;                        // 품명 (RFG · MB · CABLE …)
    @Column(length = 200) private String model;                          // 모델
    @Column(name = "order_no", length = 50) private String orderNo;      // 발주번호
    @Column(name = "lot_no", length = 50) private String lotNo;
    @Column(name = "serial_no", length = 50) private String serialNo;

    @Column(name = "qty_num", precision = 12, scale = 2) private BigDecimal qtyNum;
    @Column(name = "qty_unit", length = 10) private String qtyUnit;

    /** 출고처 — 기본값은 발주서상 고객사 */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "ship_to_code")
    private Company shipTo;

    @Column(name = "charge_type", nullable = false, length = 10) private String chargeType = "유상";
    @Column(nullable = false, length = 10) private String status = DRAFT;
    @Column(length = 300) private String note;

    @Column(name = "created_at") private LocalDateTime createdAt;
    @Column(name = "created_by", length = 50) private String createdBy;
    @Column(name = "updated_at") private LocalDateTime updatedAt;
    @Column(name = "updated_by", length = 50) private String updatedBy;

    // ---- 화면용 -------------------------------------------------------------
    public String shipToName() { return shipTo == null ? "" : shipTo.getName(); }
    public String shipToCode() { return shipTo == null ? "" : shipTo.getCode(); }
    public boolean isFixed()   { return FIXED.equals(status); }
    public boolean isFree()    { return "무상".equals(chargeType); }
    /** 출하증 입력표의 빈 줄인가 (품목 칸이 모두 비었음) */
    public boolean isEmptyLine() {
        return blank(receiptNo) && blank(product) && blank(model) && blank(lotNo) && blank(serialNo) && qtyNum == null;
    }
    private static boolean blank(String s) { return s == null || s.isBlank(); }
    public String qtyText() {
        if (qtyNum == null) return qtyUnit == null ? "" : qtyUnit;
        String n = qtyNum.stripTrailingZeros().toPlainString();
        return qtyUnit == null ? n : n + qtyUnit;
    }
    public String tag() {
        return switch (status) { case FIXED -> "ok"; case ONGOING -> "soon"; default -> ""; };
    }
}
