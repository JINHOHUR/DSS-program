package kr.co.dss.biz.web;

import kr.co.dss.biz.BizType;
import kr.co.dss.biz.domain.Cable;
import kr.co.dss.biz.service.CableService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/** 국내 발주 · 케이블 발주 진행 (/dm/orders/cables) — 접수부터 발주 · 입고 · 납품까지 6단계 */
@Controller
@RequestMapping("/dm/orders/cables")
public class CableController {
    private final CableService svc;

    public CableController(CableService svc) { this.svc = svc; }

    @GetMapping
    public String list(@RequestParam(defaultValue = "진행중") String step,
                       @RequestParam(defaultValue = "") String customer,
                       @RequestParam(defaultValue = "") String q, Model m) {
        List<Cable> rows = svc.list(step, customer, q);
        m.addAttribute("rows", rows);
        m.addAttribute("counts", svc.stepCounts());
        m.addAttribute("steps", Cable.STEPS);
        m.addAttribute("shortSteps", Cable.SHORT);
        m.addAttribute("step", step); m.addAttribute("customer", customer); m.addAttribute("q", q);
        m.addAttribute("customers", svc.customers());
        m.addAttribute("openCnt", svc.all().stream().filter(c -> !c.isClosed() && c.getDeliveryDate() == null).count());
        m.addAttribute("totalCnt", svc.all().size());
        m.addAttribute("back", "/dm/orders/cables?step=" + enc(step) + "&customer=" + enc(customer) + "&q=" + enc(q));
        common(m);
        return "cables/list";
    }

    @GetMapping("/new")
    public String create(Model m) {
        Cable c = new Cable();
        c.setQuoteNo(svc.suggestNo(LocalDate.now()));
        c.setRequestDate(LocalDate.now());
        c.setQtyUnit("EA");
        m.addAttribute("cable", c);
        m.addAttribute("orders", svc.linkable());
        common(m);
        return "cables/form";
    }

    @GetMapping("/{id}")
    public String edit(@PathVariable Long id, Model m, RedirectAttributes ra) {
        Optional<Cable> c = svc.get(id);
        if (c.isEmpty()) { ra.addFlashAttribute("err", "없는 건입니다."); return "redirect:/dm/orders/cables"; }
        m.addAttribute("cable", c.get());
        m.addAttribute("orders", svc.linkable());
        m.addAttribute("order", svc.order(c.get()).orElse(null));
        common(m);
        return "cables/form";
    }

    @PostMapping({"", "/{id}"})
    public String save(@PathVariable(required = false) Long id, @ModelAttribute("cable") Cable form,
                       RedirectAttributes ra) {
        try {
            Cable saved = svc.save(id, form);
            ra.addFlashAttribute("msg", (id == null ? "케이블 건을 등록했습니다 — " : "저장했습니다 — ")
                    + saved.getQuoteNo() + " (진척 " + saved.progress() + " · 다음 " + saved.nextText() + ")");
            return "redirect:/dm/orders/cables/" + saved.getId();
        } catch (Exception e) {
            ra.addFlashAttribute("err", e.getMessage());
            return id == null ? "redirect:/dm/orders/cables/new" : "redirect:/dm/orders/cables/" + id;
        }
    }

    /** 다음 단계로 — 그 단계의 날짜를 찍는다 */
    @PostMapping("/{id}/next")
    public String advance(@PathVariable Long id,
                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                          @RequestParam(defaultValue = "") String back, RedirectAttributes ra) {
        try { ra.addFlashAttribute("msg", svc.advance(id, date)); }
        catch (Exception e) { ra.addFlashAttribute("err", e.getMessage()); }
        return "redirect:" + safeBack(back, "/dm/orders/cables");
    }

    @PostMapping("/{id}/delete")
    public String delete(@PathVariable Long id, RedirectAttributes ra) {
        svc.delete(id);
        ra.addFlashAttribute("msg", "케이블 건을 지웠습니다.");
        return "redirect:/dm/orders/cables";
    }

    @GetMapping("/export.xlsx")
    public ResponseEntity<byte[]> export(@RequestParam(defaultValue = "전체") String step,
                                         @RequestParam(defaultValue = "") String customer,
                                         @RequestParam(defaultValue = "") String q) throws IOException {
        byte[] body = svc.excel(svc.list(step, customer, q));
        String name = "케이블 발주 진행_" + LocalDate.now() + ".xlsx";
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + enc(name).replace("+", "%20"))
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(body);
    }

    private void common(Model m) {
        m.addAttribute("biz", BizType.DM);
        m.addAttribute("steps", Cable.STEPS);
        m.addAttribute("shortSteps", Cable.SHORT);
        m.addAttribute("statuses", Cable.STATUSES);
        m.addAttribute("today", LocalDate.now().toString());
        m.addAttribute("active_menu", "cables");    // 왼쪽 메뉴의 [케이블 진행]
    }

    private static String safeBack(String back, String def) {
        return back != null && back.startsWith("/dm/orders/cables") && !back.contains("//") && !back.contains("\\")
                ? back : def;
    }
    private static String enc(String s) { return URLEncoder.encode(s == null ? "" : s, StandardCharsets.UTF_8); }
}
