package kr.co.dss.biz.web;

import kr.co.dss.biz.BizType;
import kr.co.dss.biz.Stages;
import kr.co.dss.biz.domain.Deal;
import kr.co.dss.biz.service.*;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDate;
import java.util.*;

/** 외자 안건 관리 (/fx/deals) — 내자 안건 관리는 없앴다 */
@Controller
@RequestMapping("/{biz:fx}/deals")
public class DealController {
    private final DealService deals;
    private final ViewService views;
    private final MasterService master;
    private final SettingService settings;
    private final MailService mail;
    private final ExcelService excel;
    private final ArchiveService archive;

    public DealController(DealService deals, ViewService views, MasterService master, SettingService settings,
                          MailService mail, ExcelService excel, ArchiveService archive) {
        this.deals = deals; this.views = views; this.master = master; this.settings = settings;
        this.mail = mail; this.excel = excel; this.archive = archive;
    }

    private static String url(BizType biz) { return "/" + biz.code().toLowerCase(); }

    // ---- 목록 ----------------------------------------------------------------
    @GetMapping
    public String list(@PathVariable BizType biz,
                       @RequestParam(defaultValue = "all") String view, @RequestParam(defaultValue = "") String q,
                       @RequestParam(defaultValue = "") String customer, @RequestParam(defaultValue = "진행중") String status,
                       Model m) {
        ViewService.Result r = views.build(biz, view, deals.filtered(biz, q, customer, status));
        m.addAttribute("biz", biz);
        m.addAttribute("result", r);
        m.addAttribute("views", views.views(biz));
        m.addAttribute("view", r.view().key()); m.addAttribute("q", q);
        m.addAttribute("customer", customer); m.addAttribute("status", status);
        m.addAttribute("customers", master.companies("고객사"));
        m.addAttribute("statuses", Stages.STATUSES);
        m.addAttribute("active_menu", "deals");
        return "deals/list";
    }

    @GetMapping("/new")
    public String create(@PathVariable BizType biz) {
        return "redirect:" + url(biz) + "/deals/" + deals.create(biz).getId() + "?step=0";
    }

    // ---- 상세 / 단계별 진행 -------------------------------------------------------
    @GetMapping("/{id}")
    public String detail(@PathVariable BizType biz, @PathVariable Long id,
                         @RequestParam(required = false) Integer step,
                         @RequestParam(defaultValue = "flow") String tab, Model m) {
        Deal d = deals.get(id);
        int cur = step != null ? Math.max(0, Math.min(Stages.count(d.getBizType()) - 1, step)) : deals.currentStage(d);
        m.addAttribute("biz", d.getBizType());
        m.addAttribute("deal", d);
        m.addAttribute("form", DealForm.of(d).splitKind(master.codes("biz.구분")));
        m.addAttribute("stages", Stages.of(d.getBizType()));
        m.addAttribute("stageMap", deals.stageMap(d));
        m.addAttribute("done", deals.doneSet(id));
        m.addAttribute("progress", deals.progress(d));
        m.addAttribute("deadline", deals.nextDeadline(d));
        m.addAttribute("cur", cur);
        m.addAttribute("tab", tab);
        m.addAttribute("lcRule", master.lcRule(d.customerCode()));
        m.addAttribute("lcCustom", master.hasCustomRule(d.customerCode()));
        m.addAttribute("lcRequestDue", deals.lcRequestDue(d));
        m.addAttribute("customers", master.companies("고객사"));
        m.addAttribute("endUsers", master.companies("최종고객사"));
        m.addAttribute("kinds", master.codes("biz.구분"));
        m.addAttribute("currencies", master.codes("com.통화"));
        m.addAttribute("units", master.codes("biz.수량단위"));
        m.addAttribute("statuses", Stages.STATUSES);
        m.addAttribute("stageFolder", archive.stageFolder(d, cur));
        // 단계마다 필요한 자료 — 안건 폴더 아래 단계 폴더에 올려 둔다
        String files = archive.dealStageFolder(d, cur);
        m.addAttribute("fileFolder", files);
        m.addAttribute("stageFiles", archive.files(files));
        m.addAttribute("rootOk", archive.rootExists());
        m.addAttribute("active_menu", "deals");
        return "deals/form";
    }

    @PostMapping("/{id}")
    public String save(@PathVariable BizType biz, @PathVariable Long id, @ModelAttribute("form") DealForm form,
                       @RequestParam(defaultValue = "0") int step, @RequestParam(defaultValue = "flow") String tab,
                       RedirectAttributes ra) {
        Deal d = deals.get(id);
        form.applyTo(d, master);
        if (form.isRecalcLc()) deals.autoLc(d, true);
        deals.save(d);
        ra.addFlashAttribute("msg", "저장했습니다 — " + d.getDocNo());
        return "redirect:" + url(d.getBizType()) + "/deals/" + id + "?step=" + step + "&tab=" + tab;
    }

    /** 단계 저장: done=on 이면 완료(날짜 없으면 오늘). action=next 면 다음 단계로 이동 */
    @PostMapping("/{id}/stage/{no}")
    public String stage(@PathVariable BizType biz, @PathVariable Long id, @PathVariable int no,
                        @RequestParam(required = false) String done,
                        @RequestParam(required = false) String doneDate,
                        @RequestParam(defaultValue = "") String memo,
                        @RequestParam(defaultValue = "save") String action,
                        @ModelAttribute("form") DealForm form,
                        RedirectAttributes ra) {
        Deal d = deals.get(id);
        form.applyTo(d, master);                    // 같은 화면의 입력값도 함께 저장
        if (form.isRecalcLc()) deals.autoLc(d, true);
        deals.save(d);

        BizType b = d.getBizType();
        LocalDate dd = (doneDate == null || doneDate.isBlank()) ? null : LocalDate.parse(doneDate);
        int next = no;
        if ("next".equals(action)) {
            next = deals.completeStage(d, no, memo);
            if (no == Stages.count(b) - 1)
                ra.addFlashAttribute("msg", "마지막 단계까지 완료했습니다. 상태를 '완료'로 바꾸려면 [전체 항목]에서 변경하세요.");
            else ra.addFlashAttribute("msg", no + "단계 완료 → " + next + ". " + Stages.name(b, next));
        } else {
            boolean isDone = done != null;
            deals.setStage(id, no, isDone ? (dd != null ? dd : LocalDate.now()) : null, memo);
            ra.addFlashAttribute("msg", "저장했습니다");
        }
        return "redirect:" + url(b) + "/deals/" + id + "?step=" + next;
    }

    // ---- 단계 자료 (파일 첨부) -----------------------------------------------------
    /** 이 단계에 필요한 자료를 올린다 — 안건 폴더 아래 단계 폴더에 들어간다 (폴더가 없으면 만든다) */
    @PostMapping("/{id}/files")
    public String upload(@PathVariable BizType biz, @PathVariable Long id,
                         @RequestParam(defaultValue = "0") int step,
                         @ModelAttribute("form") DealForm form,
                         @RequestParam(value = "files", required = false) MultipartFile[] files,
                         RedirectAttributes ra) {
        Deal d = deals.get(id);
        form.applyTo(d, master);                    // 같은 화면의 입력값도 함께 저장
        deals.save(d);
        int cur = Math.max(0, Math.min(Stages.count(d.getBizType()) - 1, step));
        if (files == null || files.length == 0 || java.util.Arrays.stream(files).allMatch(f -> f == null || f.isEmpty()))
            ra.addFlashAttribute("err", "올릴 파일을 고르세요.");
        else try {
            String folder = archive.dealStageFolder(d, cur);
            List<String> saved = new ArrayList<>();
            for (MultipartFile f : files)
                if (f != null && !f.isEmpty()) saved.add(archive.putDocument(folder, f, null));
            // 안건 폴더가 비어 있었으면 이번에 만든 폴더를 안건에 적어 둔다 (다음 단계도 같은 자리에)
            if (d.getArchiveDir() == null || d.getArchiveDir().isBlank()) {
                d.setArchiveDir(archive.dealFolder(d));
                deals.save(d);
            }
            ra.addFlashAttribute("msg", cur + "단계 자료 " + saved.size() + "개를 올렸습니다 — " + folder);
        } catch (Exception e) { ra.addFlashAttribute("err", "자료를 올리지 못했습니다: " + e.getMessage()); }
        return "redirect:" + url(d.getBizType()) + "/deals/" + id + "?step=" + cur;
    }

    /** 올린 자료를 자료방 휴지통으로 옮긴다 (이 단계 폴더에 있는 파일만) */
    @PostMapping("/{id}/files/delete")
    public String fileDelete(@PathVariable BizType biz, @PathVariable Long id,
                             @RequestParam(defaultValue = "0") int step, @RequestParam String path,
                             RedirectAttributes ra) {
        Deal d = deals.get(id);
        int cur = Math.max(0, Math.min(Stages.count(d.getBizType()) - 1, step));
        String folder = archive.dealStageFolder(d, cur);
        boolean mine = archive.files(folder).stream().anyMatch(f -> f.rel().equals(path));
        if (!mine) ra.addFlashAttribute("err", "이 단계의 자료가 아닙니다: " + path);
        else try {
            archive.trash(path);
            ra.addFlashAttribute("msg", "휴지통(" + ArchiveService.TRASH + ")으로 옮겼습니다: " + path);
        } catch (Exception e) { ra.addFlashAttribute("err", e.getMessage()); }
        return "redirect:" + url(d.getBizType()) + "/deals/" + id + "?step=" + cur;
    }

    @PostMapping("/{id}/delete")
    public String delete(@PathVariable BizType biz, @PathVariable Long id, RedirectAttributes ra) {
        deals.softDelete(id);
        ra.addFlashAttribute("msg", "삭제했습니다");
        return "redirect:" + url(biz) + "/deals";
    }

    @PostMapping("/{id}/duplicate")
    public String duplicate(@PathVariable BizType biz, @PathVariable Long id) {
        Deal n = deals.duplicate(id);
        return "redirect:" + url(n.getBizType()) + "/deals/" + n.getId();
    }

    /** 단계별 자료 폴더로 이동 */
    @GetMapping("/{id}/folder")
    public String folder(@PathVariable BizType biz, @PathVariable Long id, @RequestParam(required = false) Integer stage) {
        Deal d = deals.get(id);
        String rel = archive.stageFolder(d, stage);
        return "redirect:/archive?biz=" + d.getBizType().code()
                + "&path=" + java.net.URLEncoder.encode(rel, java.nio.charset.StandardCharsets.UTF_8);
    }

    // ---- 신용장 자동계산 (JSON, 외자 전용) --------------------------------------
    @GetMapping("/lc-calc")
    @ResponseBody
    public Map<String, Object> lcCalc(@PathVariable BizType biz, @RequestParam String fca,
                                      @RequestParam(defaultValue = "") String customer) {
        LocalDate f = LocalDate.parse(fca);
        int[] r = master.lcRule(customer);
        return Map.of("latestShipment", f.plusDays(r[0]).toString(), "expiryDate", f.plusDays(r[1]).toString(),
                "requestDue", f.minusDays(settings.lcLead()).toString(), "shipDays", r[0], "expiryDays", r[1],
                "custom", master.hasCustomRule(customer));
    }

    // ---- Offer Sheet 메일 (외자 전용) -------------------------------------------
    @GetMapping("/mail")
    public String mail(@PathVariable BizType biz, @RequestParam(defaultValue = "") String ids, Model m) {
        List<Deal> list = new ArrayList<>();
        for (String s : ids.split(",")) if (!s.isBlank()) { try { list.add(deals.get(Long.parseLong(s.trim()))); } catch (Exception ignore) {} }
        list.removeIf(d -> !d.isFx());
        m.addAttribute("biz", biz);
        m.addAttribute("text", mail.offerSheetMail(list));
        m.addAttribute("count", list.size());
        m.addAttribute("active_menu", "deals");
        return "deals/mail";
    }

    // ---- 엑셀 ----------------------------------------------------------------
    @GetMapping("/export.xlsx")
    public ResponseEntity<byte[]> export(@PathVariable BizType biz) throws Exception {
        byte[] body = excel.build(biz);
        String name = "DSS_" + biz.label() + "안건_" + LocalDate.now().toString().replace("-", "") + ".xlsx";
        String enc = java.net.URLEncoder.encode(name, java.nio.charset.StandardCharsets.UTF_8).replace("+", "%20");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + enc)
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(body);
    }
}
