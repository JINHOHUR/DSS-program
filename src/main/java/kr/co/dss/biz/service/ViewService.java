package kr.co.dss.biz.service;

import kr.co.dss.biz.BizType;
import kr.co.dss.biz.domain.Deal;
import kr.co.dss.biz.domain.StageLog;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;

/** 안건 목록 보기 — 외자 5종 */
@Service
public class ViewService {
    private final DealService deals;
    private final MasterService master;
    private final SettingService settings;

    public ViewService(DealService deals, MasterService master, SettingService settings) {
        this.deals = deals; this.master = master; this.settings = settings;
    }

    public record Col(String key, String title, String align) {}
    public record Row(Long id, List<String> values, String tag) {}
    public record View(BizType biz, String key, String label, List<Col> cols) {}
    public record Result(View view, List<Row> rows, String summary) {}

    private static Col c(String k, String t) { return new Col(k, t, "c"); }
    private static Col l(String k, String t) { return new Col(k, t, "l"); }
    private static Col r(String k, String t) { return new Col(k, t, "r"); }

    // ---------------------------------------------------------------- 외자
    public static final List<View> FX_VIEWS = List.of(
        new View(BizType.FX, "all", "전체", List.of(
            c("docNo", "관리번호"), l("customer", "고객사"), l("endUser", "최종고객사"), l("model", "모델 / 품명"),
            c("qty", "수량"), c("quoteDue", "견적마감"), l("po", "P.O 번호"), l("stage", "진행단계"), c("prog", "진척"),
            c("fca", "FCA"), l("next", "다음 기한"), c("owner", "담당"), c("status", "상태"))),
        new View(BizType.FX, "order", "발주 · 납기 2~3", List.of(
            c("docNo", "관리번호"), l("customer", "고객사"), l("model", "모델 / 품명"), c("qty", "수량"),
            l("po", "P.O 번호"), c("poDate", "P.O 접수"), l("debit", "Debit Note"), l("offer", "Offer Sheet"),
            c("fca", "FCA"), c("dday", "D-Day"), c("s2", "2. P.O 접수"), c("s3", "3. 공급사 주문"),
            r("amount", "금액"), c("cur", "통화"))),
        new View(BizType.FX, "lc", "신용장 4", List.of(
            c("docNo", "관리번호"), l("customer", "고객사"), l("po", "P.O 번호"), c("fca", "FCA"),
            c("reqDue", "개설요청 기한"), c("reqDday", "D-Day"), l("bank", "개설은행"), l("lcNo", "L/C 번호"),
            c("open", "개설일"), c("ship", "Latest shipment"), c("exp", "Expiry date"), c("expDday", "만료"),
            c("rule", "적용규칙"), l("amend", "Amend"))),
        new View(BizType.FX, "ship", "선적 · 서류 5~7", List.of(
            c("docNo", "관리번호"), l("customer", "고객사"), l("po", "P.O 번호"), c("fca", "FCA"),
            c("ship", "Latest shipment"), c("s5", "5. 서류 수령"), c("s6", "6. 서류 발송"), c("s7", "7. C/O 발급"),
            c("exp", "L/C 만료"), l("state", "상태"), l("memo", "메모"))),
        new View(BizType.FX, "comm", "커미션 8", List.of(
            c("docNo", "관리번호"), l("customer", "고객사"), l("po", "P.O 번호"), r("amount", "납품금액"),
            c("cur", "통화"), c("rate", "요율%"), r("camt", "커미션 금액"), l("inv", "청구서 번호"),
            c("billed", "청구일"), c("passed", "경과"), c("recv", "수령일"), c("state", "상태")))
    );

    public List<View> views(BizType biz) { return FX_VIEWS; }

    public View view(BizType biz, String key) {
        return views(biz).stream().filter(v -> v.key().equals(key)).findFirst().orElse(views(biz).get(0));
    }

    public Result build(BizType biz, String viewKey, List<Deal> list) {
        View v = view(biz, viewKey);
        List<Row> rows = new ArrayList<>();
        for (Deal d : list) {
            Set<Integer> done = deals.doneSet(d.getId());
            Map<Integer, StageLog> st = deals.stageMap(d);
            rows.add(fxRow(v.key(), d, done, st));
        }
        return new Result(v, rows, summary(v.key(), rows));
    }

    // ---- 외자 행 ---------------------------------------------------------------
    private Row fxRow(String key, Deal d, Set<Integer> done, Map<Integer, StageLog> st) {
        switch (key) {
            case "order": {
                Integer n = Dates.dday(d.getFcaDate());
                String tag = done.contains(5) ? "" : tagByDays(n);
                return new Row(d.getId(), List.of(d.getDocNo(), d.customerName(), nz(d.getModel()), d.qtyText(),
                        nz(d.getPoNo()), Dates.iso(d.getPoDate()), nz(d.getDebitNo()), nz(d.getOfferNo()),
                        Dates.iso(d.getFcaDate()), Dates.ddayText(n), doneDate(st, 2), doneDate(st, 3),
                        Dates.money(d.getAmount()), nz(d.getCurrency())), tag);
            }
            case "lc": {
                LocalDate due = deals.lcRequestDue(d);
                Integer n = Dates.dday(due);
                int[] r = master.lcRule(d.customerCode());
                boolean custom = master.hasCustomRule(d.customerCode());
                String tag = !done.contains(4) ? tagByDays(n) : (isSet(d.getLcNo()) ? "ok" : "");
                return new Row(d.getId(), List.of(d.getDocNo(), d.customerName(), nz(d.getPoNo()), Dates.iso(d.getFcaDate()),
                        done.contains(4) ? "―" : Dates.iso(due), done.contains(4) ? "완료" : Dates.ddayText(n),
                        nz(d.getLcBank()), nz(d.getLcNo()), Dates.iso(d.getLcOpenDate()), Dates.iso(d.getLatestShipment()),
                        Dates.iso(d.getExpiryDate()), Dates.ddayText(Dates.dday(d.getExpiryDate())),
                        "+" + r[0] + "/+" + r[1] + "일" + (custom ? " ★" : ""), nz(d.getLcAmend())), tag);
            }
            case "ship": {
                String state, tag;
                if (done.contains(7)) { state = "서류 완료"; tag = "ok"; }
                else if (done.contains(6)) { state = "C/O 발급 대기"; tag = "soon"; }
                else if (done.contains(5)) { state = "고객사 발송 대기"; tag = "soon"; }
                else {
                    Integer n = Dates.dday(d.getLatestShipment());
                    if (n != null && n < 0) { state = "선적기한 경과"; tag = "late"; }
                    else if (n != null && n <= 7) { state = "선적서류 수령 대기"; tag = "soon"; }
                    else { state = "선적 전"; tag = ""; }
                }
                return new Row(d.getId(), List.of(d.getDocNo(), d.customerName(), nz(d.getPoNo()), Dates.iso(d.getFcaDate()),
                        Dates.iso(d.getLatestShipment()), doneDate(st, 5), doneDate(st, 6), doneDate(st, 7),
                        Dates.iso(d.getExpiryDate()), state, memo(st, 5, 6, 7)), tag);
            }
            case "comm": {
                int due = settings.commDue();
                String passed = "", state, tag;
                if (d.getCommReceived() != null) { state = "수령 완료"; tag = "ok"; }
                else if (d.getCommBilled() != null) {
                    long n = ChronoUnit.DAYS.between(d.getCommBilled(), LocalDate.now());
                    passed = n + "일";
                    if (n >= due) { state = "입금 지연"; tag = "late"; } else { state = "입금 대기"; tag = "soon"; }
                } else if (done.contains(7)) { state = "청구 필요"; tag = "soon"; }
                else { state = "―"; tag = ""; }
                return new Row(d.getId(), List.of(d.getDocNo(), d.customerName(), nz(d.getPoNo()), Dates.money(d.getAmount()),
                        nz(d.getCurrency()), num(d.getCommRate()), Dates.money(d.getCommAmount()), nz(d.getCommInvoiceNo()),
                        Dates.iso(d.getCommBilled()), passed, Dates.iso(d.getCommReceived()), state), tag);
            }
            default: {
                DealService.Progress p = deals.progress(d);
                DealService.Deadline dl = deals.nextDeadline(d, done);
                String tag = d.isClosed() ? "done" : dl.tag();
                return new Row(d.getId(), List.of(d.getDocNo(), d.customerName(), d.endUserName(), nz(d.getModel()),
                        d.qtyText(), Dates.iso(d.getQuoteDue()), nz(d.getPoNo()), p.nextText(), p.ratio(),
                        Dates.iso(d.getFcaDate()), dl.text(), nz(d.getOwner()), d.getStatus()), tag);
            }
        }
    }

    // ---- 합계 ------------------------------------------------------------------
    private String summary(String key, List<Row> rows) {
        switch (key) {
            case "order": return rows.size() + "건    금액 합계 " + Dates.money(sum(rows, 12));
            case "lc": {
                long opened = rows.stream().filter(r -> !r.values().get(7).isBlank()).count();
                return rows.size() + "건    개설완료 " + opened + "건 / 미개설 " + (rows.size() - opened) + "건";
            }
            case "ship": return rows.size() + "건    서류 완료 " + rows.stream().filter(r -> "ok".equals(r.tag())).count() + "건";
            case "comm": {
                BigDecimal billed = BigDecimal.ZERO, recv = BigDecimal.ZERO;
                for (Row r : rows) {
                    BigDecimal amt = Dates.parseMoney(r.values().get(6));
                    if (amt == null) continue;
                    if (!r.values().get(8).isBlank()) billed = billed.add(amt);
                    if (!r.values().get(10).isBlank()) recv = recv.add(amt);
                }
                return rows.size() + "건    청구 " + Dates.money(billed) + "    수령 " + Dates.money(recv)
                        + "    미수 " + Dates.money(billed.subtract(recv));
            }
            default: return rows.size() + "건";
        }
    }

    private static BigDecimal sum(List<Row> rows, int idx) {
        BigDecimal t = BigDecimal.ZERO;
        for (Row r : rows) {
            if (idx >= r.values().size()) continue;
            BigDecimal v = Dates.parseMoney(r.values().get(idx));
            if (v != null) t = t.add(v);
        }
        return t;
    }
    private static String doneDate(Map<Integer, StageLog> st, int no) {
        StageLog s = st.get(no);
        return s == null || s.getDoneDate() == null ? "―" : s.getDoneDate().toString();
    }
    private static String memo(Map<Integer, StageLog> st, int... nos) {
        List<String> out = new ArrayList<>();
        for (int n : nos) {
            StageLog s = st.get(n);
            if (s != null && s.getMemo() != null && !s.getMemo().isBlank()) out.add(s.getMemo());
        }
        return String.join(" / ", out);
    }
    private static String tagByDays(Integer n) {
        if (n == null) return "";
        return n < 0 ? "late" : (n <= 7 ? "soon" : "");
    }
    private static String nz(String s) { return s == null ? "" : s; }
    private static boolean isSet(String s) { return s != null && !s.isBlank(); }
    private static String num(BigDecimal v) { return v == null ? "" : v.stripTrailingZeros().toPlainString(); }
}
