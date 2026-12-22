package kr.co.dss.biz.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * ICD 피팅 — 제품(ICD M/B PCW 접속 part) 한 대. 원본 엑셀 'ICD 피팅' 시트 윗부분.
 *  · 발주     = 고객사 발주가 나온 건
 *  · 견적대기 = 아직 견적이 나가지 않은 건 — 5건이 모이면 견적을 보낸다
 */
@Entity
@Table(name = "cs_icd_unit")
@Getter @Setter
public class CsIcdUnit {
    public static final String ORDERED = "발주", PENDING = "견적대기";
    public static final List<String> STATUSES = List.of(PENDING, ORDERED);
    /** 견적을 보내는 기준 건수 */
    public static final int QUOTE_AT = 5;

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Integer seq;
    @Column(length = 60) private String site;
    @Column(length = 100) private String model;
    @Column(name = "lot_no", length = 40) private String lotNo;
    @Column(name = "serial_no", length = 40) private String serialNo;
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Column(name = "out_date") private LocalDate outDate;
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Column(name = "quote_date") private LocalDate quoteDate;
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Column(name = "delivery_date") private LocalDate deliveryDate;
    @Column(nullable = false, length = 10) private String status = PENDING;
    @Column(length = 300) private String note;

    @Column(name = "created_at") private LocalDateTime createdAt;
    @Column(name = "created_by", length = 50) private String createdBy;
    @Column(name = "updated_at") private LocalDateTime updatedAt;
    @Column(name = "updated_by", length = 50) private String updatedBy;
    @Column(name = "deleted_at") private LocalDateTime deletedAt;

    public boolean isPending() { return PENDING.equals(status); }
    /** 목록 줄 색 — 발주는 노랑, 견적대기는 흰색 */
    public String tag() { return isPending() ? "" : "pending-no"; }
    public String label() {
        return String.join(" ", java.util.stream.Stream.of(model, lotNo, serialNo)
                .filter(x -> x != null && !x.isBlank()).toList());
    }
}
