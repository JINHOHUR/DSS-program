package kr.co.dss.biz.web;

import kr.co.dss.biz.domain.DomOrder;
import kr.co.dss.biz.domain.DomOrderItem;
import lombok.Getter;
import lombok.Setter;
import org.springframework.format.annotation.DateTimeFormat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** 국내 발주 입력 폼 — 엑셀 한 칸(머리) + 품목 줄. 숫자는 "1,690,000" 처럼 쉼표가 섞여 들어와 문자열로 받는다. */
@Getter @Setter
public class OrderForm {
    public static final int MIN_ROWS = 3;

    private String orderNo, category, vendorName, orderer, note, customerName, quoteNo, customerPo, dealNo;
    /** 발주서 양식 칸 */
    private String title, vendorTel, vendorFax, shipMethod, payTerms, specialNote, specNote;
    /** 양식 — NORMAL(일반 발주) · SET(세트 발주) */
    private String formType = DomOrder.NORMAL;
    private String setTitle, setCount;
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) private LocalDate orderDate, needDate, arrivalDate, taxDate, remitDate;
    private List<Item> items = new ArrayList<>();

    @Getter @Setter
    public static class Item {
        private String kind = DomOrderItem.ITEM;
        private String noText;
        private String product, spec, qtyNum, qtyUnit, unitPrice, amount;
        /** 케이블 길이(m) — 단가표에서 단가를 찾는 값 */
        private String lenM;
        /** 품명 · 규격 · 단가 · 금액이 모두 비면 빈 줄 (수량만 미리 적혀 있는 세트 블록 줄도 빈 줄) */
        public boolean isBlank() { return empty(product) && empty(spec) && empty(unitPrice) && empty(amount); }
    }

    public static OrderForm blank(String orderer) { return blank(orderer, DomOrder.NORMAL); }

    /** 새 발주 — 세트 양식이면 Source · Bias 블록을 미리 깔아 둔다 */
    public static OrderForm blank(String orderer, String formType) {
        OrderForm f = new OrderForm();
        f.orderDate = LocalDate.now();
        f.orderer = orderer;
        f.payTerms = "현금결제(협의 조건)";
        f.category = DomOrder.SET.equals(formType) ? "A" : null;
        f.formType = DomOrder.SET.equals(formType) ? DomOrder.SET : DomOrder.NORMAL;
        if (f.isSet()) {
            f.setCount = "1";
            f.addBlock("1.", "*Source(13.56MHz)", 9);
            f.addBlock("2.", "*Bias(4.00MHz)", 9);
        } else f.pad();
        return f;
    }

    public boolean isSet() { return DomOrder.SET.equals(formType); }

    /** 세트 블록 한 묶음 (머리줄 + 빈 품목 줄) */
    public void addBlock(String no, String name, int rows) {
        Item head = new Item();
        head.setKind(DomOrderItem.SET);
        head.setNoText(no);
        head.setProduct(name);
        head.setQtyUnit("sets");
        items.add(head);
        for (int i = 0; i < rows; i++) {
            Item it = new Item();
            it.setKind(DomOrderItem.ITEM);
            it.setNoText((i + 1) + ")");
            it.setQtyNum("1");
            it.setQtyUnit("ea");
            items.add(it);
        }
    }

    /** 화면에 그릴 블록들 — 머리줄과 그 아래 품목 줄의 번호(인덱스) */
    public List<Block> blocks() {
        List<Block> out = new ArrayList<>();
        Block cur = null;
        for (int i = 0; i < items.size(); i++) {
            if (DomOrderItem.SET.equals(items.get(i).getKind())) {
                cur = new Block(i, new ArrayList<>());
                out.add(cur);
            } else if (cur != null) cur.rows().add(i);
        }
        return out;
    }

    public record Block(int head, List<Integer> rows) {}

    public static OrderForm of(DomOrder o) {
        OrderForm f = new OrderForm();
        f.orderNo = o.getOrderNo(); f.orderDate = o.getOrderDate(); f.category = o.getCategory();
        f.vendorName = o.getVendorName(); f.orderer = o.getOrderer(); f.needDate = o.getNeedDate();
        f.arrivalDate = o.getArrivalDate(); f.note = o.getNote(); f.taxDate = o.getTaxDate();
        f.remitDate = o.getRemitDate(); f.customerName = o.getCustomerName(); f.quoteNo = o.getQuoteNo();
        f.customerPo = o.getCustomerPo(); f.dealNo = o.getDealNo();
        f.title = o.getTitle(); f.vendorTel = o.getVendorTel(); f.vendorFax = o.getVendorFax();
        f.formType = o.getFormType(); f.setTitle = o.getSetTitle(); f.setCount = plain(o.getSetCount());
        f.shipMethod = o.getShipMethod(); f.payTerms = o.getPayTerms(); f.specialNote = o.getSpecialNote(); f.specNote = o.getSpecNote();
        for (DomOrderItem x : o.getItems()) {
            Item it = new Item();
            it.kind = x.getKind(); it.noText = x.getNoText();
            it.product = x.getProduct(); it.spec = x.getSpec(); it.qtyUnit = x.getQtyUnit();
            it.qtyNum = plain(x.getQtyNum()); it.unitPrice = plain(x.getUnitPrice()); it.amount = plain(x.getAmount());
            it.lenM = plain(x.getLenM());
            f.items.add(it);
        }
        if (f.isSet()) f.padBlocks(3); else f.pad();
        return f;
    }

    /** 빈 줄을 채워 최소 줄 수를 맞춘다 */
    public void pad() { while (items.size() < MIN_ROWS) items.add(new Item()); }

    /** 세트 발주를 다시 열 때 — 블록마다 빈 품목 줄을 몇 개 붙여 품목을 더 넣을 수 있게 한다 */
    public void padBlocks(int spare) {
        List<Item> out = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) {
            Item x = items.get(i);
            boolean lastOfBlock = DomOrderItem.SET.equals(x.getKind())
                    ? false
                    : (i + 1 >= items.size() || DomOrderItem.SET.equals(items.get(i + 1).getKind()));
            out.add(x);
            if (lastOfBlock) for (int k = 0; k < spare; k++) {
                Item it = new Item();
                it.setKind(DomOrderItem.ITEM);
                it.setQtyNum("1");
                it.setQtyUnit("ea");
                out.add(it);
            }
        }
        items = out;
    }

    private static String plain(BigDecimal v) { return v == null ? "" : v.stripTrailingZeros().toPlainString(); }
    private static boolean empty(String s) { return s == null || s.isBlank(); }
}
