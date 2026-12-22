package kr.co.dss.biz.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 알림 「확인」 기록 — <b>정보확인용</b> 알림을 그 사람이 보고 [확인] 을 누른 자취.
 * <p>승인용 알림은 여기에 쌓이지 않는다 (결재 · 회수처럼 실제로 처리돼야 사라진다).
 */
@Entity
@Table(name = "biz_notice_read")
@Getter @Setter
public class NoticeRead {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 누가 (로그인 ID) */
    @Column(name = "user_id", nullable = false, length = 50) private String userId;
    /** 어떤 알림 — loan · order · quote · fx */
    @Column(nullable = false, length = 20) private String kind;
    /** 어떤 건 — 인수품 id · 발주 id · 견적 id · 「안건id:항목」 */
    @Column(name = "ref_id", nullable = false, length = 120) private String refId;
    @Column(name = "read_at") private LocalDateTime readAt;
}
