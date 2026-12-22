package kr.co.dss.biz.domain;

import jakarta.persistence.*;
import kr.co.dss.biz.service.Dates;
import lombok.Getter;
import lombok.Setter;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 인수품 대여 한 건 — NAS 「인수품 목록 및 회수 현황_YYYY.xls」 한 줄.
 * 회수예정일(dueDate)이 다가오면 메뉴와 목록에 알림이 뜬다. 회수완료가 되면 알림에서 빠진다.
 */
@Entity
@Table(name = "biz_loan")
@Getter @Setter
public class Loan {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "receipt_no", length = 30) private String receiptNo;   // 인수번호 (DSS)
    @Column(name = "loan_no", length = 30) private String loanNo;         // 인수번호 뒷칸 (대여기 · 번호)
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Column(name = "loan_date") private LocalDate loanDate;
    @Column(length = 100) private String customer;
    @Column(length = 100) private String product;
    @Column(length = 200) private String model;
    @Column(name = "lot_no", length = 50) private String lotNo;
    @Column(name = "serial_no", length = 50) private String serialNo;
    /** 엑셀 「회수예정일」 칸의 원문 — "10월말", "4/15대여(대여기간:3개월)" 처럼 자유 문구 */
    @Column(name = "due_text", length = 300) private String dueText;
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Column(name = "due_date") private LocalDate dueDate;
    @Column(length = 50) private String owner;
    @Column(nullable = false, length = 1) private String returned = "N";
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Column(name = "return_date") private LocalDate returnDate;
    @Column(length = 500) private String note;
    /** 인수증(차용증) 대표 파일 이름 — 건별 폴더 안의 파일 이름만 적는다 */
    @Column(name = "receipt_file", length = 500) private String receiptFile;
    /** 최초(연장 전) 회수예정일 — 연장을 넣으면 여기 남고, 연장을 지우면 되돌아간다 */
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Column(name = "orig_due") private LocalDate origDue;

    @Column(name = "created_at") private LocalDateTime createdAt;
    @Column(name = "created_by", length = 50) private String createdBy;
    @Column(name = "updated_at") private LocalDateTime updatedAt;
    @Column(name = "updated_by", length = 50) private String updatedBy;
    @Column(name = "deleted_at") private LocalDateTime deletedAt;

    // ---- 화면용 ---------------------------------------------------------------
    public boolean isReturned() { return "Y".equals(returned) || "O".equalsIgnoreCase(returned); }

    /** 인수번호 — 두 칸을 붙여 보여준다 (DSS 대여기) */
    public String noText() {
        String a = receiptNo == null ? "" : receiptNo.trim(), b = loanNo == null ? "" : loanNo.trim();
        return (a + " " + b).trim();
    }

    /** 회수까지 남은 날 (회수예정일이 없으면 null) */
    public Integer dday() { return isReturned() ? null : Dates.dday(dueDate); }

    /** 지연 · 임박 · 회수완료 · 예정 — lead 는 알림을 띄우기 시작하는 날 수 */
    public String state(int lead) {
        if (isReturned()) return "회수완료";
        if (dueDate == null) return "예정일 미정";
        int n = Dates.dday(dueDate);
        return n < 0 ? "회수 지연" : (n <= lead ? "회수 임박" : "대여중");
    }

    /**
     * 상태 색 — 화면(칩 · 줄 · 카드)과 엑셀에서 같은 색을 쓴다.
     *  회수 지연 빨강 · 회수 임박 주황 · 대여중 파랑 · 예정일 미정 보라 · 회수완료 초록
     */
    public String tag(int lead) {
        return switch (state(lead)) {
            case "회수 지연" -> "late";
            case "회수 임박" -> "soon";
            case "회수완료" -> "ok";
            case "예정일 미정" -> "warn";
            default -> "on";                     // 대여중
        };
    }

    /** 회수예정일 칸에 보여줄 글자 — 날짜가 있으면 날짜, 없으면 원문 */
    public String dueView() {
        if (dueDate != null) return dueDate.toString();
        return dueText == null ? "" : dueText;
    }

    public String ddayText() { return Dates.ddayText(dday()); }
}
