package kr.co.dss.biz.service;

import kr.co.dss.biz.BizType;
import kr.co.dss.biz.auth.UserContext;
import kr.co.dss.biz.domain.Approver;
import kr.co.dss.biz.domain.DomOrder;
import kr.co.dss.biz.domain.Loan;
import kr.co.dss.biz.domain.NoticeRead;
import kr.co.dss.biz.domain.Quote;
import kr.co.dss.biz.repo.Repos.NoticeReadRepo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * 알림 — 오른쪽 위 <b>종(🔔)</b> 에 <b>건별로</b> 모아 보여 준다.
 * <p>알림은 세 가지로 갈린다.
 * <ol>
 *   <li><b>전체 설정</b> — [사용자 · 결재 권한] 화면의 「알림 설정」 (끄면 아무도 못 본다)</li>
 *   <li><b>성격</b> — <b>정보확인용</b>(보고 [확인] 누르면 끝) · <b>승인용</b>(그 일이 실제로 처리돼야 사라짐)</li>
 *   <li><b>사람마다</b> — 그 사람의 [시스템 접근 / 역할] 화면의 「받을 알림」</li>
 * </ol>
 */
@Service
public class NotifyService {
    /** 알림 성격 */
    public static final String INFO = "INFO", APPROVE = "APPROVE";
    /** 종에 한 종류당 보여 주는 줄 수 */
    private static final int SHOW = 6;

    private final SettingService settings;
    private final ApproverService approvers;
    private final LoanService loans;
    private final DomOrderService orders;
    private final QuoteService quotes;
    private final AlertService fx;
    private final NoticeReadRepo reads;

    public NotifyService(SettingService settings, ApproverService approvers, LoanService loans,
                         DomOrderService orders, QuoteService quotes, AlertService fx, NoticeReadRepo reads) {
        this.settings = settings; this.approvers = approvers; this.loans = loans;
        this.orders = orders; this.quotes = quotes; this.fx = fx; this.reads = reads;
    }

    /** 알림 한 종류 — 설정 화면에 그대로 보여 준다 */
    public record Kind(String key, String label, String how, boolean on, String type, int count) {
        public boolean isApprove() { return APPROVE.equals(type); }
        public String typeText() { return isApprove() ? "승인용" : "정보확인용"; }
    }

    /** 종에 걸리는 한 건 */
    public record Item(String kind, String level, String title, String detail, String url,
                       String refId, boolean approve) {
        public String tag() { return level; }
        public String typeText() { return approve ? "승인 필요" : "확인"; }
    }

    /** 종에 걸리는 한 묶음 (종류별) */
    public record Group(String kind, String label, String type, boolean approve,
                        int count, List<Item> items, String moreUrl) {
        public boolean more() { return count > items.size(); }
        public String typeText() { return approve ? "승인용" : "정보확인용"; }
    }

    // ---- 설정 ------------------------------------------------------------------
    /** 그 알림의 성격 — 정보확인용(INFO) · 승인용(APPROVE) */
    public String type(String kind) {
        String v = settings.get("alert_" + kind + "_type", defaultType(kind));
        return APPROVE.equalsIgnoreCase(v.trim()) ? APPROVE : INFO;
    }

    /** 처음 값 — 결재 · 회수처럼 실제로 처리해야 하는 일은 승인용 */
    private static String defaultType(String kind) {
        return "fx".equals(kind) ? INFO : APPROVE;
    }

    private boolean on(String kind) {
        return switch (kind) {
            case "loan" -> settings.alertLoanOn();
            case "order" -> settings.alertOrderOn();
            case "quote" -> settings.alertQuoteOn();
            case "fx" -> settings.alertFxOn();
            default -> false;
        };
    }

    private boolean mineOf(String kind) {
        return switch (kind) {
            case "loan" -> mine(Approver::isAlLoanOk);
            case "order" -> mine(Approver::isAlOrderOk);
            case "quote" -> mine(Approver::isAlQuoteOk);
            case "fx" -> mine(Approver::isAlFxOk);
            default -> false;
        };
    }

    /** 지금 로그인한 사람이 이 알림을 받는가 */
    private boolean mine(Predicate<Approver> pick) {
        Approver a = approvers.byUserId(UserContext.id()).orElse(null);
        if (a == null) return true;                      // 등록되지 않은 사용자 — 전체 설정만 따른다
        return a.isActive() && pick.test(a);
    }

    // ---- 「확인」 기록 ------------------------------------------------------------
    private Set<String> readSet(String kind) {
        Set<String> s = new HashSet<>();
        try {
            for (NoticeRead r : reads.findByUserIdIgnoreCaseAndKind(nz(UserContext.id()), kind)) s.add(r.getRefId());
        } catch (Exception ignore) { }
        return s;
    }

    /** 정보확인용 알림 한 건을 「확인」 으로 적는다 */
    @Transactional
    public void read(String kind, String refId) {
        if (kind == null || refId == null || kind.isBlank() || refId.isBlank()) return;
        if (APPROVE.equals(type(kind))) return;                 // 승인용은 확인으로 지울 수 없다
        String me = nz(UserContext.id());
        if (readSet(kind).contains(refId)) return;
        NoticeRead r = new NoticeRead();
        r.setUserId(me); r.setKind(kind); r.setRefId(refId); r.setReadAt(LocalDateTime.now());
        reads.save(r);
    }

    /** 지금 종에 보이는 정보확인용 알림을 모두 「확인」 으로 적는다 */
    @Transactional
    public int readAll() {
        int n = 0;
        for (Group g : groups(true))
            if (!g.approve())
                for (Item it : g.items()) { read(g.kind(), it.refId()); n++; }
        return n;
    }

    // ---- 종에 담을 알림 --------------------------------------------------------
    /** 종에 걸리는 묶음들 — all=true 면 줄 수를 자르지 않는다 */
    public List<Group> groups(boolean all) {
        List<Group> out = new ArrayList<>();
        add(out, "loan", "인수품 회수", "/dm/loans?state=미회수", loanItems(), all);
        add(out, "order", "발주서 결재 대기", "/dm/orders", orderItems(), all);
        add(out, "quote", "견적서 결재 대기", "/dm/quotes", quoteItems(), all);
        add(out, "fx", "외자 기한", "/fx", fxItems(), all);
        return out;
    }

    public List<Group> groups() { return groups(false); }

    private void add(List<Group> out, String kind, String label, String moreUrl, List<Item> items, boolean all) {
        if (!on(kind) || !mineOf(kind)) return;
        boolean approve = APPROVE.equals(type(kind));
        List<Item> keep = new ArrayList<>();
        Set<String> read = approve ? Set.of() : readSet(kind);       // 승인용은 「확인」 을 보지 않는다
        for (Item it : items) if (!read.contains(it.refId())) keep.add(it);
        if (keep.isEmpty()) return;
        List<Item> show = all || keep.size() <= SHOW ? keep : keep.subList(0, SHOW);
        out.add(new Group(kind, label, type(kind), approve, keep.size(), show, moreUrl));
    }

    /** 종에 찍을 숫자 — 보이는 알림 건수 */
    public int noticeCount() {
        int n = 0;
        for (Group g : groups(true)) n += g.count();
        return n;
    }

    /** 지금 종에 「확인」 으로 지울 수 있는 알림이 있는가 */
    public boolean hasInfo() {
        for (Group g : groups(true)) if (!g.approve()) return true;
        return false;
    }

    // ---- 건별로 모으기 ---------------------------------------------------------
    private List<Item> loanItems() {
        List<Item> out = new ArrayList<>();
        try {
            for (Loan l : loans.alerts()) {
                Integer d = Dates.dday(l.getDueDate());
                String lv = d != null && d < 0 ? "late" : "soon";
                String who = nz(l.getCustomer());
                String what = nz(l.getModel()).isBlank() ? nz(l.getProduct()) : l.getModel();
                out.add(new Item("loan", lv, (who.isBlank() ? "" : who + " · ") + cut(what, 40),
                        "회수예정 " + Dates.iso(l.getDueDate()) + " (" + Dates.ddayText(d) + ")",
                        "/dm/loans/" + l.getId(), String.valueOf(l.getId()), APPROVE.equals(type("loan"))));
            }
        } catch (Exception ignore) { }
        return out;
    }

    private List<Item> orderItems() {
        List<Item> out = new ArrayList<>();
        try {
            for (DomOrderService.Line line : orders.list(null, null, null, null)) {
                DomOrder o = line.o();
                if (o.isApproved()) continue;
                out.add(new Item("order", "soon",
                        (o.getOrderNo() == null ? "(번호 없음)" : o.getOrderNo())
                                + (o.getVendorName() == null ? "" : " · " + cut(o.getVendorName(), 20)),
                        cut(o.titleText(), 34) + " · " + Dates.money(o.total()) + "원",
                        "/dm/orders/" + o.getId(), String.valueOf(o.getId()), APPROVE.equals(type("order"))));
            }
        } catch (Exception ignore) { }
        return out;
    }

    private List<Item> quoteItems() {
        List<Item> out = new ArrayList<>();
        try {
            for (Quote q : quotes.list("전체", "", "")) {
                if (q.isApproved() || "취소".equals(q.getStatus())) continue;
                out.add(new Item("quote", "soon",
                        q.getQuoteNo() + (q.getCustomer() == null ? "" : " · " + cut(q.getCustomer(), 20)),
                        cut(q.getTitle(), 34) + " · " + q.supplyText() + "원",
                        "/dm/quotes/" + q.getId(), String.valueOf(q.getId()), APPROVE.equals(type("quote"))));
            }
        } catch (Exception ignore) { }
        return out;
    }

    private List<Item> fxItems() {
        List<Item> out = new ArrayList<>();
        try {
            for (AlertService.Alert x : fx.compute(BizType.FX)) {
                if (!"지연".equals(x.level()) && !"임박".equals(x.level())) continue;
                out.add(new Item("fx", "지연".equals(x.level()) ? "late" : "soon",
                        nz(x.docNo()) + " · " + nz(x.item()),
                        cut(x.customer(), 20) + (x.dday() == null ? "" : " · " + x.ddayText()),
                        x.dealId() == null ? "/fx" : "/fx/deals/" + x.dealId(),
                        x.dealId() + ":" + nz(x.item()), APPROVE.equals(type("fx"))));
            }
        } catch (Exception ignore) { }
        return out;
    }

    // ---- 알림 설정 화면 --------------------------------------------------------
    /** 알림 종류 — 켜짐 여부 · 성격 · 지금 건수 */
    public List<Kind> kinds() {
        List<Kind> out = new ArrayList<>();
        out.add(new Kind("loan", "인수품 회수", "회수예정일 " + settings.loanLead() + "일 전부터 (지연은 계속)",
                settings.alertLoanOn(), type("loan"), loanItems().size()));
        out.add(new Kind("order", "발주서 결재 대기", "결재가 안 된 발주서가 있으면",
                settings.alertOrderOn(), type("order"), orderItems().size()));
        out.add(new Kind("quote", "견적서 결재 대기", "결재가 안 된 견적서가 있으면 (취소 건 제외)",
                settings.alertQuoteOn(), type("quote"), quoteItems().size()));
        out.add(new Kind("fx", "외자 기한", "기한 " + settings.horizon() + "일 앞까지 (지연은 계속)",
                settings.alertFxOn(), type("fx"), fxItems().size()));
        return out;
    }

    /** 알림 설정 저장 — 켜기/끄기 · 성격 · 기준(일) */
    @Transactional
    public void saveSettings(boolean loanOn, String loanType, int loanLead,
                             boolean orderOn, String orderType,
                             boolean quoteOn, String quoteType,
                             boolean fxOn, String fxType, int horizon) {
        settings.set("alert_loan_on", loanOn ? "Y" : "N");
        settings.set("alert_order_on", orderOn ? "Y" : "N");
        settings.set("alert_quote_on", quoteOn ? "Y" : "N");
        settings.set("alert_fx_on", fxOn ? "Y" : "N");
        setType("loan", loanType);
        setType("order", orderType);
        setType("quote", quoteType);
        setType("fx", fxType);
        if (loanLead >= 0) settings.set("loan_lead", String.valueOf(loanLead));
        if (horizon >= 0) settings.set("horizon", String.valueOf(horizon));
    }

    private void setType(String kind, String v) {
        String t = APPROVE.equalsIgnoreCase(nz(v).trim()) ? APPROVE : INFO;
        if (!t.equals(type(kind)) && INFO.equals(t)) clearReads(kind);   // 승인용 → 정보확인용 으로 바뀌면 자취를 비운다
        settings.set("alert_" + kind + "_type", t);
    }

    /** 그 종류의 「확인」 자취를 모두 지운다 (성격이 바뀌면 처음부터 다시 본다) */
    @Transactional
    public void clearReads(String kind) {
        try {
            for (NoticeRead r : reads.findAll())
                if (r.getKind() != null && r.getKind().equals(kind)) reads.delete(r);
        } catch (Exception ignore) { }
    }

    // ---- 숫자만 (설정 화면 · 옛 화면) ---------------------------------------------
    public long orderWaiting() { return orderItems().size(); }
    public long quoteWaiting() { return quoteItems().size(); }

    private static String nz(String s) { return s == null ? "" : s; }
    private static String cut(String s, int n) {
        String t = nz(s).replace("\n", " ").trim();
        return t.length() <= n ? t : t.substring(0, n) + "…";
    }
}
