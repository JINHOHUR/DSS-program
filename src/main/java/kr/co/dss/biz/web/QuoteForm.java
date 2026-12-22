package kr.co.dss.biz.web;

import kr.co.dss.biz.domain.Quote;
import kr.co.dss.biz.domain.QuoteItem;
import kr.co.dss.biz.service.Dates;
import lombok.Getter;
import lombok.Setter;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** 견적서 작성 폼 — 금액은 콤마가 있어도 숫자로 읽는다 */
@Getter @Setter
public class QuoteForm {
    private static final int MIN_ROWS = 12;

    private String quoteNo, customer, title, validTerm, dueTerm, payTerms, specialNote, status, note;
    /** 양식 — NORMAL(일반) · SET(세트) */
    private String formType = Quote.NORMAL;
    private String setTitle, setCount;

    /** 'Y' 면 저장할 때 견적서 파일을 만들지 않는다 */
    private String fileOff = "N";
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) private LocalDate issueDate, sentDate;
    private Long cableId;
    private List<Item> items = new ArrayList<>();

    @Getter @Setter
    public static class Item {
        private String kind = QuoteItem.ITEM;
        private String noText, name, spec, lenM, qtyNum, qtyUnit, unitPrice, amount, priceText;
        /** 세트 머리줄의 목표 금액 · 단가 고정 여부 */
        private String targetAmount;
        private boolean fixed;
        /** 품명 · 규격 · 단가가 모두 비면 빈 줄 (수량만 미리 적혀 있는 세트 블록 줄도 빈 줄) */
        public boolean isEmpty() {
            return blank(name) && blank(spec) && blank(unitPrice) && blank(priceText);
        }
        private static boolean blank(String s) { return s == null || s.isBlank(); }
    }

    public static QuoteForm blank(String no) { return blank(no, Quote.NORMAL); }

    /** 새 견적서 — 세트 양식이면 Source · Bias 블록을 미리 깔아 둔다 */
    public static QuoteForm blank(String no, String formType) {
        QuoteForm f = new QuoteForm();
        f.quoteNo = no;
        f.issueDate = LocalDate.now();
        f.validTerm = "발행일로 부터 4주";
        f.dueTerm = "발주 후 4주";
        f.payTerms = "납입 후 결제 조건";
        f.status = "작성중";
        f.formType = Quote.SET.equals(formType) ? Quote.SET : Quote.NORMAL;
        if (f.isSet()) {
            f.setCount = "1";
            f.addBlock("1.", "*Sourse(13.56MHz)", 9);
            f.addBlock("2.", "*Bias(4.00MHz)", 9);
        } else f.pad();
        return f;
    }

    public boolean isSet() { return Quote.SET.equals(formType); }

    /** 세트 블록 한 묶음 (머리줄 + 빈 품목 줄) */
    public void addBlock(String no, String name, int rows) {
        Item head = new Item();
        head.setKind(QuoteItem.SET);
        head.setNoText(no);
        head.setName(name);
        head.setQtyUnit("sets");
        items.add(head);
        for (int i = 0; i < rows; i++) {
            Item it = new Item();
            it.setKind(QuoteItem.ITEM);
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
            Item it = items.get(i);
            if (QuoteItem.SET.equals(it.getKind())) {
                cur = new Block(i, new ArrayList<>());
                out.add(cur);
            } else if (cur != null) cur.rows().add(i);
        }
        return out;
    }

    public record Block(int head, List<Integer> rows) {}

    public static QuoteForm of(Quote q) {
        QuoteForm f = new QuoteForm();
        f.formType = q.getFormType(); f.setTitle = q.getSetTitle(); f.setCount = plain(q.getSetCount());
        f.fileOff = q.getFileOff();
        f.quoteNo = q.getQuoteNo(); f.issueDate = q.getIssueDate(); f.customer = q.getCustomer();
        f.title = q.getTitle(); f.validTerm = q.getValidTerm(); f.dueTerm = q.getDueTerm();
        f.payTerms = q.getPayTerms(); f.specialNote = q.getSpecialNote(); f.status = q.getStatus();
        f.sentDate = q.getSentDate(); f.cableId = q.getCableId(); f.note = q.getNote();
        for (QuoteItem x : q.getItems()) {
            Item it = new Item();
            it.kind = x.getKind(); it.noText = x.getNoText(); it.name = x.getName(); it.spec = x.getSpec();
            it.lenM = plain(x.getLenM()); it.qtyNum = plain(x.getQtyNum()); it.qtyUnit = x.getQtyUnit();
            it.unitPrice = plain(x.getUnitPrice()); it.amount = plain(x.getAmount()); it.priceText = x.getPriceText();
            it.targetAmount = plain(x.getTargetAmount());
            f.items.add(it);
        }
        if (f.isSet()) f.padBlocks(3); else f.pad();
        return f;
    }

    /** 세트 견적을 다시 열 때 — 블록마다 빈 품목 줄을 몇 개 붙여 품목을 더 넣을 수 있게 한다 */
    public void padBlocks(int spare) {
        List<Item> out = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) {
            Item x = items.get(i);
            boolean lastOfBlock = !QuoteItem.SET.equals(x.getKind())
                    && (i + 1 >= items.size() || QuoteItem.SET.equals(items.get(i + 1).getKind()));
            out.add(x);
            if (lastOfBlock) for (int k = 0; k < spare; k++) {
                Item it = new Item();
                it.setKind(QuoteItem.ITEM);
                it.setQtyNum("1");
                it.setQtyUnit("ea");
                out.add(it);                      // 품명을 적지 않으면 저장할 때 빠진다
            }
        }
        items = out;
    }

    public void pad() { while (items.size() < MIN_ROWS) items.add(new Item()); }

    /** 화면 값 → 저장할 견적서 */
    public Quote toQuote() {
        Quote q = new Quote();
        q.setQuoteNo(quoteNo); q.setIssueDate(issueDate); q.setCustomer(customer); q.setTitle(title);
        q.setValidTerm(validTerm); q.setDueTerm(dueTerm); q.setPayTerms(payTerms); q.setSpecialNote(specialNote);
        q.setStatus(status); q.setSentDate(sentDate); q.setCableId(cableId); q.setNote(note);
        q.setFormType(Quote.SET.equals(formType) ? Quote.SET : Quote.NORMAL);
        q.setSetTitle(setTitle);
        q.setSetCount(Dates.parseMoney(setCount));
        q.setFileOff("Y".equals(fileOff) ? "Y" : "N");
        return q;
    }

    public List<QuoteItem> toItems() {
        List<QuoteItem> out = new ArrayList<>();
        for (Item x : items) {
            if (x == null || x.isEmpty()) continue;
            QuoteItem it = new QuoteItem();
            it.setKind(x.kind == null || x.kind.isBlank() ? QuoteItem.ITEM : x.kind);
            it.setNoText(x.noText); it.setName(x.name); it.setSpec(x.spec);
            it.setLenM(Dates.parseMoney(x.lenM));
            it.setQtyNum(Dates.parseMoney(x.qtyNum)); it.setQtyUnit(x.qtyUnit);
            it.setUnitPrice(Dates.parseMoney(x.unitPrice));
            it.setAmount(Dates.parseMoney(x.amount));
            it.setPriceText(x.priceText);
            it.setFixed(x.fixed);
            it.setTargetAmount(Dates.parseMoney(x.targetAmount));   // 목표 금액은 늘 1세트 기준
            out.add(it);
        }
        return out;
    }

    private static String plain(java.math.BigDecimal v) {
        return v == null ? null : v.stripTrailingZeros().toPlainString();
    }
}
