package kr.co.dss.biz.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * 결재선(확인란) 한 칸. 아래 단계가 끝나야 위 단계를 찍을 수 있고, 취소는 위에서부터 한다.
 * target_type 으로 문서를 가른다 — 외주·부품 발주(PURCHASE), 출하증(SHIPMENT).
 */
@Entity
@Table(name = "biz_approval")
@Getter @Setter
public class Approval {
    /** 외주·부품 발주 결재 순서 — 아래에서 위로 */
    public static final List<String> LINE = List.of("담당", "대리", "과장", "부장", "대표");
    /** 출하증 확인란 — 수리소 확인(담당) · 관리부 확인(납품담당 · 차장 · 부장 · 대표이사) */
    public static final List<String> SHIP_LINE = List.of("수리소 담당", "납품담당", "차장", "부장", "대표이사");
    /** V7 이전 납품 줄 결재. 지금은 모두 SHIPMENT 로 옮겼다 */
    public static final String DELIVERY = "DELIVERY";
    public static final String PURCHASE = "PURCHASE";
    public static final String SHIPMENT = "SHIPMENT";

    public static List<String> lineOf(String targetType) { return SHIPMENT.equals(targetType) ? SHIP_LINE : LINE; }
    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("MM-dd HH:mm");

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "target_type", nullable = false, length = 20)
    private String targetType = DELIVERY;

    @Column(name = "target_id", nullable = false)
    private Long targetId;

    @Column(name = "step_no", nullable = false)
    private Integer stepNo;

    @Column(name = "role_name", nullable = false, length = 20)
    private String roleName;

    /** 결재한 사람의 로그인ID */
    @Column(length = 50) private String approver;
    @Column(name = "approver_name", length = 50) private String approverName;
    @Column(name = "approved_at") private LocalDateTime approvedAt;
    @Column(length = 200) private String memo;

    public boolean isDone() { return approvedAt != null; }
    public String whenText() { return approvedAt == null ? "" : approvedAt.format(TS); }
    public String whoText() {
        if (approvedAt == null) return "";
        return (approverName == null || approverName.isBlank()) ? String.valueOf(approver) : approverName;
    }
}
