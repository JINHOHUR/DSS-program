package kr.co.dss.biz.web;

import kr.co.dss.biz.BizType;
import kr.co.dss.biz.domain.Quote;
import kr.co.dss.biz.service.CablePriceService;
import kr.co.dss.biz.service.QuotePrintService;
import kr.co.dss.biz.service.QuoteService;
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

/** 내자(케이블) 견적서 작성 (/dm/quotes) — 회사 양식 .xls 로 만들어 폴더에 저장한다 */
@Controller
@RequestMapping("/dm/quotes")
public class QuoteController {
    private final QuoteService quotes;
    private final QuotePrintService print;
    private final CablePriceService prices;
    private final kr.co.dss.biz.service.ExcelPreviewService preview;
    private final kr.co.dss.biz.service.ApproverService approvers;

    public QuoteController(QuoteService quotes, QuotePrintService print, CablePriceService prices,
                           kr.co.dss.biz.service.ExcelPreviewService preview,
                           kr.co.dss.biz.service.ApproverService approvers) {
        this.quotes = quotes; this.print = print; this.prices = prices;
        this.preview = preview; this.approvers = approvers;
    }

    /** 견적서 결재 승인 · 취소 — 결재 권한이 있는 사람만 */
    @PostMapping("/{id}/approve")
    public String approve(@PathVariable Long id, @RequestParam(defaultValue = "on") String on,
                          RedirectAttributes ra) {
        try { ra.addFlashAttribute("msg", quotes.approve(id, !"off".equals(on), approvers)); }
        catch (Exception e) { ra.addFlashAttribute("err", e.getMessage()); }
        return "redirect:/dm/quotes/" + id;
    }

    @GetMapping
    public String list(@RequestParam(defaultValue = "전체") String status,
                       @RequestParam(defaultValue = "") String customer,
                       @RequestParam(defaultValue = "") String q, Model m) {
        List<Quote> rows = quotes.list(status, customer, q);
        m.addAttribute("rows", rows);
        m.addAttribute("status", status); m.addAttribute("customer", customer); m.addAttribute("q", q);
        m.addAttribute("statuses", Quote.STATUSES);
        m.addAttribute("customers", quotes.customers());
        m.addAttribute("sum", rows.stream().map(Quote::supply)
                .reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add));
        common(m);
        return "quotes/list";
    }

    @GetMapping("/new")
    public String create(@RequestParam(defaultValue = "NORMAL") String form, Model m) {
        m.addAttribute("form", QuoteForm.blank(quotes.suggestNo(LocalDate.now()), form));
        m.addAttribute("quote", null);
        common(m);
        return "quotes/form";
    }

    @GetMapping("/{id}")
    public String edit(@PathVariable Long id, Model m, RedirectAttributes ra) {
        Optional<Quote> q = quotes.get(id);
        if (q.isEmpty()) { ra.addFlashAttribute("err", "없는 견적서입니다."); return "redirect:/dm/quotes"; }
        m.addAttribute("form", QuoteForm.of(q.get()));
        m.addAttribute("quote", q.get());
        m.addAttribute("fileReady", fileThere(quotes.file(q.get())));   // 「만든 파일 미리보기」를 보일지
        common(m);
        return "quotes/form";
    }

    /**
     * 견적서 저장 — 뒤에 할 일(after)을 세 가지로 나눈다.
     * <ul>
     *   <li>(없음) · skip — <b>저장</b>만 한다. 프로그램 안에만 저장되고 <b>NAS 폴더에는 올리지 않는다</b></li>
     *   <li>preview — 저장한 뒤 <b>엑셀 미리보기</b> 화면으로 간다 (파일은 만들지 않는다)</li>
     *   <li>download — 저장한 뒤 견적서(.xls)를 <b>폴더에 저장하고 내려받는다</b></li>
     * </ul>
     */
    @PostMapping({"", "/{id}"})
    public String save(@PathVariable(required = false) Long id, @ModelAttribute("form") QuoteForm form,
                       @RequestParam(defaultValue = "") String after, RedirectAttributes ra) {
        Quote saved;
        try {
            saved = quotes.save(id, form.toQuote(), form.toItems());
        } catch (Exception e) {
            ra.addFlashAttribute("err", e.getMessage());
            return id == null ? "redirect:/dm/quotes/new" : "redirect:/dm/quotes/" + id;
        }
        StringBuilder msg = new StringBuilder("저장했습니다 — " + saved.getQuoteNo() + " " + saved.supplyText() + "원");
        if ("download".equals(after) || "file".equals(after)) {
            quotes.fileOn(saved.getId());
            saved.setFileOff("N");
            try {
                QuotePrintService.Result r = print.build(saved);
                String path = quotes.saveFile(saved.getId(), r.bytes());
                msg.append(" · 견적서를 폴더에 저장했습니다: ").append(path);
                if (!r.warnings().isEmpty()) ra.addFlashAttribute("err", String.join(" / ", r.warnings()));
            } catch (Exception e) {
                ra.addFlashAttribute("err", "견적서 폴더 저장 실패: " + e.getMessage() + " (내려받기는 됩니다)");
            }
        } else {
            msg.append(" (프로그램에만 저장 — 폴더에는 올리지 않았습니다)");
        }
        ra.addFlashAttribute("msg", msg.toString());
        return switch (after) {
            case "preview" -> "redirect:/dm/quotes/" + saved.getId() + "/preview";
            case "download", "file" -> "redirect:/dm/quotes/" + saved.getId() + "?dl=1";
            default -> "redirect:/dm/quotes/" + saved.getId();
        };
    }

    /** 엑셀 미리보기 — 지금 저장된 값으로 견적서를 만들어 화면에 그대로 그린다 (파일은 만들지 않는다) */
    @GetMapping("/{id}/preview")
    public String preview(@PathVariable Long id, Model m, RedirectAttributes ra) throws IOException {
        Optional<Quote> q = quotes.get(id);
        if (q.isEmpty()) { ra.addFlashAttribute("err", "없는 견적서입니다."); return "redirect:/dm/quotes"; }
        QuotePrintService.Result r = print.build(q.get());
        m.addAttribute("pageTitle", "견적서 미리보기");
        m.addAttribute("docName", q.get().docName());
        m.addAttribute("table", preview.html(r.bytes()));
        m.addAttribute("backUrl", "/dm/quotes/" + id);
        m.addAttribute("downloadUrl", "/dm/quotes/" + id + "/quote.xls");
        m.addAttribute("madeUrl", quotes.file(q.get()) == null ? null : "/dm/quotes/" + id + "/file/preview");
        m.addAttribute("kindText", "지금 화면에 적힌 값으로 새로 만든 견적서입니다 (폴더에는 저장하지 않았습니다)");
        m.addAttribute("folderText", quotes.folderText(q.get().getIssueDate()));
        m.addAttribute("warn", String.join(" / ", r.warnings()));
        common(m);
        return "preview";
    }

    /** 만든 파일 미리보기 — 폴더에 저장해 둔 견적서 파일을 그대로 화면에 그린다 */
    @GetMapping("/{id}/file/preview")
    public String filePreview(@PathVariable Long id, Model m, RedirectAttributes ra) throws IOException {
        Optional<Quote> q = quotes.get(id);
        if (q.isEmpty()) { ra.addFlashAttribute("err", "없는 견적서입니다."); return "redirect:/dm/quotes"; }
        java.nio.file.Path p = quotes.file(q.get());
        if (p == null || !java.nio.file.Files.isRegularFile(p)) {
            ra.addFlashAttribute("err", "폴더에 저장해 둔 견적서 파일을 찾을 수 없습니다"
                    + (p == null ? "" : " (" + p + ")")
                    + " — 폴더나 파일 이름이 바뀌었거나 NAS 가 닿지 않을 수 있습니다."
                    + " [저장 + 엑셀로 내려받기] 를 누르면 새로 만들어집니다.");
            return "redirect:/dm/quotes/" + id;
        }
        m.addAttribute("pageTitle", "만든 견적서 파일 미리보기");
        m.addAttribute("docName", p.getFileName().toString());
        m.addAttribute("table", preview.html(java.nio.file.Files.readAllBytes(p)));
        m.addAttribute("backUrl", "/dm/quotes/" + id);
        m.addAttribute("downloadUrl", "/dm/quotes/" + id + "/file");
        m.addAttribute("nowUrl", "/dm/quotes/" + id + "/preview");
        m.addAttribute("kindText", "폴더에 저장해 둔 파일입니다 — " + p);
        m.addAttribute("savedAt", p.toString());
        common(m);
        return "preview";
    }

    /** 개정본 만들기 — 번호만 R1 · R2 로 올려 복사한다 */
    @PostMapping("/{id}/revise")
    public String revise(@PathVariable Long id, RedirectAttributes ra) {
        try {
            Quote q = quotes.revise(id);
            ra.addFlashAttribute("msg", "개정본을 만들었습니다 — " + q.getQuoteNo());
            return "redirect:/dm/quotes/" + q.getId();
        } catch (Exception e) {
            ra.addFlashAttribute("err", e.getMessage());
            return "redirect:/dm/quotes/" + id;
        }
    }

    /** 저장해 둔 견적서 파일만 지운다 — 견적 내용은 남는다 */
    @PostMapping("/{id}/file/delete")
    public String fileDelete(@PathVariable Long id, RedirectAttributes ra) {
        try { ra.addFlashAttribute("msg", quotes.deleteFile(id)); }
        catch (Exception e) { ra.addFlashAttribute("err", "파일을 지우지 못했습니다: " + e.getMessage()); }
        return "redirect:/dm/quotes/" + id;
    }

    /** 지운 뒤 다시 견적서 파일을 만든다 */
    @PostMapping("/{id}/file/make")
    public String fileMake(@PathVariable Long id, RedirectAttributes ra) {
        Optional<Quote> q = quotes.get(id);
        if (q.isEmpty()) { ra.addFlashAttribute("err", "없는 견적서입니다."); return "redirect:/dm/quotes"; }
        try {
            quotes.fileOn(id);
            QuotePrintService.Result r = print.build(quotes.get(id).orElseThrow());
            String path = quotes.saveFile(id, r.bytes());
            ra.addFlashAttribute("msg", "견적서 파일을 만들었습니다: " + path);
            if (!r.warnings().isEmpty()) ra.addFlashAttribute("err", String.join(" / ", r.warnings()));
        } catch (Exception e) { ra.addFlashAttribute("err", "견적서 파일을 만들지 못했습니다: " + e.getMessage()); }
        return "redirect:/dm/quotes/" + id;
    }

    @PostMapping("/{id}/delete")
    public String delete(@PathVariable Long id, RedirectAttributes ra) {
        quotes.delete(id);
        ra.addFlashAttribute("msg", "견적서를 지웠습니다.");
        return "redirect:/dm/quotes";
    }

    /** 견적서(.xls) 내려받기 — 지금 저장된 값으로 새로 만든다 */
    @GetMapping("/{id}/quote.xls")
    public ResponseEntity<byte[]> download(@PathVariable Long id) throws IOException {
        Optional<Quote> q = quotes.get(id);
        if (q.isEmpty()) return ResponseEntity.notFound().build();
        QuotePrintService.Result r = print.build(q.get());
        String fn = enc(q.get().docName() + ".xls").replace("+", "%20");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + fn)
                .contentType(MediaType.parseMediaType("application/vnd.ms-excel"))
                .body(r.bytes());
    }

    /** 폴더에 저장해 둔 견적서 파일 열기 */
    @GetMapping("/{id}/file")
    public ResponseEntity<org.springframework.core.io.FileSystemResource> file(@PathVariable Long id) {
        Optional<Quote> q = quotes.get(id);
        if (q.isEmpty()) return ResponseEntity.notFound().build();
        java.nio.file.Path p = quotes.file(q.get());
        if (p == null || !java.nio.file.Files.isRegularFile(p)) return ResponseEntity.notFound().build();
        String fn = enc(p.getFileName().toString()).replace("+", "%20");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + fn)
                .contentType(MediaType.parseMediaType("application/vnd.ms-excel"))
                .body(new org.springframework.core.io.FileSystemResource(p));
    }

    /** 그 파일이 정말 열리는지 (NAS 가 닿지 않거나 이름이 바뀌었으면 false) */
    private static boolean fileThere(java.nio.file.Path p) {
        try { return p != null && java.nio.file.Files.isRegularFile(p); }
        catch (Exception e) { return false; }
    }

    private void common(Model m) {
        // 결재 — 권한이 지정된 사람들과, 내가 결재할 수 있는가
        m.addAttribute("canApproveQuote", approvers.canQuoteNow());
        m.addAttribute("quoteApprovers", approvers.active().stream()
                .filter(kr.co.dss.biz.domain.Approver::isQuoteOk).toList());
        m.addAttribute("biz", BizType.DM);
        m.addAttribute("statuses", Quote.STATUSES);
        m.addAttribute("cablePrices", prices.all());
        m.addAttribute("cablePricesJson", prices.json());
        m.addAttribute("quoteFolder", quotes.folderText(LocalDate.now()));
        m.addAttribute("active_menu", "quotes");
    }

    private static String enc(String s) { return URLEncoder.encode(s == null ? "" : s, StandardCharsets.UTF_8); }
}
