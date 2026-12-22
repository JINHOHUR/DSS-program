package kr.co.dss.biz.domain;

import jakarta.persistence.*;
import kr.co.dss.biz.service.Dates;
import lombok.Getter;
import lombok.Setter;
import org.springframework.format.annotation.DateTimeFormat;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** 내자(케이블) 견적서 한 장 — 회사 양식 「DSS YYYY-NNN」 */
@Entity
@Table(name = "biz_quote")
@Getter @Setter
public class Quote {
    public static final List<String> STATUSES = List.of("작성중", "발송", "수주", "보류", "취소");
    /** 양식 — 일반 견적 · 세트 견적(Source + Bias 블록) */
    public static final String NORMAL = "NORMAL", SET = "SET";

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "quote_no", nullable = false, length = 40) private String quoteNo;
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Column(name = "issue_date") private LocalDate issueDate;
    @Column(length = 150) private String customer;
    @Column(length = 300) private String title;
    @Column(name = "valid_term", length = 100) private String validTerm;
    @Column(name = "due_term", length = 100) private String dueTerm;
    @Column(name = "pay_terms", length = 100) private String payTerms;
    @Column(name = "special_note", length = 300) private String specialNote;
    @Column(nullable = false, length = 10) private String status = "작성중";
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Column(name = "sent_date") private LocalDate sentDate;
    @Column(name = "cable_id") private Long cableId;
    @Column(name = "file_path", length = 500) private String filePath;
    @Column(length = 500) private String note;
    /** 양식 종류 — NORMAL(일반) · SET(세트) */
    @Column(name = "form_type", nullable = false, length = 10) private String formType = NORMAL;
    /** 세트 견적의 전체 머리줄 — "RF System 부속케이블 30kW(Source)+20kW(Bias) 3세트" */
    @Column(name = "set_title", length = 300) private String setTitle;
    /** 세트 수 (3세트) */
    @Column(name = "set_count", precision = 10, scale = 2) private BigDecimal setCount;
    /** 'Y' 면 저장할 때 견적서 파일을 만들지 않는다 (파일을 지운 뒤) */
    @Column(name = "file_off", nullable = false, length = 1) private String fileOff = "N";

    /** 결재 — 결재한 때 · 결재한 사람 (국내 발주서와 같은 방식) */
    @Column(name = "approved_at") private LocalDateTime approvedAt;
    @Column(name = "approved_by", length = 50) private String approvedBy;

    @Column(name = "created_at") private LocalDateTime createdAt;
    @Column(name = "created_by", length = 50) private String createdBy;
    @Column(name = "updated_at") private LocalDateTime updatedAt;
    @Column(name = "updated_by", length = 50) private String updatedBy;
    @Column(name = "deleted_at") private LocalDateTime deletedAt;

    @OneToMany(mappedBy = "quote", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("seq asc, id asc")
    private List<QuoteItem> items = new ArrayList<>();

    // ---- 금액 ---------------------------------------------------------------
    /** 공급가 — 세트 머리줄은 (세트 단가 × 세트 수)로, 낱개 품목은 금액으로 센다 */
    public BigDecimal supply() {
        if (isSetForm()) return supplySet();
        BigDecimal t = BigDecimal.ZERO;
        for (QuoteItem i : items) {
            BigDecimal a = i.lineAmount();
            if (a != null) t = t.add(a);
        }
        return t;
    }
    public BigDecimal vat() { return supply().multiply(new BigDecimal("0.1")).setScale(0, RoundingMode.HALF_UP); }
    public BigDecimal total() { return supply().add(vat()); }

    public String supplyText() { return Dates.money(supply()); }
    public String vatText() { return Dates.money(vat()); }
    public String totalText() { return Dates.money(total()); }

    public String fileName() {
        if (filePath == null) return "";
        return filePath.substring(Math.max(filePath.lastIndexOf('/'), filePath.lastIndexOf('\\')) + 1);
    }

    /** 발행번호 + 제목 — 폴더 · 파일 이름에 쓴다 */
    public String docName() {
        String t = title == null ? "" : title.trim();
        String c = customer == null ? "" : customer.trim();
        String s = (quoteNo + " " + c + " " + t).replaceAll("[\\\\/:*?\"<>|\\r\\n\\t]", " ")
                .replaceAll("\\s+", " ").trim();
        if (s.length() > 120) s = s.substring(0, 120).trim();
        return s.isEmpty() ? "견적서" : s;
    }

    public boolean isSetForm() { return SET.equals(formType); }
    public boolean isFileOff() { return "Y".equals(fileOff); }
    public String formName() { return isSetForm() ? "세트 견적" : "일반 견적"; }
    public BigDecimal sets() { return setCount == null ? BigDecimal.ONE : setCount; }

    /**
     * 공급가 — 세트 견적은 (세트 블록 단가 합 × 세트 수)의 합,
     * 일반 견적은 품목 금액의 합.
     */
    public BigDecimal supplySet() {
        BigDecimal t = BigDecimal.ZERO;
        for (QuoteItem h : items) {
            if (!h.isSet()) continue;
            t = t.add(blockUnit(h).multiply(h.getQtyNum() == null ? sets() : h.getQtyNum()));
        }
        return t.setScale(0, RoundingMode.HALF_UP);
    }

    /** 세트 블록(머리줄) 아래 품목 단가의 합 = 그 세트 1개 값 */
    public BigDecimal blockUnit(QuoteItem head) {
        BigDecimal t = BigDecimal.ZERO;
        boolean on = false;
        for (QuoteItem i : items) {
            if (i == head) { on = true; continue; }
            if (!on) continue;
            if (i.isSet()) break;
            if (i.getUnitPrice() != null) t = t.add(i.getUnitPrice());
        }
        return t;
    }

    /** 세트 블록 아래 품목들 */
    public List<QuoteItem> blockItems(QuoteItem head) {
        List<QuoteItem> out = new ArrayList<>();
        boolean on = false;
        for (QuoteItem i : items) {
            if (i == head) { on = true; continue; }
            if (!on) continue;
            if (i.isSet()) break;
            if (!i.isNote()) out.add(i);
        }
        return out;
    }

    public List<QuoteItem> setHeads() {
        List<QuoteItem> out = new ArrayList<>();
        for (QuoteItem i : items) if (i.isSet()) out.add(i);
        return out;
    }

    public boolean isClosed() { return "취소".equals(status); }

    public boolean isApproved() { return approvedAt != null; }

    /** 「dss 2026-11-25 13:40」 처럼 결재한 사람과 때 */
    public String approvedText() {
        return approvedAt == null ? "" : approvedBy + " "
                + approvedAt.format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"));
    }

    public String tag() {
        return switch (status) {
            case "수주" -> "ok";
            case "발송" -> "soon";
            case "취소" -> "done";
            default -> "";
        };
    }
}
