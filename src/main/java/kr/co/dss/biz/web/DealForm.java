package kr.co.dss.biz.web;

import kr.co.dss.biz.domain.Deal;
import kr.co.dss.biz.service.Dates;
import kr.co.dss.biz.service.MasterService;
import lombok.Getter;
import lombok.Setter;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

/** 안건 입력 폼 (화면 ↔ 엔티티 변환). 금액은 콤마 포함 문자열도 받아 숫자로 저장한다. */
@Getter @Setter
public class DealForm {
    private String status, refNo, customerCode, customerPic, endUserCode, site, model, qtyNum, qtyUnit, kind;
    /** 구분에서 '기타' 를 고르고 직접 적은 값 */
    private String kindEtc;
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) private LocalDate needDate;
    private String poNo;
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) private LocalDate poDate;

    // 외자
    private String debitNo, offerNo;
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) private LocalDate fcaDate, latestShipment, expiryDate;
    private String lcNo, lcBank, lcAmend;
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) private LocalDate lcRequestDate, lcOpenDate;
    private String commRate, commAmount, commInvoiceNo;
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) private LocalDate commBilled, commReceived;

    /** 견적 마감일자 (외자 0단계) */
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) private LocalDate quoteDue;

    private String amount, currency;
    private String note, archiveDir, owner;
    private boolean recalcLc;

    public static DealForm of(Deal d) {
        DealForm f = new DealForm();
        f.status = d.getStatus(); f.refNo = d.getRefNo(); f.customerCode = d.customerCode(); f.customerPic = d.getCustomerPic();
        f.endUserCode = d.endUserCode();
        f.site = d.getSite(); f.model = d.getModel();
        f.qtyNum = d.getQtyNum() == null ? "" : d.getQtyNum().stripTrailingZeros().toPlainString();
        f.qtyUnit = d.getQtyUnit(); f.kind = d.getKind(); f.needDate = d.getNeedDate();
        f.poNo = d.getPoNo(); f.poDate = d.getPoDate();
        f.debitNo = d.getDebitNo(); f.offerNo = d.getOfferNo();
        f.fcaDate = d.getFcaDate(); f.latestShipment = d.getLatestShipment(); f.expiryDate = d.getExpiryDate();
        f.lcNo = d.getLcNo(); f.lcBank = d.getLcBank(); f.lcAmend = d.getLcAmend();
        f.lcRequestDate = d.getLcRequestDate(); f.lcOpenDate = d.getLcOpenDate();
        f.commRate = d.getCommRate() == null ? "" : d.getCommRate().stripTrailingZeros().toPlainString();
        f.commAmount = Dates.money(d.getCommAmount()); f.commInvoiceNo = d.getCommInvoiceNo();
        f.commBilled = d.getCommBilled(); f.commReceived = d.getCommReceived();
        f.quoteDue = d.getQuoteDue();
        f.amount = Dates.money(d.getAmount()); f.currency = d.getCurrency();
        f.note = d.getNote(); f.archiveDir = d.getArchiveDir(); f.owner = d.getOwner();
        return f;
    }

    /** 화면에 없는 칸은 건드리지 않는다 */
    public void applyTo(Deal d, MasterService master) {
        if (status != null) d.setStatus(status.isBlank() ? "진행중" : status);
        d.setRefNo(t(refNo));
        d.setCustomer(master.company(customerCode).orElse(null));
        d.setCustomerPic(t(customerPic));
        d.setSite(t(site)); d.setModel(t(model));
        d.setQtyNum(Dates.parseMoney(qtyNum)); d.setQtyUnit(t(qtyUnit)); d.setKind(kindValue()); d.setNeedDate(needDate);
        d.setPoNo(t(poNo)); d.setPoDate(poDate);
        d.setAmount(Dates.parseMoney(amount)); d.setCurrency(t(currency));
        d.setNote(t(note));
        d.setArchiveDir(t(archiveDir));
        if (owner != null && !owner.isBlank()) d.setOwner(owner.trim());

        d.setQuoteDue(quoteDue);                          // 견적 마감일자 (0단계)
        d.setEndUser(master.company(endUserCode).orElse(null));
        d.setDebitNo(t(debitNo)); d.setOfferNo(t(offerNo));
        d.setFcaDate(fcaDate); d.setLatestShipment(latestShipment); d.setExpiryDate(expiryDate);
        d.setLcNo(t(lcNo)); d.setLcBank(t(lcBank)); d.setLcAmend(t(lcAmend));
        d.setLcRequestDate(lcRequestDate); d.setLcOpenDate(lcOpenDate);
        d.setCommRate(Dates.parseMoney(commRate)); d.setCommAmount(Dates.parseMoney(commAmount));
        d.setCommInvoiceNo(t(commInvoiceNo));
        d.setCommBilled(commBilled); d.setCommReceived(commReceived);
    }

    /** '기타' 를 고르고 직접 적었으면 그 글자를, 아니면 고른 값을 (칸 길이 20자) */
    private String kindValue() {
        String v = "기타".equals(t(kind)) && t(kindEtc) != null ? t(kindEtc) : t(kind);
        return v != null && v.length() > 20 ? v.substring(0, 20) : v;
    }

    /** 선택 목록에 없는 구분(직접 적은 값)은 화면에서 '기타' + 직접 입력 칸으로 보여준다 */
    public DealForm splitKind(java.util.List<String> choices) {
        if (kind != null && !kind.isBlank() && !choices.contains(kind)) { kindEtc = kind; kind = "기타"; }
        return this;
    }

    private static String t(String s) { return s == null ? null : (s.trim().isEmpty() ? null : s.trim()); }
}
