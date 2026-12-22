package kr.co.dss.biz.web;

import jakarta.servlet.http.HttpServletRequest;
import kr.co.dss.biz.BizType;
import kr.co.dss.biz.auth.UserContext;
import kr.co.dss.biz.service.SettingService;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.List;
import java.util.Locale;

/** 모든 화면에 공통으로 넣는 값 */
@ControllerAdvice
public class GlobalModel {
    private final SettingService settings;
    private final kr.co.dss.biz.service.NotifyService notify;

    public GlobalModel(SettingService settings, kr.co.dss.biz.service.NotifyService notify) {
        this.settings = settings; this.notify = notify;
    }

    // ---- 오른쪽 위 종(알림) — [알림 설정] 과 그 사람의 「받을 알림」 을 따른다 ----------
    /** 종을 누르면 펼쳐지는 알림 — 종류별 묶음 (건별 줄이 들어 있다) */
    @ModelAttribute("noticeGroups")
    public java.util.List<kr.co.dss.biz.service.NotifyService.Group> noticeGroups() {
        try { return notify.groups(); } catch (Exception e) { return java.util.List.of(); }
    }

    /** 「모두 확인」 단추를 보일지 (정보확인용 알림이 있을 때만) */
    @ModelAttribute("noticeHasInfo")
    public boolean noticeHasInfo() {
        try { return notify.hasInfo(); } catch (Exception e) { return false; }
    }

    /** 종에 찍히는 숫자 */
    @ModelAttribute("noticeCount")
    public int noticeCount() {
        try { return notify.noticeCount(); } catch (Exception e) { return 0; }
    }

    @ModelAttribute("me")
    public kr.co.dss.biz.auth.UserInfo me() { return UserContext.current(); }

    @ModelAttribute("companyName")
    public String companyName() { return settings.company(); }

    @ModelAttribute("appName")
    public String appName() { return "DSS 내자·외자 업무"; }

    /** 좌측 메뉴의 업무 전환 탭 */
    @ModelAttribute("bizAll")
    public List<BizType> bizAll() { return List.of(BizType.FX, BizType.DM); }

    @ModelAttribute("today")
    public String today() {
        LocalDate d = LocalDate.now();
        return d + " (" + d.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.KOREAN) + ")";
    }

    @ModelAttribute("path")
    public String path(HttpServletRequest req) { return req.getRequestURI(); }
}
