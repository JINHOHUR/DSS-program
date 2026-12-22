package kr.co.dss.biz.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 인수품 대여기간 연장 한 줄 — 연장 대여일(연장이 시작된 날)과 연장 회수예정일.
 * 가장 나중 연장의 회수예정일이 인수품의 회수예정일(알림 기준)이 된다.
 */
@Entity
@Table(name = "biz_loan_ext")
@Getter @Setter
public class LoanExt {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "loan_id", nullable = false) private Long loanId;
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Column(name = "ext_date") private LocalDate extDate;
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Column(name = "ext_due") private LocalDate extDue;
    @Column(length = 300) private String memo;
    @Column(name = "created_at") private LocalDateTime createdAt;
    @Column(name = "created_by", length = 50) private String createdBy;

    public String whenText() {
        return createdAt == null ? "" : createdAt.format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"));
    }

    /** 연장 기간 — 연장 대여일 ~ 연장 회수예정일 (며칠) */
    public String spanText() {
        if (extDate == null || extDue == null) return "";
        long d = java.time.temporal.ChronoUnit.DAYS.between(extDate, extDue);
        return d + "일";
    }
}
