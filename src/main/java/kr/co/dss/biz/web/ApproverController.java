package kr.co.dss.biz.web;

import kr.co.dss.biz.domain.Approver;
import kr.co.dss.biz.service.ApproverService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.Optional;

/**
 * 사용자 · 권한 관리 (/admins) — 등록한 사람마다
 * 시스템 접근 · 역할(관리자) · 항목별 권한(발주서 결재 · 견적서 결재 · CS 재고 수정 · 인수품 회수 확인)을 정한다.
 */
@Controller
@RequestMapping("/admins")
public class ApproverController {
    private final ApproverService svc;
    private final kr.co.dss.biz.service.NotifyService notify;
    private final kr.co.dss.biz.service.SettingService settings;

    public ApproverController(ApproverService svc, kr.co.dss.biz.service.NotifyService notify,
                              kr.co.dss.biz.service.SettingService settings) {
        this.svc = svc; this.notify = notify; this.settings = settings;
    }

    @GetMapping
    public String page(Model m) {
        common(m);
        m.addAttribute("admins", svc.all());
        return "admins";
    }

    /** 사용자 한 사람 — [시스템 접근 / 역할] 을 누르면 열리는 화면 */
    @GetMapping("/{id}")
    public String user(@PathVariable Long id, Model m, RedirectAttributes ra) {
        Optional<Approver> a = svc.get(id);
        if (a.isEmpty()) { ra.addFlashAttribute("err", "없는 사용자입니다."); return "redirect:/admins"; }
        common(m);
        m.addAttribute("a", a.get());
        return "admin-user";
    }

    /** 간단 등록 — 로그인 ID · 이름 · 직책 (항목별 권한은 뒤에서 자세히 정한다) */
    @PostMapping
    public String add(@RequestParam String userId, @RequestParam(defaultValue = "") String name,
                      @RequestParam(defaultValue = "") String roleName, @RequestParam(defaultValue = "") String note,
                      RedirectAttributes ra) {
        try {
            Approver a = svc.add(userId, name, roleName, note);
            ra.addFlashAttribute("msg", "사용자를 등록했습니다 — " + a.display()
                    + " · 권한은 [시스템 접근 / 역할] 에서 정하세요 (지금은 모든 항목 허용)");
            return "redirect:/admins/" + a.getId();
        } catch (Exception e) {
            ra.addFlashAttribute("err", e.getMessage());
            return "redirect:/admins";
        }
    }

    /** 사용자 한 사람 저장 — 시스템 접근 · 역할 · 항목별 권한 */
    @PostMapping("/{id}")
    public String save(@PathVariable Long id, @RequestParam String userId,
                       @RequestParam(defaultValue = "") String name, @RequestParam(defaultValue = "") String roleName,
                       @RequestParam(defaultValue = "") String activeOk, @RequestParam(defaultValue = "") String adminOk,
                       @RequestParam(defaultValue = "") String orderOk, @RequestParam(defaultValue = "") String quoteOk,
                       @RequestParam(defaultValue = "") String stockOk, @RequestParam(defaultValue = "") String loanOk,
                       @RequestParam(defaultValue = "") String alLoanOk, @RequestParam(defaultValue = "") String alOrderOk,
                       @RequestParam(defaultValue = "") String alQuoteOk, @RequestParam(defaultValue = "") String alFxOk,
                       @RequestParam(defaultValue = "") String note, RedirectAttributes ra) {
        try {
            Approver a = svc.save(id, userId, name, roleName, on(activeOk), on(adminOk),
                    on(orderOk), on(quoteOk), on(stockOk), on(loanOk),
                    on(alLoanOk), on(alOrderOk), on(alQuoteOk), on(alFxOk), note);
            ra.addFlashAttribute("msg", "저장했습니다 — " + a.display()
                    + " (" + a.statusText() + " · " + a.roleText()
                    + (a.powerText().isBlank() ? "" : " · " + a.powerText()) + ")");
        } catch (Exception e) { ra.addFlashAttribute("err", e.getMessage()); }
        return "redirect:/admins/" + id;
    }

    /** 정지 · 정지 해제 */
    @PostMapping("/{id}/suspend")
    public String suspend(@PathVariable Long id, @RequestParam(defaultValue = "on") String on,
                          @RequestParam(defaultValue = "") String back, RedirectAttributes ra) {
        try { ra.addFlashAttribute("msg", svc.suspend(id, !"off".equals(on))); }
        catch (Exception e) { ra.addFlashAttribute("err", e.getMessage()); }
        return "redirect:" + ("list".equals(back) ? "/admins" : "/admins/" + id);
    }

    /** 관리자 지정 · 해제 */
    @PostMapping("/{id}/admin")
    public String admin(@PathVariable Long id, @RequestParam(defaultValue = "on") String on,
                        @RequestParam(defaultValue = "") String back, RedirectAttributes ra) {
        try { ra.addFlashAttribute("msg", svc.setAdmin(id, !"off".equals(on))); }
        catch (Exception e) { ra.addFlashAttribute("err", e.getMessage()); }
        return "redirect:" + ("list".equals(back) ? "/admins" : "/admins/" + id);
    }

    /** 삭제 — 정지된 사용자만 */
    @PostMapping("/{id}/delete")
    public String delete(@PathVariable Long id, RedirectAttributes ra) {
        try { ra.addFlashAttribute("msg", "사용자를 지웠습니다 — " + svc.delete(id)); }
        catch (Exception e) { ra.addFlashAttribute("err", e.getMessage()); }
        return "redirect:/admins";
    }

    /** 알림 설정 저장 — 켜기/끄기와 기준(일 · 수량) */
    @PostMapping("/alerts")
    public String alerts(@RequestParam(defaultValue = "") String loanOn, @RequestParam(defaultValue = "-1") int loanLead,
                         @RequestParam(defaultValue = "") String orderOn, @RequestParam(defaultValue = "") String quoteOn,
                         @RequestParam(defaultValue = "") String fxOn, @RequestParam(defaultValue = "-1") int horizon,
                         @RequestParam(defaultValue = "INFO") String loanType,
                         @RequestParam(defaultValue = "INFO") String orderType,
                         @RequestParam(defaultValue = "INFO") String quoteType,
                         @RequestParam(defaultValue = "INFO") String fxType,
                         RedirectAttributes ra) {
        if (!svc.canAdminNow()) {
            ra.addFlashAttribute("err", "알림 설정을 바꿀 수 있는 역할이 아닙니다 — 관리자에게 부탁하세요.");
            return "redirect:/admins";
        }
        try {
            notify.saveSettings(on(loanOn), loanType, loanLead, on(orderOn), orderType,
                    on(quoteOn), quoteType, on(fxOn), fxType, horizon);
            ra.addFlashAttribute("msg", "알림 설정을 저장했습니다 — 켠 알림: "
                    + notify.kinds().stream().filter(kr.co.dss.biz.service.NotifyService.Kind::on)
                            .map(kr.co.dss.biz.service.NotifyService.Kind::label).reduce((x, y) -> x + " · " + y).orElse("없음"));
        } catch (Exception e) { ra.addFlashAttribute("err", e.getMessage()); }
        return "redirect:/admins";
    }

    private void common(Model m) {
        m.addAttribute("alertKinds", notify.kinds());
        m.addAttribute("loanLead", settings.loanLead());
        m.addAttribute("horizon", settings.horizon());
        m.addAttribute("inUse", svc.inUse());
        m.addAttribute("canManage", svc.canAdminNow());
        m.addAttribute("adminCount", svc.admins().size());
        m.addAttribute("roles", kr.co.dss.biz.service.DomOrderPrintService.AP_TITLES);
        m.addAttribute("active_menu", "admins");
    }

    private static boolean on(String v) { return "on".equals(v) || "true".equals(v) || "Y".equals(v); }
}
