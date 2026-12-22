package kr.co.dss.biz.web;

import kr.co.dss.biz.BizType;
import kr.co.dss.biz.domain.CsIcdUnit;
import kr.co.dss.biz.domain.CsItem;
import kr.co.dss.biz.domain.CsMove;
import kr.co.dss.biz.service.CsIcdService;
import kr.co.dss.biz.service.CsStockService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.*;

/** 내자 · CS 재고 관리 (/dm/stock) */
@Controller
@RequestMapping("/dm/stock")
public class CsStockController {
    private final CsStockService svc;
    private final CsIcdService icd;
    private final kr.co.dss.biz.service.ApproverService approvers;

    public CsStockController(CsStockService svc, CsIcdService icd,
                             kr.co.dss.biz.service.ApproverService approvers) {
        this.svc = svc; this.icd = icd; this.approvers = approvers;
    }

    /** 수정 권한 — [결재 권한] 에 등록된 관리자(CS 재고 수정 ✔)만. 아무도 등록하지 않았으면 모두 허용 */
    private boolean canEdit() { return approvers.canStockNow(); }

    /** 권한이 없으면 메시지를 남기고 true — 쓰기 동작은 여기서 멈춘다 */
    private boolean denied(RedirectAttributes ra) {
        if (canEdit()) return false;
        ra.addFlashAttribute("err", "CS 재고를 수정할 권한이 없습니다 — 보기(뷰어)만 가능합니다. "
                + "권한은 [결재 권한] 화면에서 관리자가 줍니다.");
        return true;
    }

    /** ICD 피팅 화면에 함께 보이는 제품(반출 part) 목록 */
    public static final String ICD_CAT = "ICD 피팅";

    public record CatTab(String name, long count) {}

    @GetMapping
    public String list(@RequestParam(defaultValue = "") String cat, @RequestParam(defaultValue = "") String sub,
                       @RequestParam(defaultValue = "") String q, @RequestParam(defaultValue = "전체") String filter,
                       @RequestParam(defaultValue = "") String all, Model m) {
        boolean allCats = "1".equals(all) || !q.isBlank();               // 검색 · [모든 분류] 는 분류를 가리지 않는다
        List<CsItem> every = svc.all();
        List<String> cats = svc.categories();
        if (cat.isBlank()) cat = cats.isEmpty() ? "" : cats.get(0);      // 분류 '전체' 는 없앴다 — 첫 분류로 연다
        List<CatTab> tabs = new ArrayList<>();
        for (String c : cats) {
            List<CsItem> in = every.stream().filter(i -> c.equals(i.getCategory())).toList();
            tabs.add(new CatTab(c, in.size()));
        }
        List<String> subs = svc.subs(cat);
        if (!sub.isBlank() && !subs.contains(sub)) sub = "";
        List<CsItem> shown = allCats ? svc.list("", "", q, filter) : svc.list(cat, sub, q, filter);
        m.addAttribute("subs", subs);
        m.addAttribute("sub", sub);
        m.addAttribute("allCats", allCats);
        m.addAttribute("all", "1".equals(all) ? "1" : "");
        LocalDate today = LocalDate.now();
        List<CsMove> month = svc.history(today.withDayOfMonth(1), today);
        m.addAttribute("items", shown);
        m.addAttribute("tabs", tabs);
        m.addAttribute("total", every.size());
        m.addAttribute("monthIn", month.stream().filter(x -> CsMove.IN.equals(x.getKind())).count());
        m.addAttribute("monthOut", month.stream().filter(x -> CsMove.OUT.equals(x.getKind())).count());
        m.addAttribute("cat", cat); m.addAttribute("q", q); m.addAttribute("filter", filter);
        m.addAttribute("back", "/dm/stock?cat=" + enc(cat) + "&sub=" + enc(sub) + "&q=" + enc(q) + "&filter=" + enc(filter)
                + ("1".equals(all) ? "&all=1" : ""));
        m.addAttribute("today", today.toString());
        if (ICD_CAT.equals(cat) && !allCats) {                            // ICD 피팅 — 제품 정보와 견적 대기 건수
            m.addAttribute("icdUnits", icd.all());
            m.addAttribute("icdPending", icd.pending());
        }
        common(m);
        return "stock/list";
    }

    /** 입고 · 출고 · 조정 — 목록의 [−][+] 버튼과 입출고 창에서 들어온다 */
    @PostMapping("/{id}/move")
    public String move(@PathVariable Long id, @RequestParam String kind, @RequestParam String qty,
                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                       @RequestParam(defaultValue = "") String partner, @RequestParam(defaultValue = "") String dealNo,
                       @RequestParam(defaultValue = "") String memo, @RequestParam(defaultValue = "") String back,
                       RedirectAttributes ra) {
        if (denied(ra)) return "redirect:" + safeBack(back, "/dm/stock");
        try { ra.addFlashAttribute("msg", svc.move(id, kind, CsStockService.num(qty), date, partner, dealNo, memo)); }
        catch (Exception e) { ra.addFlashAttribute("err", e.getMessage()); }
        ra.addFlashAttribute("hl", id);                                   // 방금 바꾼 줄 강조
        return "redirect:" + safeBack(back, "/dm/stock/" + id);
    }

    @GetMapping("/new")
    public String create(@RequestParam(defaultValue = "") String cat, @RequestParam(defaultValue = "") String sub, Model m) {
        CsItem i = new CsItem();
        i.setCategory(cat.isBlank() ? CsStockService.CATEGORIES.get(0) : cat);
        i.setSubCategory(sub.isBlank() ? null : sub);
        i.setUnit("개");
        m.addAttribute("item", i);
        m.addAttribute("moves", List.of());
        common(m);
        return "stock/form";
    }

    @GetMapping("/{id}")
    public String edit(@PathVariable Long id, Model m, RedirectAttributes ra) {
        Optional<CsItem> i = svc.get(id);
        if (i.isEmpty()) { ra.addFlashAttribute("err", "없는 품목입니다."); return "redirect:/dm/stock"; }
        m.addAttribute("item", i.get());
        m.addAttribute("moves", svc.history(id));
        m.addAttribute("today", LocalDate.now().toString());
        common(m);
        return "stock/form";
    }

    @PostMapping({"", "/{id}"})
    public String save(@PathVariable(required = false) Long id, @ModelAttribute("item") CsItem form,
                       @RequestParam(defaultValue = "") String initialQty, RedirectAttributes ra) {
        if (denied(ra)) return id == null ? "redirect:/dm/stock" : "redirect:/dm/stock/" + id;
        try {
            CsItem saved = svc.save(id, form, CsStockService.num(initialQty));
            ra.addFlashAttribute("msg", (id == null ? "품목을 등록했습니다 — " : "저장했습니다 — ") + CsStockService.label(saved));
            return "redirect:/dm/stock/" + saved.getId();
        } catch (Exception e) {
            ra.addFlashAttribute("err", e.getMessage());
            return id == null ? "redirect:/dm/stock/new" : "redirect:/dm/stock/" + id;
        }
    }

    @PostMapping("/{id}/delete")
    public String delete(@PathVariable Long id, RedirectAttributes ra) {
        if (denied(ra)) return "redirect:/dm/stock/" + id;
        svc.delete(id);
        ra.addFlashAttribute("msg", "품목을 지웠습니다 (입출고 이력은 남아 있습니다).");
        return "redirect:/dm/stock";
    }

    // ---- ICD 피팅 제품 (반출 part) -------------------------------------------------
    @GetMapping("/icd/new")
    public String icdNew(Model m) {
        CsIcdUnit u = new CsIcdUnit();
        u.setSite("LGD Paju");
        m.addAttribute("unit", u);
        m.addAttribute("statuses", CsIcdUnit.STATUSES);
        common(m);
        return "stock/icd";
    }

    @GetMapping("/icd/{id}")
    public String icdEdit(@PathVariable Long id, Model m, RedirectAttributes ra) {
        Optional<CsIcdUnit> u = icd.get(id);
        if (u.isEmpty()) { ra.addFlashAttribute("err", "없는 제품입니다."); return "redirect:/dm/stock?cat=" + enc(ICD_CAT); }
        m.addAttribute("unit", u.get());
        m.addAttribute("statuses", CsIcdUnit.STATUSES);
        common(m);
        return "stock/icd";
    }

    @PostMapping({"/icd", "/icd/{id}"})
    public String icdSave(@PathVariable(required = false) Long id, @ModelAttribute("unit") CsIcdUnit form, RedirectAttributes ra) {
        if (denied(ra)) return "redirect:/dm/stock?cat=" + enc(ICD_CAT);
        try {
            CsIcdUnit saved = icd.save(id, form);
            ra.addFlashAttribute("msg", (id == null ? "제품을 등록했습니다 — " : "저장했습니다 — ") + saved.label() + " (" + saved.getStatus() + ")");
        } catch (Exception e) { ra.addFlashAttribute("err", e.getMessage()); }
        return "redirect:/dm/stock?cat=" + enc(ICD_CAT);
    }

    /** 견적대기 ↔ 발주 뒤집기 (고객 발주가 들어오면 누른다) */
    @PostMapping("/icd/{id}/toggle")
    public String icdToggle(@PathVariable Long id, RedirectAttributes ra) {
        if (denied(ra)) return "redirect:/dm/stock?cat=" + enc(ICD_CAT);
        try { ra.addFlashAttribute("msg", icd.toggle(id)); }
        catch (Exception e) { ra.addFlashAttribute("err", e.getMessage()); }
        return "redirect:/dm/stock?cat=" + enc(ICD_CAT);
    }

    @PostMapping("/icd/{id}/delete")
    public String icdDelete(@PathVariable Long id, RedirectAttributes ra) {
        if (denied(ra)) return "redirect:/dm/stock?cat=" + enc(ICD_CAT);
        icd.delete(id);
        ra.addFlashAttribute("msg", "제품을 지웠습니다.");
        return "redirect:/dm/stock?cat=" + enc(ICD_CAT);
    }

    // ---- 입출고 이력 ------------------------------------------------------------
    @GetMapping("/history")
    public String history(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                          @RequestParam(defaultValue = "") String kind, @RequestParam(defaultValue = "") String q, Model m) {
        LocalDate t = to == null ? LocalDate.now() : to, f = from == null ? t.minusMonths(1) : from;
        List<CsMove> list = svc.history(f, t);
        Map<Long, CsItem> im = svc.itemMap(list.stream().map(CsMove::getItemId).toList());
        String kw = q.trim().toLowerCase();
        list = list.stream()
                .filter(x -> kind.isBlank() || kind.equals(x.getKind()))
                .filter(x -> {
                    if (kw.isEmpty()) return true;
                    CsItem i = im.get(x.getItemId());
                    String s = (i == null ? "" : i.getCategory() + " " + CsStockService.label(i)) + " " + x.getPartner() + " " + x.getDealNo() + " " + x.getMemo();
                    return s.toLowerCase().contains(kw);
                }).toList();
        m.addAttribute("moves", list);
        m.addAttribute("itemMap", im);
        m.addAttribute("from", f.toString()); m.addAttribute("to", t.toString());
        m.addAttribute("kind", kind); m.addAttribute("q", q);
        m.addAttribute("kinds", List.of(CsMove.IN, CsMove.OUT, CsMove.ADJUST, CsMove.INIT));
        m.addAttribute("moveKinds", List.of(CsMove.IN, CsMove.OUT, CsMove.ADJUST));   // 직접 넣을 수 있는 구분
        m.addAttribute("allItems", svc.all());                                        // [＋ 입출고 추가] 줄의 품목 선택
        m.addAttribute("today", LocalDate.now().toString());
        m.addAttribute("back", "/dm/stock/history?from=" + f + "&to=" + t + "&kind=" + enc(kind) + "&q=" + enc(q));
        common(m);
        return "stock/history";
    }

    /** 입출고 이력 한 줄 직접 추가 — 지난 날짜도 넣을 수 있다 (넣은 뒤 그 품목 이력을 다시 계산) */
    @PostMapping("/history")
    public String moveAdd(@RequestParam Long itemId, @RequestParam String kind, @RequestParam String qty,
                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                          @RequestParam(defaultValue = "") String partner, @RequestParam(defaultValue = "") String dealNo,
                          @RequestParam(defaultValue = "") String memo, @RequestParam(defaultValue = "") String back,
                          RedirectAttributes ra) {
        if (denied(ra)) return "redirect:" + safeBack(back, "/dm/stock/history");
        try { ra.addFlashAttribute("msg", svc.addMove(itemId, kind, CsStockService.num(qty), date, partner, dealNo, memo)); }
        catch (Exception e) { ra.addFlashAttribute("err", e.getMessage()); }
        return "redirect:" + safeBack(back, "/dm/stock/history");
    }

    /** 입출고 이력 한 줄 수정 */
    @PostMapping("/history/{id}")
    public String moveEdit(@PathVariable Long id, @RequestParam String kind, @RequestParam String qty,
                           @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                           @RequestParam(defaultValue = "") String partner, @RequestParam(defaultValue = "") String dealNo,
                           @RequestParam(defaultValue = "") String memo, @RequestParam(defaultValue = "") String back,
                           RedirectAttributes ra) {
        if (denied(ra)) return "redirect:" + safeBack(back, "/dm/stock/history");
        try { ra.addFlashAttribute("msg", svc.editMove(id, kind, CsStockService.num(qty), date, partner, dealNo, memo)); }
        catch (Exception e) { ra.addFlashAttribute("err", e.getMessage()); }
        return "redirect:" + safeBack(back, "/dm/stock/history");
    }

    /** 입출고 이력 한 줄 지우기 */
    @PostMapping("/history/{id}/delete")
    public String moveDelete(@PathVariable Long id, @RequestParam(defaultValue = "") String back, RedirectAttributes ra) {
        if (denied(ra)) return "redirect:" + safeBack(back, "/dm/stock/history");
        try { ra.addFlashAttribute("msg", svc.deleteMove(id)); }
        catch (Exception e) { ra.addFlashAttribute("err", e.getMessage()); }
        return "redirect:" + safeBack(back, "/dm/stock/history");
    }

    // (이력 전체 초기화 기능은 없앴다 — 잘못 넣은 줄은 이력 화면에서 한 줄씩 고치거나 지운다)

    // ---- 엑셀 ------------------------------------------------------------------
    @GetMapping("/export.xlsx")
    public ResponseEntity<byte[]> export(@RequestParam(defaultValue = "") String cat, @RequestParam(defaultValue = "") String sub,
                                         @RequestParam(defaultValue = "") String q,
                                         @RequestParam(defaultValue = "전체") String filter,
                                         @RequestParam(defaultValue = "") String all) throws IOException {
        LocalDate t = LocalDate.now();
        // all=1 이면 분류를 가리지 않고 전부 (목록의 [전체 엑셀])
        List<CsItem> rows = "1".equals(all) ? svc.list("", "", q, filter) : svc.list(cat, sub, q, filter);
        return xlsx(svc.export(rows, svc.history(t.minusYears(1), t)), "CS재고_" + t + ".xlsx");
    }

    @GetMapping("/template.xlsx")
    public ResponseEntity<byte[]> template() throws IOException { return xlsx(svc.template(), "CS재고_일괄등록_양식.xlsx"); }

    @PostMapping("/import")
    public String importXlsx(@RequestParam("file") MultipartFile file, RedirectAttributes ra) {
        if (denied(ra)) return "redirect:/dm/stock";
        if (file == null || file.isEmpty()) { ra.addFlashAttribute("err", "엑셀 파일을 고르세요."); return "redirect:/dm/stock"; }
        try (var in = file.getInputStream()) {
            CsStockService.ImportResult r = svc.importXlsx(in);
            ra.addFlashAttribute("msg", "일괄 등록 — 새 품목 " + r.added() + "개" + (r.skipped() > 0 ? ", 이미 있거나 빈 줄 " + r.skipped() + "개 건너뜀" : ""));
            if (!r.messages().isEmpty()) ra.addFlashAttribute("err", String.join(" / ", r.messages().subList(0, Math.min(10, r.messages().size()))));
        } catch (Exception e) { ra.addFlashAttribute("err", "일괄 등록 실패: " + e.getMessage()); }
        return "redirect:/dm/stock";
    }

    private static ResponseEntity<byte[]> xlsx(byte[] body, String name) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + enc(name).replace("+", "%20"))
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(body);
    }

    private void common(Model m) {
        m.addAttribute("biz", BizType.DM);
        m.addAttribute("categories", svc.categories());
        m.addAttribute("cableSubs", CsStockService.CABLE_SUBS);
        m.addAttribute("owners", CsStockService.OWNERS);
        m.addAttribute("canEdit", canEdit());               // 뷰어면 입력·버튼을 감춘다
        m.addAttribute("active_menu", "stock");
    }

    /** 돌아갈 주소 — 재고 화면 안쪽만 허용 */
    private static String safeBack(String back, String def) {
        return back != null && back.startsWith("/dm/stock") && !back.contains("//") && !back.contains("\\") ? back : def;
    }
    private static String enc(String s) { return URLEncoder.encode(s == null ? "" : s, StandardCharsets.UTF_8); }
}
