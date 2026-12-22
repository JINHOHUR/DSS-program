package kr.co.dss.biz.web;

import kr.co.dss.biz.BizType;
import kr.co.dss.biz.auth.UserContext;
import kr.co.dss.biz.domain.DomOrder;
import kr.co.dss.biz.service.Dates;
import kr.co.dss.biz.service.DomOrderPrintService;
import kr.co.dss.biz.service.DomOrderService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.*;

/** 내자 · 국내 발주 대장 (/dm/orders) */
@Controller
@RequestMapping("/dm/orders")
public class OrderController {
    private final DomOrderService orders;
    private final DomOrderPrintService print;
    private final kr.co.dss.biz.service.SettingService settings;
    private final kr.co.dss.biz.service.ApproverService approvers;
    private final kr.co.dss.biz.service.CablePriceService prices;
    private final kr.co.dss.biz.service.ExcelPreviewService preview;

    public OrderController(DomOrderService orders, DomOrderPrintService print,
                           kr.co.dss.biz.service.SettingService settings,
                           kr.co.dss.biz.service.ApproverService approvers,
                           kr.co.dss.biz.service.CablePriceService prices,
                           kr.co.dss.biz.service.ExcelPreviewService preview) {
        this.orders = orders; this.print = print; this.settings = settings;
        this.approvers = approvers; this.prices = prices; this.preview = preview;
    }

    /** 구분별 합계 칩 */
    public record CatSum(String key, String label, int cnt, String amount) {}

    /** 그 발주서 폴더에 쌓인 발주서 파일 한 줄 (화면에 그대로 쓰려고 글자로 바꿔 둔다) */
    public record PoFile(String name, String path, boolean latest) {}

    @GetMapping
    public String list(@RequestParam(required = false) String year, @RequestParam(required = false) String category,
                       @RequestParam(required = false) String q, @RequestParam(required = false) String state, Model m) {
        Integer y = parseYear(year);
        List<DomOrderService.Line> lines = orders.list(y, category, q, state);

        // 구분 칩은 구분 필터를 뺀 목록 기준으로 센다
        List<DomOrderService.Line> base = orders.list(y, null, q, state);
        List<CatSum> cats = new ArrayList<>();
        for (String k : DomOrder.CATEGORY_KEYS) {
            List<DomOrderService.Line> ls = base.stream().filter(l -> k.equals(l.o().getCategory())).toList();
            cats.add(new CatSum(k, DomOrder.CATEGORIES.get(k), ls.size(), Dates.money(DomOrderService.sum(ls))));
        }

        m.addAttribute("lines", lines);
        m.addAttribute("total", Dates.money(DomOrderService.sum(lines)));
        m.addAttribute("cats", cats);
        m.addAttribute("years", orders.years());
        m.addAttribute("year", year == null ? String.valueOf(LocalDate.now().getYear()) : year);
        m.addAttribute("category", category == null ? "" : category);
        m.addAttribute("q", q == null ? "" : q);
        m.addAttribute("state", state == null ? "" : state);
        m.addAttribute("states", DomOrderService.STATES);
        common(m);
        return "orders/list";
    }

    @GetMapping("/export.xlsx")
    public ResponseEntity<byte[]> export(@RequestParam(required = false) String year, @RequestParam(required = false) String category,
                                         @RequestParam(required = false) String q, @RequestParam(required = false) String state) throws IOException {
        Integer y = parseYear(year);
        String title = (y == null ? "전체" : y + "년") + " DSS국내발주서";
        byte[] body = orders.excel(orders.list(y, category, q, state), title);
        String fn = URLEncoder.encode((y == null ? "전체" : String.valueOf(y)) + " - 국내발주 부품목록_" + LocalDate.now() + ".xlsx",
                StandardCharsets.UTF_8).replace("+", "%20");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + fn)
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(body);
    }

    /** 새 발주 — form=NORMAL(일반 발주) · SET(세트 발주) */
    @GetMapping("/new")
    public String create(@RequestParam(name = "form", defaultValue = "NORMAL") String formType, Model m) {
        OrderForm f = OrderForm.blank(UserContext.current().display(), formType);
        f.setOrderNo(orders.suggestNo(f.getOrderDate()));
        m.addAttribute("form", f);
        m.addAttribute("order", null);
        m.addAttribute("poFolder", orders.poFolderText(f.getOrderDate()));
        common(m);
        return "orders/form";
    }

    @GetMapping("/{id}")
    public String edit(@PathVariable Long id, Model m, RedirectAttributes ra) {
        Optional<DomOrder> o = orders.get(id);
        if (o.isEmpty()) { ra.addFlashAttribute("err", "없는 발주입니다."); return "redirect:/dm/orders"; }
        m.addAttribute("form", OrderForm.of(o.get()));
        m.addAttribute("order", o.get());
        m.addAttribute("poFolder", orders.poFolderText(o.get().getOrderDate()));
        m.addAttribute("poFiles", poFiles(o.get()));                 // 그 폴더에 쌓인 발주서 (-1 · -2 …)
        m.addAttribute("poFileReady", fileThere(orders.poFile(o.get())));   // 「만든 파일 미리보기」를 보일지
        if (o.get().isApproved()) m.addAttribute("approvalNote", print.mark(o.get()).note());
        common(m);
        return "orders/form";
    }

    /** 새 발주 등록 — 발주서 파일은 [파일에 저장] 을 눌렀을 때만 만든다 */
    @PostMapping
    public String insert(@ModelAttribute OrderForm form, @RequestParam(defaultValue = "") String after, RedirectAttributes ra) {
        DomOrder o = orders.save(null, form);
        return afterSave(o, after, "발주를 등록했습니다 — " + label(o), ra);
    }

    /** 발주 수정 저장 — 발주서 파일은 [파일에 저장] 을 눌렀을 때만 다시 만든다 */
    @PostMapping("/{id}")
    public String update(@PathVariable Long id, @ModelAttribute OrderForm form, @RequestParam(defaultValue = "") String after,
                         RedirectAttributes ra) {
        DomOrder o = orders.save(id, form);
        return afterSave(o, after, "저장했습니다 — " + label(o), ra);
    }

    /**
     * 저장 뒤에 할 일 — 세 가지.
     * <ul>
     *   <li>(없음) — <b>저장</b>만 한다. 프로그램 안에만 저장되고 <b>NAS 폴더에는 올리지 않는다</b></li>
     *   <li>preview — <b>엑셀 미리보기</b> 화면으로 (파일은 만들지 않는다)</li>
     *   <li>download — 발주서(.xls)를 <b>NAS 폴더에 저장하고 내려받는다</b>.
     *       같은 이름이 있으면 「… -1.xls」 「… -2.xls」 로 남겨 먼저 보낸 발주서를 덮지 않는다</li>
     * </ul>
     */
    private String afterSave(DomOrder o, String after, String msg, RedirectAttributes ra) {
        StringBuilder sb = new StringBuilder(msg);
        if ("download".equals(after) || "file".equals(after) || "archive".equals(after)) {
            if (o.getOrderNo() == null) {
                ra.addFlashAttribute("err", "발주번호가 없어 폴더에는 저장하지 않았습니다 (내려받기는 됩니다).");
            } else {
                try {
                    DomOrderPrintService.Result r = print.build(o);
                    String path = orders.savePo(o.getId(), r.bytes());
                    sb.append(" · 발주서를 폴더에 저장했습니다: ").append(path);
                    if (!r.warnings().isEmpty()) ra.addFlashAttribute("err", String.join(" / ", r.warnings()));
                } catch (Exception e) {
                    ra.addFlashAttribute("err", "발주서 폴더 저장 실패: " + e.getMessage() + " (내려받기는 됩니다)");
                }
            }
        } else {
            sb.append(" (프로그램에만 저장 — 폴더에는 올리지 않았습니다)");
        }
        ra.addFlashAttribute("msg", sb.toString());
        return switch (after) {
            case "preview" -> "redirect:/dm/orders/" + o.getId() + "/preview";
            case "download", "file", "archive" -> "redirect:/dm/orders/" + o.getId() + "?dl=1";
            default -> "redirect:/dm/orders?year=" + year(o);
        };
    }

    /** 엑셀 미리보기 — 지금 저장된 값으로 발주서를 만들어 화면에 그대로 그린다 (파일은 만들지 않는다) */
    @GetMapping("/{id}/preview")
    public String preview(@PathVariable Long id, Model m, RedirectAttributes ra) throws IOException {
        Optional<DomOrder> o = orders.get(id);
        if (o.isEmpty()) { ra.addFlashAttribute("err", "없는 발주입니다."); return "redirect:/dm/orders"; }
        DomOrderPrintService.Result r = print.build(o.get());
        m.addAttribute("pageTitle", "발주서 미리보기");
        m.addAttribute("docName", DomOrderService.poBaseName(o.get()));
        m.addAttribute("table", preview.html(r.bytes()));
        m.addAttribute("backUrl", "/dm/orders/" + id);
        m.addAttribute("downloadUrl", "/dm/orders/" + id + "/po.xls");
        m.addAttribute("madeUrl", orders.poFile(o.get()) == null ? null : "/dm/orders/" + id + "/po-file/preview");
        m.addAttribute("kindText", "지금 화면에 적힌 값으로 새로 만든 발주서입니다 (폴더에는 저장하지 않았습니다)");
        m.addAttribute("folderText", orders.poFolderText(o.get().getOrderDate()));
        m.addAttribute("warn", String.join(" / ", r.warnings()));
        common(m);
        return "preview";
    }

    /** 만든 파일 미리보기 — 폴더(NAS · 자료방)에 저장해 둔 발주서 파일을 그대로 화면에 그린다 */
    @GetMapping("/{id}/po-file/preview")
    public String poFilePreview(@PathVariable Long id, Model m, RedirectAttributes ra) throws IOException {
        Optional<DomOrder> o = orders.get(id);
        if (o.isEmpty()) { ra.addFlashAttribute("err", "없는 발주입니다."); return "redirect:/dm/orders"; }
        java.nio.file.Path p = orders.poFile(o.get());
        if (p == null || !java.nio.file.Files.isRegularFile(p)) {
            ra.addFlashAttribute("err", "폴더에 저장해 둔 발주서 파일을 찾을 수 없습니다"
                    + (p == null ? "" : " (" + p + ")")
                    + " — 폴더나 파일 이름이 바뀌었거나 NAS 가 닿지 않을 수 있습니다."
                    + " [저장 + 엑셀로 내려받기] 를 누르면 새로 만들어집니다.");
            return "redirect:/dm/orders/" + id;
        }
        m.addAttribute("pageTitle", "만든 발주서 파일 미리보기");
        m.addAttribute("docName", p.getFileName().toString());
        m.addAttribute("table", preview.html(java.nio.file.Files.readAllBytes(p)));
        m.addAttribute("backUrl", "/dm/orders/" + id);
        m.addAttribute("downloadUrl", "/dm/orders/" + id + "/po-file");
        m.addAttribute("nowUrl", "/dm/orders/" + id + "/preview");
        m.addAttribute("kindText", "폴더에 저장해 둔 파일입니다 — " + p);
        m.addAttribute("savedAt", p.toString());
        common(m);
        return "preview";
    }

    /** 발주서 결재 — 결재 권한이 있는 관리자만 */
    @PostMapping("/{id}/approve")
    public String approve(@PathVariable Long id, @RequestParam(defaultValue = "on") String on,
                          @RequestParam(defaultValue = "") String back, RedirectAttributes ra) {
        try { ra.addFlashAttribute("msg", orders.approve(id, !"off".equals(on), approvers)); }
        catch (Exception e) { ra.addFlashAttribute("err", e.getMessage()); }
        return "redirect:" + safeBack(back, "/dm/orders/" + id);
    }

    // ---- 부속케이블 단가표 -------------------------------------------------------
    /** 단가표 보기 — 품명 × 길이별 단가 */
    @GetMapping("/prices")
    public String prices(Model m) {
        m.addAttribute("rows", prices.all());
        m.addAttribute("active_menu", "orders");
        common(m);
        return "orders/prices";
    }

    /** 단가표 엑셀에서 가져오기 — 지난 표는 지우고 새로 넣는다 */
    @PostMapping("/prices/import")
    public String pricesImport(RedirectAttributes ra) {
        try {
            kr.co.dss.biz.service.CablePriceService.ImportResult r = prices.importFile();
            ra.addFlashAttribute("msg", "단가표를 가져왔습니다 — 품명 " + r.items() + "개 · 단가 " + r.prices() + "칸"
                    + (r.messages().isEmpty() ? "" : " · " + String.join(" / ", r.messages())));
        } catch (Exception e) { ra.addFlashAttribute("err", "단가표 가져오기 실패: " + e.getMessage()); }
        return "redirect:/dm/orders/prices";
    }

    // ---- 결재 승인 탭 -----------------------------------------------------------
    /** 결재할 발주서를 모아 보고 한 번에 승인한다 — 승인 단추는 결재 권한이 있을 때만 보인다 */
    @GetMapping("/approvals")
    public String approvals(@RequestParam(defaultValue = "대기") String state,
                            @RequestParam(required = false) String year,
                            @RequestParam(defaultValue = "") String q, Model m) {
        Integer y = parseYear(year);
        List<DomOrderService.Line> all = orders.list(y, null, q, null);
        List<DomOrderService.Line> rows = all.stream()
                .filter(l -> switch (state) {
                    case "대기" -> !l.o().isApproved();
                    case "완료" -> l.o().isApproved();
                    default -> true;
                })
                .toList();
        m.addAttribute("lines", rows);
        m.addAttribute("waiting", all.stream().filter(l -> !l.o().isApproved()).count());
        m.addAttribute("doneCnt", all.stream().filter(l -> l.o().isApproved()).count());
        m.addAttribute("sum", Dates.money(DomOrderService.sum(rows)));
        m.addAttribute("state", state);
        m.addAttribute("states", List.of("대기", "완료", "전체"));
        m.addAttribute("years", orders.years());
        m.addAttribute("year", year == null ? String.valueOf(LocalDate.now().getYear()) : year);
        m.addAttribute("q", q);
        m.addAttribute("back", "/dm/orders/approvals?state=" + enc(state) + "&year=" + enc(year == null ? "" : year)
                + "&q=" + enc(q));
        common(m);
        m.addAttribute("tab", "approvals");
        m.addAttribute("active_menu", "approvals");       // 왼쪽 메뉴의 [발주서 결재]
        return "orders/approvals";
    }

    /** 고른 발주서를 한 번에 결재 승인 */
    @PostMapping("/approvals")
    public String approveBulk(@RequestParam(defaultValue = "") List<Long> ids,
                              @RequestParam(defaultValue = "on") String on,
                              @RequestParam(defaultValue = "") String back, RedirectAttributes ra) {
        if (ids.isEmpty()) {
            ra.addFlashAttribute("err", "결재할 발주서를 목록에서 고르세요.");
            return "redirect:" + safeBack(back, "/dm/orders/approvals");
        }
        boolean yes = !"off".equals(on);
        int ok = 0;
        List<String> fail = new ArrayList<>();
        for (Long id : ids) {
            try { orders.approve(id, yes, approvers); ok++; }
            catch (Exception e) { fail.add(id + ": " + e.getMessage()); }
        }
        if (ok > 0) ra.addFlashAttribute("msg", (yes ? "결재했습니다 — " : "결재를 취소했습니다 — ") + ok + "건");
        if (!fail.isEmpty()) ra.addFlashAttribute("err", String.join(" / ", fail.subList(0, Math.min(5, fail.size()))));
        return "redirect:" + safeBack(back, "/dm/orders/approvals");
    }

    private static String safeBack(String back, String def) {
        return back != null && back.startsWith("/dm/orders") && !back.contains("//") && !back.contains("\\") ? back : def;
    }
    private static String enc(String s) {
        return URLEncoder.encode(s == null ? "" : s, StandardCharsets.UTF_8);
    }

    /** 저장해 둔 발주서 파일 열기 — NAS 에 있든 자료방에 있든 여기서 내려받는다 */
    @GetMapping("/{id}/po-file")
    public ResponseEntity<org.springframework.core.io.FileSystemResource> poFile(@PathVariable Long id) throws IOException {
        Optional<DomOrder> o = orders.get(id);
        if (o.isEmpty()) return ResponseEntity.notFound().build();
        java.nio.file.Path p = orders.poFile(o.get());
        if (p == null || !java.nio.file.Files.isRegularFile(p)) return ResponseEntity.notFound().build();
        String fn = URLEncoder.encode(p.getFileName().toString(), StandardCharsets.UTF_8).replace("+", "%20");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + fn)
                .contentType(MediaType.parseMediaType("application/vnd.ms-excel"))
                .body(new org.springframework.core.io.FileSystemResource(p));
    }

    /** 발주서(.xls) 내려받기 — 회사 양식에 지금 저장된 값을 채워 만든다 */
    @GetMapping("/{id}/po.xls")
    public ResponseEntity<byte[]> poDownload(@PathVariable Long id) throws IOException {
        Optional<DomOrder> o = orders.get(id);
        if (o.isEmpty()) return ResponseEntity.notFound().build();
        byte[] body = print.build(o.get()).bytes();
        String fn = URLEncoder.encode(DomOrderService.poBaseName(o.get()) + ".xls", StandardCharsets.UTF_8).replace("+", "%20");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + fn)
                .contentType(MediaType.parseMediaType("application/vnd.ms-excel"))
                .body(body);
    }

    /** 공급자 이름으로 지난 발주의 연락처 · 결재조건 */
    @GetMapping("/vendor-info")
    @ResponseBody
    public Map<String, String> vendorInfo(@RequestParam String name) { return orders.vendorInfo(name); }
    @PostMapping("/{id}/delete")
    public String delete(@PathVariable Long id, RedirectAttributes ra) {
        orders.delete(id);
        ra.addFlashAttribute("msg", "발주를 삭제했습니다.");
        return "redirect:/dm/orders";
    }

    /** 결재 지정자 정보 — 지정자 목록과, 내가 결재할 때 찍히는 결재란 칸 */
    private void approverInfo(Model m) {
        kr.co.dss.biz.domain.Approver me = approvers.byUserId(UserContext.id()).orElse(null);
        String role = me == null || me.getRoleName() == null ? "" : me.getRoleName().replace(" ", "").trim();
        boolean matched = DomOrderPrintService.AP_TITLES.contains(role);
        m.addAttribute("approver", me);
        m.addAttribute("apTitle", matched ? role : DomOrderPrintService.AP_TITLES.get(0));
        m.addAttribute("apTitleMatched", matched);
        m.addAttribute("apRole", role);
        // 발주서를 결재할 수 있도록 지정된 사람 (없으면 빈 목록 — 그때는 모두가 결재할 수 있다)
        m.addAttribute("orderApprovers", approvers.active().stream()
                .filter(kr.co.dss.biz.domain.Approver::isOrderOk).toList());
    }

    /**
     * 그 발주서 폴더에 쌓인 발주서 파일 목록.
     * <p>화면(Thymeleaf)에서는 파일 경로(Path) 알맹이를 꺼낼 수 없어 — 막혀 있다 —
     * 여기서 미리 이름 · 경로 글자로 바꿔 둔다.
     */
    private List<PoFile> poFiles(DomOrder o) {
        String latest = o.getPoPath();
        List<PoFile> out = new ArrayList<>();
        for (java.nio.file.Path p : orders.poFiles(o)) {
            String path = p.toString();
            out.add(new PoFile(p.getFileName().toString(), path, path.equals(latest)));
        }
        return out;
    }

    /** 그 파일이 정말 열리는지 (NAS 가 닿지 않거나 이름이 바뀌었으면 false) */
    private static boolean fileThere(java.nio.file.Path p) {
        try { return p != null && java.nio.file.Files.isRegularFile(p); }
        catch (Exception e) { return false; }
    }

    private void common(Model m) {
        approverInfo(m);
        // 케이블 단가표 — 품목 줄의 품명 선택과 길이→단가 자동 기재에 쓴다
        m.addAttribute("cablePrices", prices.all());
        m.addAttribute("cablePricesJson", prices.json());
        m.addAttribute("cablePriceFile", prices.file() == null ? "" : prices.file().toString());
        m.addAttribute("biz", BizType.DM);
        m.addAttribute("categories", DomOrder.categoryList());
        m.addAttribute("vendors", orders.vendorNames());
        m.addAttribute("canApproveOrder", approvers.canOrderNow());
        m.addAttribute("active_menu", "orders");
    }

    /** "" 또는 "전체" → null(전체), 숫자가 아니면 올해 */
    private static Integer parseYear(String year) {
        if (year == null) return LocalDate.now().getYear();
        if (year.isBlank() || "전체".equals(year)) return null;
        try { return Integer.parseInt(year.trim()); } catch (NumberFormatException e) { return LocalDate.now().getYear(); }
    }
    private static String year(DomOrder o) {
        return String.valueOf(o.getOrderDate() == null ? LocalDate.now().getYear() : o.getOrderDate().getYear());
    }
    private static String label(DomOrder o) {
        BigDecimal t = o.total();
        return (o.getOrderNo() == null ? "" : o.getOrderNo() + " ")
                + (o.getVendorName() == null ? "" : o.getVendorName() + " ") + Dates.money(t) + "원";
    }
}
