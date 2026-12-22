package kr.co.dss.biz.web;

import kr.co.dss.biz.BizType;
import kr.co.dss.biz.domain.Deal;
import kr.co.dss.biz.service.AlertService;
import kr.co.dss.biz.service.Dates;
import kr.co.dss.biz.service.DealService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.math.BigDecimal;
import java.util.*;

@Controller
public class DashboardController {
    private final DealService deals;
    private final AlertService alerts;

    public DashboardController(DealService deals, AlertService alerts) { this.deals = deals; this.alerts = alerts; }

    public record CustRow(String biz, String name, int cnt, int late, int soon, String amount, String tag) {}

    /** 업무별 요약 카드 */
    public record Card(BizType biz, String url, int total, int active, long late, long soon,
                       long money, String moneyLabel) {
        public String label() { return biz.label(); }
        public String desc() { return biz.desc(); }
    }

    /** 첫 화면 — 외자 현황으로 보낸다 (내자 현황은 없앴다) */
    @GetMapping("/")
    public String home() { return "redirect:/fx"; }

    @GetMapping("/{biz:fx}")
    public String biz(@PathVariable BizType biz, Model m) {
        return render(biz, m);
    }

    private String render(BizType biz, Model m) {
        List<Deal> all = deals.all(biz);
        List<AlertService.Alert> al = new ArrayList<>(alerts.compute(biz));
        long late = al.stream().filter(x -> "지연".equals(x.level())).count();
        long soon = al.stream().filter(x -> "임박".equals(x.level())).count();
        long money = all.stream().filter(d -> d.getCommBilled() != null && d.getCommReceived() == null).count();
        int active = (int) all.stream().filter(d -> "진행중".equals(d.getStatus())).count();
        List<Card> cards = List.of(new Card(biz, "/" + biz.code().toLowerCase(), all.size(), active,
                late, soon, money, "커미션 미수령"));
        int total = all.size();
        al.sort(Comparator.comparing((AlertService.Alert x) ->
                        switch (x.level()) { case "지연" -> 0; case "임박" -> 1; case "확인" -> 2; default -> 3; })
                .thenComparing(x -> x.dday() == null ? 9999 : x.dday()));

        // 고객사별 집계
        Map<String, int[]> by = new LinkedHashMap<>();          // biz|name -> [cnt, late, soon]
        Map<String, BigDecimal> amt = new HashMap<>();
        for (Deal d : all) {
            if (!"진행중".equals(d.getStatus())) continue;
            String k = biz.code() + "|" + (d.customerName().isBlank() ? "(미지정)" : d.customerName());
            by.computeIfAbsent(k, x -> new int[3])[0]++;
            if (d.getAmount() != null) amt.merge(k, d.getAmount(), BigDecimal::add);
        }
        for (AlertService.Alert a : al) {
            String k = a.biz().code() + "|" + (a.customer().isBlank() ? "(미지정)" : a.customer());
            int[] v = by.get(k);
            if (v == null) continue;
            if ("지연".equals(a.level())) v[1]++; else if ("임박".equals(a.level())) v[2]++;
        }
        List<CustRow> rows = new ArrayList<>();
        by.entrySet().stream().sorted((x, y) -> y.getValue()[0] - x.getValue()[0]).forEach(e -> {
            int[] v = e.getValue();
            String[] kv = e.getKey().split("\\|", 2);
            rows.add(new CustRow(BizType.of(kv[0]).label(), kv[1], v[0], v[1], v[2],
                    Dates.money(amt.get(e.getKey())), v[1] > 0 ? "late" : (v[2] > 0 ? "soon" : "")));
        });

        m.addAttribute("biz", biz);
        m.addAttribute("cards", cards);
        m.addAttribute("alerts", al.size() > 60 ? al.subList(0, 60) : al);
        m.addAttribute("total", total);
        m.addAttribute("active", active);
        m.addAttribute("late", late);
        m.addAttribute("soon", soon);
        m.addAttribute("byCustomer", rows);
        m.addAttribute("showBiz", false);
        m.addAttribute("active_menu", "dash-" + biz.code().toLowerCase());
        return "dashboard";
    }
}
