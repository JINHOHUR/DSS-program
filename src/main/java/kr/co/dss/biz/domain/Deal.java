package kr.co.dss.biz.domain;

import jakarta.persistence.*;
import kr.co.dss.biz.BizType;
import lombok.Getter;
import lombok.Setter;
import org.springframework.format.annotation.DateTimeFormat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 영업 안건. 업무구분(bizType)에 따라 외자(FX) 또는 내자(DM).
 *  · 외자: 견적 → P.O → 공급사 주문 → 신용장 → 선적 → C/O → 커미션 (0~8)
 *  · 내자: 기본정보·수주·발주 → 납기·수리 진행 → 납품 (0~2)
 */
@Entity
@Table(name = "biz_deal")
@Getter @Setter
public class Deal {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 업무구분 — 관리번호 접두사·단계·화면을 결정한다 */
    @Enumerated(EnumType.STRING)
    @Column(name = "biz_type", nullable = false, length = 2)
    private BizType bizType = BizType.FX;

    /** 관리번호 FX-YYYY-NNNN / DM-YYYY-NNNN (회사 전체 유일) */
    @Column(name = "doc_no", nullable = false, length = 20)
    private String docNo;

    /** 관련 관리번호 (내자↔외자, 수리 RP-… 등 다른 건과 연결) */
    @Column(name = "ref_no", length = 20)
    private String refNo;

    @Column(nullable = false, length = 10)
    private String status = "진행중";

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "customer_code")
    private Company customer;

    @Column(name = "customer_pic", length = 50)
    private String customerPic;

    /** 외자: 최종고객사(엔드유저) */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "end_user_code")
    private Company endUser;

    /** 내자: 부품·가공 외주처 */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "vendor_code")
    private Company vendor;

    @Column(length = 100) private String site;
    @Column(length = 200) private String model;

    @Column(name = "qty_num", precision = 12, scale = 2) private BigDecimal qtyNum;
    @Column(name = "qty_unit", length = 10) private String qtyUnit;
    @Column(length = 20) private String kind;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Column(name = "need_date") private LocalDate needDate;
    /** 외자 견적 마감일자 (0단계) — 이 날까지 고객사에 견적을 내야 한다 */
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Column(name = "quote_due") private LocalDate quoteDue;

    @Column(name = "po_no", length = 50) private String poNo;
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Column(name = "po_date") private LocalDate poDate;

    // ---- 외자 전용 ---------------------------------------------------------
    @Column(name = "debit_no", length = 50) private String debitNo;
    @Column(name = "offer_no", length = 50) private String offerNo;
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Column(name = "fca_date") private LocalDate fcaDate;
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Column(name = "latest_shipment") private LocalDate latestShipment;
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Column(name = "expiry_date") private LocalDate expiryDate;
    @Column(name = "lc_no", length = 50) private String lcNo;
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Column(name = "lc_request_date") private LocalDate lcRequestDate;
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Column(name = "lc_open_date") private LocalDate lcOpenDate;
    @Column(name = "lc_bank", length = 50) private String lcBank;
    @Column(name = "lc_amend", length = 500) private String lcAmend;
    @Column(name = "comm_rate", precision = 5, scale = 2) private BigDecimal commRate;
    @Column(name = "comm_amount", precision = 18, scale = 2) private BigDecimal commAmount;
    @Column(name = "comm_invoice_no", length = 100) private String commInvoiceNo;
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Column(name = "comm_billed") private LocalDate commBilled;
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Column(name = "comm_received") private LocalDate commReceived;

    // ---- 근거 문서 (내자 납품 결재의 확인 자료) --------------------------------
    /** 고객사 P.O 발행이 끝났는가 */
    @Column(name = "po_issued", length = 1) private String poIssued = "N";
    /** 발주서 파일 — 자료방 루트 기준 상대경로 */
    @Column(name = "po_file", length = 300) private String poFile;
    @Column(name = "quote_no", length = 50) private String quoteNo;
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Column(name = "quote_date") private LocalDate quoteDate;
    /** 견적서 파일 — 자료방 루트 기준 상대경로 */
    @Column(name = "quote_file", length = 300) private String quoteFile;
    /** 견적서 금액 (VAT 별도) — 발주서(수주) 금액과 맞춰 보기 위한 칸 */
    @Column(name = "quote_amount", precision = 18, scale = 2) private BigDecimal quoteAmount;
    /** 발주서 금액과 견적서 금액이 다를 때 사유 */
    @Column(name = "quote_memo", length = 200) private String quoteMemo;

    // ---- 내자 전용 ---------------------------------------------------------
    // 발주번호·발주일·납품일은 결재가 끝난 발주(0단계)·납품(2단계)에서 자동으로 채워진다.
    // (세금계산서·입금 칸은 프로그램에서 뺐다. DB 컬럼은 그대로 두어 회계 모듈을 붙일 때 되살릴 수 있다)
    /** 확정된 마지막 외주·부품 발주번호 (예: DSS KPO26-10) */
    @Column(name = "purchase_no", length = 50) private String purchaseNo;
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Column(name = "purchase_date") private LocalDate purchaseDate;
    /** 확정된 마지막 납품일 */
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Column(name = "delivery_date") private LocalDate deliveryDate;
    /** 납기예정일 (1단계). 고객 요청 납기 need_date 와 따로 관리한다 */
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Column(name = "due_date") private LocalDate dueDate;
    /** 수리 메모 (1단계). 항목별 체크는 biz_repair_check */
    @Column(name = "repair_note", length = 500) private String repairNote;
    /** 수리품 L/N · S/N (0단계). 새 출하증 첫 줄에 그대로 들어간다 */
    @Column(name = "lot_no", length = 50) private String lotNo;
    @Column(name = "serial_no", length = 50) private String serialNo;
    /** 수리 현황 (1단계) — 수리대기 · 수리중 · 수리완료 (Stages.REPAIR_STATUSES) */
    @Column(name = "repair_status", length = 10) private String repairStatus = "수리대기";

    // ---- 공통 --------------------------------------------------------------
    @Column(precision = 18, scale = 2) private BigDecimal amount;
    @Column(length = 3) private String currency = "JPY";

    @Column(columnDefinition = "TEXT") private String note;
    @Column(name = "archive_dir", length = 300) private String archiveDir;

    /** 담당자 (포털 로그인ID) */
    @Column(length = 50) private String owner;

    @Column(name = "created_at") private LocalDateTime createdAt;
    @Column(name = "created_by", length = 50) private String createdBy;
    @Column(name = "updated_at") private LocalDateTime updatedAt;
    @Column(name = "updated_by", length = 50) private String updatedBy;
    @Column(name = "deleted_at") private LocalDateTime deletedAt;

    // ---- 화면용 편의 --------------------------------------------------------
    public String customerName() { return customer == null ? "" : customer.getName(); }
    public String endUserName()  { return endUser == null ? "" : endUser.getName(); }
    public String vendorName()   { return vendor == null ? "" : vendor.getName(); }
    public String customerCode() { return customer == null ? "" : customer.getCode(); }
    public String endUserCode()  { return endUser == null ? "" : endUser.getCode(); }
    public String vendorCode()   { return vendor == null ? "" : vendor.getCode(); }
    public boolean isClosed()    { return "완료".equals(status) || "취소".equals(status); }
    public boolean isFx()        { return bizType == BizType.FX; }
    public boolean isDm()        { return bizType == BizType.DM; }
    public boolean isPoIssued()  { return "Y".equals(poIssued); }
    public boolean hasPoFile()   { return poFile != null && !poFile.isBlank(); }
    public boolean hasQuoteFile(){ return quoteFile != null && !quoteFile.isBlank(); }
    /** 납품 결재를 올릴 수 있는 상태인가 — P.O 발행 완료 + 발주서 등록 */
    public boolean canApprove()  { return isPoIssued() && hasPoFile(); }
    public String bizLabel()     { return bizType == null ? "" : bizType.label(); }
    /** 발주서(수주) 금액 − 견적서 금액 (둘 다 있을 때만) */
    public BigDecimal quoteDiff() { return (amount == null || quoteAmount == null) ? null : amount.subtract(quoteAmount); }
    public String quoteDiffText() {
        BigDecimal d = quoteDiff();
        if (d == null) return "";
        String n = kr.co.dss.biz.service.Dates.money(d.abs());
        return d.signum() == 0 ? "같음" : (d.signum() > 0 ? "발주가 +" + n : "발주가 −" + n);
    }
    public String quoteTag() {
        BigDecimal d = quoteDiff();
        return d == null ? "" : (d.signum() == 0 ? "ok" : "late");
    }
    public String amountText() { return kr.co.dss.biz.service.Dates.money(amount); }
    public String quoteAmountText() { return kr.co.dss.biz.service.Dates.money(quoteAmount); }

    public String repairStatusText() { return repairStatus == null || repairStatus.isBlank() ? "수리대기" : repairStatus; }
    /** 수리 현황 색 — 완료는 초록, 수리중은 노랑, 대기는 기본 */
    public String repairTag() {
        return switch (repairStatusText()) { case "수리완료" -> "ok"; case "수리중" -> "soon"; default -> ""; };
    }
    public String qtyText() {
        if (qtyNum == null) return qtyUnit == null ? "" : qtyUnit;
        String n = qtyNum.stripTrailingZeros().toPlainString();
        return qtyUnit == null ? n : n + qtyUnit;
    }
}
