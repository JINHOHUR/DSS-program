package kr.co.dss.biz.web;

import kr.co.dss.biz.service.NotifyService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** 알림 — 오른쪽 위 종에서 [확인] 을 누르면 그 사람 종에서 사라진다 (정보확인용만) */
@Controller
@RequestMapping("/notices")
public class NoticeController {
    private final NotifyService notify;

    public NoticeController(NotifyService notify) { this.notify = notify; }

    /** 알림 전부 보기 — 종의 [모두 보기] */
    @GetMapping
    public String page(Model m) {
        m.addAttribute("groups", notify.groups(true));
        m.addAttribute("active_menu", "");
        return "notices";
    }

    /** 한 건 확인 */
    @PostMapping("/read")
    public String read(@RequestParam String kind, @RequestParam String ref,
                       @RequestParam(defaultValue = "/") String back, RedirectAttributes ra) {
        try { notify.read(kind, ref); }
        catch (Exception e) { ra.addFlashAttribute("err", "확인 표시를 하지 못했습니다: " + e.getMessage()); }
        return "redirect:" + safe(back);
    }

    /** 보이는 정보확인용 알림 모두 확인 */
    @PostMapping("/read-all")
    public String readAll(@RequestParam(defaultValue = "/") String back, RedirectAttributes ra) {
        try {
            int n = notify.readAll();
            ra.addFlashAttribute("msg", n == 0 ? "확인할 알림이 없습니다 (승인용 알림은 실제로 처리해야 사라집니다)"
                    : "알림 " + n + "건을 확인했습니다.");
        } catch (Exception e) { ra.addFlashAttribute("err", e.getMessage()); }
        return "redirect:" + safe(back);
    }

    /** 돌아갈 주소는 이 프로그램 안으로만 */
    private static String safe(String back) {
        return back != null && back.startsWith("/") && !back.startsWith("//") && !back.contains("\\") ? back : "/";
    }
}
