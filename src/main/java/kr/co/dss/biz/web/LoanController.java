package kr.co.dss.biz.web;

import kr.co.dss.biz.BizType;
import kr.co.dss.biz.domain.Loan;
import kr.co.dss.biz.service.LoanService;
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
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/** 인수품 대여 관리 (/dm/loans) — 대여 · 회수 현황과 회수예정일 알림 */
@Controller
@RequestMapping("/dm/loans")
public class LoanController {
    private final LoanService svc;

    public LoanController(LoanService svc) { this.svc = svc; }

    @GetMapping
    public String list(@RequestParam(defaultValue = "미회수") String state,
                       @RequestParam(defaultValue = "") String customer,
                       @RequestParam(defaultValue = "") String q, Model m) {
        List<Loan> rows = svc.list(state, customer, q);
        int[] cnt = svc.alertCounts();
        m.addAttribute("rows", rows);
        m.addAttribute("alerts", svc.alerts());
        m.addAttribute("late", cnt[0]);
        m.addAttribute("soon", cnt[1]);
        m.addAttribute("noDue", svc.noDue());
        m.addAttribute("extCnt", svc.extCounts());          // 건별 연장 횟수
        m.addAttribute("openCnt", svc.all().stream().filter(l -> !l.isReturned()).count());
        m.addAttribute("totalCnt", svc.all().size());
        m.addAttribute("state", state); m.addAttribute("customer", customer); m.addAttribute("q", q);
        m.addAttribute("states", LoanService.STATES);
        m.addAttribute("customers", svc.customers());
        m.addAttribute("back", "/dm/loans?state=" + enc(state) + "&customer=" + enc(customer) + "&q=" + enc(q));
        common(m);
        return "loans/list";
    }

    @GetMapping("/new")
    public String create(Model m) {
        Loan l = new Loan();
        l.setReceiptNo("DSS");
        l.setLoanNo("대여기");
        l.setLoanDate(LocalDate.now());
        m.addAttribute("loan", l);
        common(m);
        return "loans/form";
    }

    @GetMapping("/{id}")
    public String edit(@PathVariable Long id, Model m, RedirectAttributes ra) {
        Optional<Loan> l = svc.get(id);
        if (l.isEmpty()) { ra.addFlashAttribute("err", "없는 인수품입니다."); return "redirect:/dm/loans"; }
        m.addAttribute("loan", l.get());
        m.addAttribute("files", svc.files(l.get()));        // 첨부한 인수증
        m.addAttribute("fileDir", svc.dirText(l.get()));
        m.addAttribute("exts", svc.exts(id));               // 대여기간 연장 이력
        m.addAttribute("today", LocalDate.now().toString());
        common(m);
        return "loans/form";
    }

    @PostMapping({"", "/{id}"})
    public String save(@PathVariable(required = false) Long id, @ModelAttribute("loan") Loan form,
                       RedirectAttributes ra) {
        try {
            Loan saved = svc.save(id, form);
            String msg = (id == null ? "인수품을 등록했습니다 — " : "저장했습니다 — ") + saved.getCustomer() + " "
                    + (saved.getModel() == null ? "" : saved.getModel());
            if (!saved.isReturned() && saved.getDueDate() == null)
                ra.addFlashAttribute("err", "회수예정일(날짜)이 비어 있어 알림이 뜨지 않습니다 — 날짜를 넣어 주세요.");
            ra.addFlashAttribute("msg", msg);
            return "redirect:/dm/loans/" + saved.getId();
        } catch (Exception e) {
            ra.addFlashAttribute("err", e.getMessage());
            return id == null ? "redirect:/dm/loans/new" : "redirect:/dm/loans/" + id;
        }
    }

    /** 회수 완료 · 되돌리기 */
    @PostMapping("/{id}/return")
    public String markReturned(@PathVariable Long id, @RequestParam(defaultValue = "on") String on,
                               @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                               @RequestParam(defaultValue = "") String back, RedirectAttributes ra) {
        try { ra.addFlashAttribute("msg", svc.markReturned(id, !"off".equals(on), date)); }
        catch (Exception e) { ra.addFlashAttribute("err", e.getMessage()); }
        return "redirect:" + safeBack(back, "/dm/loans");
    }

    /** 목록에서 회수예정일(날짜)과 비고를 바로 저장 */
    @PostMapping("/{id}/due")
    public String setDue(@PathVariable Long id,
                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dueDate,
                         @RequestParam(required = false) String note,
                         @RequestParam(defaultValue = "") String back, RedirectAttributes ra) {
        try { ra.addFlashAttribute("msg", svc.setDue(id, dueDate, note)); }
        catch (Exception e) { ra.addFlashAttribute("err", e.getMessage()); }
        return "redirect:" + safeBack(back, "/dm/loans");
    }

    // ---- 대여기간 연장 -------------------------------------------------------
    /** 연장 한 줄 추가 — 연장 대여일 · 연장 회수예정일 */
    @PostMapping("/{id}/ext")
    public String addExt(@PathVariable Long id,
                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate extDate,
                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate extDue,
                         @RequestParam(defaultValue = "") String memo,
                         @RequestParam(defaultValue = "") String back, RedirectAttributes ra) {
        try { ra.addFlashAttribute("msg", svc.addExt(id, extDate, extDue, memo)); }
        catch (Exception e) { ra.addFlashAttribute("err", e.getMessage()); }
        return "redirect:" + safeBack(back, "/dm/loans/" + id);
    }

    @PostMapping("/ext/{extId}/delete")
    public String deleteExt(@PathVariable Long extId, @RequestParam Long loanId,
                            @RequestParam(defaultValue = "") String back, RedirectAttributes ra) {
        try { ra.addFlashAttribute("msg", svc.deleteExt(extId)); }
        catch (Exception e) { ra.addFlashAttribute("err", e.getMessage()); }
        return "redirect:" + safeBack(back, "/dm/loans/" + loanId);
    }

    // ---- 인수증 첨부 ---------------------------------------------------------
    @PostMapping("/{id}/files")
    public String upload(@PathVariable Long id,
                         @RequestParam(value = "files", required = false) MultipartFile[] files,
                         RedirectAttributes ra) {
        if (files == null || files.length == 0 || java.util.Arrays.stream(files).allMatch(f -> f == null || f.isEmpty()))
            ra.addFlashAttribute("err", "올릴 인수증 파일을 고르세요.");
        else try {
            int n = svc.attach(id, files);
            ra.addFlashAttribute("msg", "인수증 " + n + "개를 첨부했습니다.");
        } catch (Exception e) { ra.addFlashAttribute("err", "첨부 실패: " + e.getMessage()); }
        return "redirect:/dm/loans/" + id;
    }

    @PostMapping("/{id}/files/delete")
    public String fileDelete(@PathVariable Long id, @RequestParam String name, RedirectAttributes ra) {
        try { ra.addFlashAttribute("msg", svc.trashFile(id, name)); }
        catch (Exception e) { ra.addFlashAttribute("err", e.getMessage()); }
        return "redirect:/dm/loans/" + id;
    }

    /** 첨부한 인수증 열기 — 그 건의 폴더 안 파일만 */
    @GetMapping("/{id}/file")
    public ResponseEntity<org.springframework.core.io.FileSystemResource> file(@PathVariable Long id,
                                                                              @RequestParam String name) throws IOException {
        Optional<Loan> l = svc.get(id);
        if (l.isEmpty()) return ResponseEntity.notFound().build();
        java.nio.file.Path p = svc.file(l.get(), name);
        if (p == null) return ResponseEntity.notFound().build();
        String fn = enc(p.getFileName().toString()).replace("+", "%20");
        String type = java.nio.file.Files.probeContentType(p);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename*=UTF-8''" + fn)
                .contentType(type == null ? MediaType.APPLICATION_OCTET_STREAM : MediaType.parseMediaType(type))
                .body(new org.springframework.core.io.FileSystemResource(p));
    }

    @PostMapping("/{id}/delete")
    public String delete(@PathVariable Long id, RedirectAttributes ra) {
        svc.delete(id);
        ra.addFlashAttribute("msg", "인수품을 지웠습니다.");
        return "redirect:/dm/loans";
    }

    /** NAS 엑셀에서 가져오기 — 없는 건만 넣는다 */
    @PostMapping("/import-nas")
    public String importNas(RedirectAttributes ra) {
        try {
            LoanService.ImportResult r = svc.importNas();
            ra.addFlashAttribute("msg", "엑셀에서 가져왔습니다 — 새로 넣은 건 " + r.added() + "건"
                    + (r.skipped() > 0 ? ", 이미 있거나 빈 줄 " + r.skipped() + "건 건너뜀" : ""));
            if (!r.messages().isEmpty())
                ra.addFlashAttribute("err", String.join(" / ", r.messages().subList(0, Math.min(8, r.messages().size()))));
        } catch (Exception e) { ra.addFlashAttribute("err", "가져오기 실패: " + e.getMessage()); }
        return "redirect:/dm/loans?state=전체";
    }

    /** 파일을 직접 올려 가져오기 */
    @PostMapping("/import")
    public String importFile(@RequestParam("file") MultipartFile file, RedirectAttributes ra) {
        if (file == null || file.isEmpty()) { ra.addFlashAttribute("err", "엑셀 파일을 고르세요."); return "redirect:/dm/loans"; }
        try (var in = file.getInputStream()) {
            LoanService.ImportResult r = svc.importXls(in);
            ra.addFlashAttribute("msg", "가져왔습니다 — 새로 넣은 건 " + r.added() + "건"
                    + (r.skipped() > 0 ? ", 건너뜀 " + r.skipped() + "건" : ""));
            if (!r.messages().isEmpty())
                ra.addFlashAttribute("err", String.join(" / ", r.messages().subList(0, Math.min(8, r.messages().size()))));
        } catch (Exception e) { ra.addFlashAttribute("err", "가져오기 실패: " + e.getMessage()); }
        return "redirect:/dm/loans?state=전체";
    }

    @GetMapping("/export.xlsx")
    public ResponseEntity<byte[]> export(@RequestParam(defaultValue = "전체") String state,
                                         @RequestParam(defaultValue = "") String customer,
                                         @RequestParam(defaultValue = "") String q) throws IOException {
        byte[] body = svc.excel(svc.list(state, customer, q));
        String name = "인수품 목록 및 회수 현황_" + LocalDate.now() + ".xlsx";
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''"
                        + enc(name).replace("+", "%20"))
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(body);
    }

    private void common(Model m) {
        m.addAttribute("biz", BizType.DM);
        m.addAttribute("canReturn", svc.canReturn());       // [회수 완료] 는 권한이 있는 관리자만
        m.addAttribute("lead", svc.lead());
        m.addAttribute("nasFile", svc.nasFile() == null ? "" : svc.nasFile().toString());
        m.addAttribute("active_menu", "loans");
    }

    private static String safeBack(String back, String def) {
        return back != null && back.startsWith("/dm/loans") && !back.contains("//") && !back.contains("\\") ? back : def;
    }
    private static String enc(String s) { return URLEncoder.encode(s == null ? "" : s, StandardCharsets.UTF_8); }
}
