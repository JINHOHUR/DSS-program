package kr.co.dss.biz.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.TextStyle;
import java.util.Locale;

/**
 * 내자 출하증(出荷証) 한 장. 품목 줄(biz_delivery)이 여러 개 붙는다.
 * 확인란은 회사 양식 그대로 수리소 확인(담당) · 관리부 확인(납품담당 · 차장 · 부장 · 대표이사) 다섯 칸이고,
 * 다섯 칸이 모두 체크되면 '확정' 되어 더 이상 고칠 수 없다.
 */
@Entity
@Table(name = "biz_shipment")
@Getter @Setter
public class Shipment {
    public static final String DRAFT = "작성중", ONGOING = "결재중", FIXED = "확정";

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "deal_id", nullable = false) private Long dealId;
    @Column(nullable = false) private Integer seq = 0;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    @Column(name = "ship_date") private LocalDate shipDate;              // 출하(납품) 일자
    @Column(length = 1000) private String remark;                        // 특이사항
    @Column(length = 50) private String deliverer;                       // 납품자
    @Column(nullable = false, length = 10) private String status = DRAFT;

    @Column(name = "created_at") private LocalDateTime createdAt;
    @Column(name = "created_by", length = 50) private String createdBy;
    @Column(name = "updated_at") private LocalDateTime updatedAt;
    @Column(name = "updated_by", length = 50) private String updatedBy;

    // ---- 화면용 -------------------------------------------------------------
    public boolean isFixed() { return FIXED.equals(status); }
    /** 출하증은 결재가 아니라 '확인' 이라 부른다 */
    public String statusText() { return ONGOING.equals(status) ? "확인중" : status; }
    public String tag() {
        return switch (status) { case FIXED -> "ok"; case ONGOING -> "soon"; default -> ""; };
    }
    /** 출하증 번호 (안건 안에서 1부터) */
    public int no() { return seq == null ? 1 : seq + 1; }
    /** 양식 머리의 날짜 — 2026년 9월 14일 (월요일). 날짜가 없으면 null */
    public String dateText() {
        if (shipDate == null) return null;
        return shipDate.getYear() + "년 " + shipDate.getMonthValue() + "월 " + shipDate.getDayOfMonth() + "일 ("
                + shipDate.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.KOREAN) + ")";
    }
}
