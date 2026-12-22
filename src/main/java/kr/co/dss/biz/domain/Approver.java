package kr.co.dss.biz.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 등록된 사용자 한 사람 — 시스템 접근(사용 중 · 정지) · 역할(관리자) · 항목별 권한.
 * <p>항목별 권한: 발주서 결재 · 견적서 결재 · CS 재고 수정 · 인수품 회수 확인.
 */
@Entity
@Table(name = "biz_approver")
@Getter @Setter
public class Approver {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 포털 로그인 ID (화면 왼쪽 아래에 보이는 아이디와 같아야 한다) */
    @Column(name = "user_id", nullable = false, length = 50) private String userId;
    @Column(length = 50) private String name;
    @Column(name = "role_name", length = 30) private String roleName;

    /** 시스템 접근 — 'N' 이면 <b>정지</b>. 정지된 사람은 아래 권한이 모두 멈춘다 */
    @Column(name = "active_ok", nullable = false, length = 1) private String activeOk = "Y";
    /** 역할 '관리자' — 권한 화면에서 다른 사람의 권한을 바꿀 수 있다 */
    @Column(name = "admin_ok", nullable = false, length = 1) private String adminOk = "N";

    /** (쓰지 않음) 예전 출하증 확인 권한 — 값만 남겨 둔다 */
    @Column(name = "ship_ok", nullable = false, length = 1) private String shipOk = "Y";
    @Column(name = "order_ok", nullable = false, length = 1) private String orderOk = "Y";
    /** CS 재고 수정 권한 — 'N' 이면 보기(뷰어)만 */
    @Column(name = "stock_ok", nullable = false, length = 1) private String stockOk = "Y";
    /** 인수품 [회수 완료] 권한 — 'N' 이면 회수 처리를 할 수 없다 */
    @Column(name = "loan_ok", nullable = false, length = 1) private String loanOk = "Y";
    /** 케이블 견적서 결재 권한 — 'N' 이면 결재 승인을 할 수 없다 */
    @Column(name = "quote_ok", nullable = false, length = 1) private String quoteOk = "Y";
    /** 받을 알림 — 인수품 회수 · 발주서 결재 대기 · 견적서 결재 대기 · CS 재고 바닥 · 외자 기한 */
    @Column(name = "al_loan_ok", nullable = false, length = 1) private String alLoanOk = "Y";
    @Column(name = "al_order_ok", nullable = false, length = 1) private String alOrderOk = "Y";
    @Column(name = "al_quote_ok", nullable = false, length = 1) private String alQuoteOk = "Y";
    @Column(name = "al_fx_ok", nullable = false, length = 1) private String alFxOk = "Y";

    @Column(length = 200) private String note;

    @Column(name = "created_at") private LocalDateTime createdAt;
    @Column(name = "created_by", length = 50) private String createdBy;
    @Column(name = "updated_at") private LocalDateTime updatedAt;
    @Column(name = "updated_by", length = 50) private String updatedBy;

    public boolean isActive() { return !"N".equals(activeOk); }
    public boolean isAdminOk() { return "Y".equals(adminOk); }
    public boolean isShipOk() { return "Y".equals(shipOk); }
    public boolean isOrderOk() { return "Y".equals(orderOk); }
    public boolean isStockOk() { return "Y".equals(stockOk); }
    public boolean isLoanOk() { return "Y".equals(loanOk); }
    public boolean isQuoteOk() { return "Y".equals(quoteOk); }
    public boolean isAlLoanOk()  { return "Y".equals(alLoanOk); }
    public boolean isAlOrderOk() { return "Y".equals(alOrderOk); }
    public boolean isAlQuoteOk() { return "Y".equals(alQuoteOk); }
    public boolean isAlFxOk()    { return "Y".equals(alFxOk); }

    public String display() { return (name == null || name.isBlank() ? userId : name) + " (" + userId + ")"; }

    /** 「사용 중」 · 「정지」 */
    public String statusText() { return isActive() ? "사용 중" : "정지"; }
    /** 「관리자」 · 「일반」 */
    public String roleText() { return isAdminOk() ? "관리자" : "일반"; }

    /** 받을 알림을 글자로 — 「인수품 회수 · 발주서 결재」 (정지면 빈 글자) */
    public String alertText() {
        if (!isActive()) return "";
        StringBuilder sb = new StringBuilder();
        if (isAlLoanOk()) sb.append("인수품 회수");
        if (isAlOrderOk()) sb.append(sb.length() > 0 ? " · " : "").append("발주서 결재");
        if (isAlQuoteOk()) sb.append(sb.length() > 0 ? " · " : "").append("견적서 결재");
        if (isAlFxOk()) sb.append(sb.length() > 0 ? " · " : "").append("외자 기한");
        return sb.toString();
    }

    /** 켜져 있는 권한을 글자로 — 「발주서 결재 · 견적서 결재」 (정지면 빈 글자) */
    public String powerText() {
        if (!isActive()) return "";
        StringBuilder sb = new StringBuilder();
        if (isOrderOk()) sb.append("발주서 결재");
        if (isQuoteOk()) sb.append(sb.length() > 0 ? " · " : "").append("견적서 결재");
        if (isStockOk()) sb.append(sb.length() > 0 ? " · " : "").append("CS 재고 수정");
        if (isLoanOk()) sb.append(sb.length() > 0 ? " · " : "").append("인수품 회수 확인");
        return sb.toString();
    }
}
