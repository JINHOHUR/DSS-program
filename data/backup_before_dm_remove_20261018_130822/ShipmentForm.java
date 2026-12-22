package kr.co.dss.biz.web;

import kr.co.dss.biz.domain.Deal;
import kr.co.dss.biz.domain.Delivery;
import kr.co.dss.biz.domain.Shipment;
import kr.co.dss.biz.service.Dates;
import kr.co.dss.biz.service.MasterService;
import lombok.Getter;
import lombok.Setter;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * 출하증 입력 폼 — 양식 머리(날짜 · 특이사항 · 납품자) + 품목 줄.
 * 엔티티를 직접 바인딩하면 주소의 {id} 가 섞이고 상태까지 외부에서 바뀔 수 있어 화면이 채우는 칸만 받는다.
 */
@Getter @Setter
public class ShipmentForm {
    /** 회사 양식 한 장의 품목 줄 수 */
    public static final int PAGE_ROWS = 4;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) private LocalDate shipDate;
    private String remark, deliverer;
    private List<Item> items = new ArrayList<>();

    /** 품목 한 줄 — 인수번호 · 품명 · 모델 · L/N · S/N · 수량 · 출고처 · 발주번호 · 유/무상 */
    @Getter @Setter
    public static class Item {
        private Long id;
        private String receiptNo, product, model, lotNo, serialNo, qtyNum, qtyUnit, shipToCode, orderNo;
        private String chargeType = "유상";
    }

    /**
     * 새 출하증 — 오늘 날짜, 납품자는 로그인한 사람.
     * fromDeal 이면 첫 줄에 안건의 발주 정보(모델 · L/N · S/N · 수량 · P.O 번호)를 미리 채운다.
     * 인수번호 · 품명은 안건에 없어 직접 넣는다.
     */
    public static ShipmentForm blank(String deliverer, Deal deal, boolean fromDeal) {
        ShipmentForm f = new ShipmentForm();
        f.shipDate = LocalDate.now();
        f.deliverer = deliverer;
        if (fromDeal && (has(deal.getModel()) || has(deal.getLotNo()) || has(deal.getSerialNo()))) {
            Item it = new Item();
            it.model = deal.getModel(); it.lotNo = deal.getLotNo(); it.serialNo = deal.getSerialNo();
            it.qtyNum = deal.getQtyNum() == null ? "1" : deal.getQtyNum().stripTrailingZeros().toPlainString();
            it.qtyUnit = deal.getQtyUnit();
            it.orderNo = deal.getPoNo();                   // 출고처는 비워 두면 안건 고객사로 저장된다
            f.items.add(it);
        }
        f.pad();
        return f;
    }

    private static boolean has(String s) { return s != null && !s.isBlank(); }

    public static ShipmentForm of(Shipment s, List<Delivery> lines) {
        ShipmentForm f = new ShipmentForm();
        f.shipDate = s.getShipDate(); f.remark = s.getRemark(); f.deliverer = s.getDeliverer();
        for (Delivery d : lines) {
            Item it = new Item();
            it.id = d.getId();
            it.receiptNo = d.getReceiptNo(); it.product = d.getProduct(); it.model = d.getModel();
            it.lotNo = d.getLotNo(); it.serialNo = d.getSerialNo();
            it.qtyNum = d.getQtyNum() == null ? "" : d.getQtyNum().stripTrailingZeros().toPlainString();
            it.qtyUnit = d.getQtyUnit(); it.shipToCode = d.shipToCode(); it.orderNo = d.getOrderNo();
            it.chargeType = d.getChargeType();
            f.items.add(it);
        }
        f.pad();
        return f;
    }

    /** 양식처럼 4줄 단위로 빈 줄을 채운다 (빈 줄이 하나도 없으면 한 장 더) */
    private void pad() {
        int target = (items.size() / PAGE_ROWS + 1) * PAGE_ROWS;
        while (items.size() < target) items.add(new Item());
    }

    public Shipment head() {
        Shipment s = new Shipment();
        s.setShipDate(shipDate); s.setRemark(remark); s.setDeliverer(deliverer);
        return s;
    }

    /** 서비스로 넘길 품목 줄 (빈 줄 판단과 기본값은 서비스가 한다) */
    public List<Delivery> lines(MasterService master) {
        List<Delivery> out = new ArrayList<>();
        for (Item it : items) {
            if (it == null) continue;
            Delivery d = new Delivery();
            d.setId(it.id);
            d.setReceiptNo(it.receiptNo); d.setProduct(it.product); d.setModel(it.model);
            d.setLotNo(it.lotNo); d.setSerialNo(it.serialNo);
            d.setQtyNum(Dates.parseMoney(it.qtyNum)); d.setQtyUnit(it.qtyUnit);
            d.setShipTo(master.company(it.shipToCode).orElse(null));
            d.setOrderNo(it.orderNo); d.setChargeType(it.chargeType);
            out.add(d);
        }
        return out;
    }
}
