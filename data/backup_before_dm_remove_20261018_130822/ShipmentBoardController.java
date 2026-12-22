package kr.co.dss.biz.web;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * 예전 출하증 확인 주소(/dm/shipments). 출하증 확인은 안건 관리의 [납품 · 출하증] 보기로 합쳐졌다 — 그쪽으로 보낸다.
 */
@Controller
public class ShipmentBoardController {
    @GetMapping("/dm/shipments")
    public String moved(@RequestParam(defaultValue = "") String state, @RequestParam(defaultValue = "") String q,
                        @RequestParam(defaultValue = "") String role) {
        return "redirect:/dm/deals?view=deliver&state=" + enc(state) + "&q=" + enc(q) + "&role=" + enc(role);
    }

    private static String enc(String s) { return URLEncoder.encode(s, StandardCharsets.UTF_8); }
}
