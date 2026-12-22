package kr.co.dss.biz.service;

import kr.co.dss.biz.domain.Company;
import kr.co.dss.biz.domain.Deal;
import kr.co.dss.biz.domain.Delivery;
import kr.co.dss.biz.domain.Shipment;
import kr.co.dss.biz.service.PoParser.PoRow;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 발주서에서 읽은 줄을 안건에 옮겨 담는다.
 *
 * 원칙
 *  · 비어 있는 칸만 채운다. 이미 손으로 넣은 값은 건드리지 않는다.
 *    ('입력된 값도 덮어쓰기' 를 고르면 그때만 덮어쓴다)
 *  · 무엇을 채웠고 무엇을 그대로 뒀는지 화면에 그대로 알려준다.
 *  · 결재가 끝난 납품 줄은 절대 건드리지 않는다.
 */
@Service
public class PoImportService {
    private final DealService deals;
    private final MasterService master;
    private final DeliveryService deliveries;

    public PoImportService(DealService deals, MasterService master, DeliveryService deliveries) {
        this.deals = deals; this.master = master; this.deliveries = deliveries;
    }

    public record Applied(List<String> filled, List<String> kept, List<String> missed, String delivery) {
        public boolean nothing() { return filled.isEmpty() && delivery == null; }
    }

    @Transactional
    public Applied apply(Deal d, PoRow r, boolean overwrite, boolean makeDelivery) {
        List<String> filled = new ArrayList<>(), kept = new ArrayList<>(), missed = new ArrayList<>();

        // ---- 고객사 : 이름으로 거래처를 찾아 코드로 연결한다
        if (r.has("customer")) {
            Optional<Company> c = master.findByName("고객사", r.get("customer"));
            if (c.isEmpty()) missed.add("고객사 '" + r.get("customer") + "' 는 등록된 거래처에 없습니다 — /settings 에서 먼저 등록하세요");
            else if (d.getCustomer() == null || overwrite) {
                if (d.getCustomer() != null && d.getCustomer().getCode().equals(c.get().getCode())) kept.add("고객사");
                else { d.setCustomer(c.get()); filled.add("고객사 = " + c.get().getName()); }
            } else kept.add("고객사");
        } else if (r.has("_text")) {
            // PDF 발주서 — 라벨 옆에 이름이 없으니, 등록된 고객사 이름이 원문에 있는지로 찾는다
            Optional<Company> c = master.findInText("고객사", r.get("_text"));
            if (c.isPresent()) {
                if (d.getCustomer() == null || overwrite) {
                    if (d.getCustomer() != null && d.getCustomer().getCode().equals(c.get().getCode())) kept.add("고객사");
                    else { d.setCustomer(c.get()); filled.add("고객사 = " + c.get().getName()); }
                } else kept.add("고객사");
            }
        }

        text(d.getPoNo(), r.get("poNo"), "발주서번호", overwrite, filled, kept, d::setPoNo);
        date(d.getPoDate(), r.get("poDate"), "발주발행일", overwrite, filled, kept, d::setPoDate);
        date(d.getNeedDate(), r.get("needDate"), "납기요청일", overwrite, filled, kept, d::setNeedDate);
        text(d.getCustomerPic(), r.get("customerPic"), "고객사 담당자", overwrite, filled, kept, d::setCustomerPic);
        text(d.getModel(), r.get("model"), "모델 / 품명", overwrite, filled, kept, d::setModel);
        text(d.getSite(), r.get("site"), "납품장소", overwrite, filled, kept, d::setSite);
        text(d.getLotNo(), r.get("lotNo"), "L/N", overwrite, filled, kept, d::setLotNo);
        text(d.getSerialNo(), r.get("serialNo"), "S/N", overwrite, filled, kept, d::setSerialNo);
        text(d.getQuoteNo(), r.get("quoteNo"), "견적서번호", overwrite, filled, kept, d::setQuoteNo);
        date(d.getQuoteDate(), r.get("quoteDate"), "견적발행일", overwrite, filled, kept, d::setQuoteDate);

        if (r.has("amount")) {
            BigDecimal v = PoParser.money(r.get("amount"));
            if (v == null) missed.add("금액 '" + r.get("amount") + "' 를 숫자로 읽지 못했습니다");
            else if (d.getAmount() == null || overwrite) {
                d.setAmount(v); filled.add("금액 = " + Dates.money(v));
                // 금액을 발주서에서 채울 때는 통화도 발주서를 따른다 (PDF 는 JPY · USD 가 금액 옆에 붙어 나온다)
                String cur = r.get("currency").trim().toUpperCase();
                if (cur.matches("JPY|USD|KRW|EUR") && !cur.equals(d.getCurrency())) { d.setCurrency(cur); filled.add("통화 = " + cur); }
            }
            else kept.add("금액");
        }
        if (r.has("qty")) {
            BigDecimal v = PoParser.money(r.get("qty"));
            if (v != null && (d.getQtyNum() == null || overwrite)) {
                d.setQtyNum(v);
                if (d.getQtyUnit() == null || d.getQtyUnit().isBlank()) d.setQtyUnit("EA");
                filled.add("수량 = " + v.stripTrailingZeros().toPlainString());
            } else if (v != null) kept.add("수량");
        }

        // ---- PJT · 고장내역 · 현황은 비고에 덧붙인다 (기존 내용을 지우지 않는다)
        //      PJT 는 예전엔 사이트 칸에 넣었지만, 그 칸이 '납품장소' 가 되어 비고로 옮겼다
        String extra = join(r.has("pjt") ? "PJT " + r.get("pjt").trim() : null, r.get("trouble"), r.get("status"));
        if (!extra.isBlank()) {
            String cur = d.getNote() == null ? "" : d.getNote();
            if (!cur.contains(extra.trim())) {
                d.setNote((cur.isBlank() ? "" : cur + "\n") + extra.trim());
                filled.add("비고에 PJT·고장내역·현황 추가");
            } else kept.add("비고");
        }

        // ---- P.O 가 확인되면 발행 완료로
        if (d.getPoNo() != null && !d.getPoNo().isBlank() && !d.isPoIssued()) {
            d.setPoIssued("Y");
            filled.add("P.O 발행 완료로 표시");
        }

        if (d.getCurrency() == null || d.getCurrency().isBlank()) d.setCurrency("KRW");
        deals.save(d);

        // ---- 납품 줄 만들기 (인수번호 · L/N · S/N 이 있을 때)
        String delivery = null;
        if (makeDelivery && (r.has("receiptNo") || r.has("serialNo") || r.has("lotNo"))) {
            String receipt = r.get("receiptNo"), serial = r.get("serialNo");
            boolean dup = deliveries.list(d.getId()).stream().anyMatch(x ->
                    (!receipt.isBlank() && receipt.equals(x.getReceiptNo()))
                            || (!serial.isBlank() && serial.equals(x.getSerialNo())));
            if (dup) {
                delivery = "같은 인수번호·S/N 의 납품 줄이 이미 있어 새로 만들지 않았습니다.";
            } else {
                Delivery v = new Delivery();
                v.setReceiptNo(blankToNull(receipt));
                v.setModel(blankToNull(r.get("model")));                 // 품명(RFG · MB · CABLE)은 발주서에 없어 직접 고른다
                v.setLotNo(blankToNull(r.get("lotNo")));
                v.setSerialNo(blankToNull(serial));
                BigDecimal q = PoParser.money(r.get("qty"));
                v.setQtyNum(q == null ? BigDecimal.ONE : q);
                v.setQtyUnit("EA");
                v.setChargeType("유상");
                v.setShipTo(d.getCustomer());
                v.setOrderNo(blankToNull(d.getPoNo()));
                Shipment s = deliveries.addItem(d, v, PoParser.date(r.get("deliveryDate")));
                delivery = "출하증 " + s.no() + "번에 품목을 넣었습니다 — 인수번호 " + nz(v.getReceiptNo())
                        + " / S/N " + nz(v.getSerialNo()) + " (작성중 · 품명은 직접 고르세요, 확인은 아직 안 했습니다)";
            }
        }
        return new Applied(filled, kept, missed, delivery);
    }

    /**
     * 견적서에서 읽은 제품 정보(모델 · L/N · S/N · 수량)와 견적서 번호 · 일자를 안건의 <b>빈 칸에만</b> 채운다.
     * 금액 · 고객사는 발주서가 기준이라 견적서로는 채우지 않는다.
     */
    @Transactional
    public Applied applyQuote(Deal d, PoRow r) {
        List<String> filled = new ArrayList<>(), kept = new ArrayList<>(), missed = new ArrayList<>();
        text(d.getModel(), r.get("model"), "모델 / 품명", false, filled, kept, d::setModel);
        text(d.getLotNo(), r.get("lotNo"), "L/N", false, filled, kept, d::setLotNo);
        text(d.getSerialNo(), r.get("serialNo"), "S/N", false, filled, kept, d::setSerialNo);
        if (r.has("qty")) {
            BigDecimal v = PoParser.money(r.get("qty"));
            if (v != null && d.getQtyNum() == null) {
                d.setQtyNum(v);
                if (d.getQtyUnit() == null || d.getQtyUnit().isBlank()) d.setQtyUnit("EA");
                filled.add("수량 = " + v.stripTrailingZeros().toPlainString());
            } else if (v != null) kept.add("수량");
        }
        text(d.getQuoteNo(), r.get("quoteNo"), "견적서 번호", false, filled, kept, d::setQuoteNo);
        date(d.getQuoteDate(), r.get("quoteDate"), "견적서 일자", false, filled, kept, d::setQuoteDate);
        deals.save(d);
        return new Applied(filled, kept, missed, null);
    }

    // ---- 작은 도우미 ----------------------------------------------------------
    private interface Set1<T> { void set(T v); }

    private static void text(String cur, String val, String label, boolean overwrite,
                             List<String> filled, List<String> kept, Set1<String> setter) {
        if (val == null || val.isBlank()) return;
        if (cur != null && !cur.isBlank() && !overwrite) { kept.add(label); return; }
        setter.set(val.trim());
        filled.add(label + " = " + val.trim());
    }

    private static void date(LocalDate cur, String val, String label, boolean overwrite,
                             List<String> filled, List<String> kept, Set1<LocalDate> setter) {
        if (val == null || val.isBlank()) return;
        LocalDate d = PoParser.date(val);
        if (d == null) return;
        if (cur != null && !overwrite) { kept.add(label); return; }
        setter.set(d);
        filled.add(label + " = " + d);
    }

    private static String join(String... parts) {
        List<String> ok = new ArrayList<>();
        for (String p : parts) if (p != null && !p.isBlank()) ok.add(p.trim());
        return String.join(" / ", ok);
    }
    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s.trim(); }
    private static String nz(String s) { return s == null ? "" : s; }
}
