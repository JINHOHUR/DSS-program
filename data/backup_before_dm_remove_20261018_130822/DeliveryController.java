package kr.co.dss.biz.web;

import kr.co.dss.biz.BizType;
import kr.co.dss.biz.auth.UserContext;
import kr.co.dss.biz.domain.Approval;
import kr.co.dss.biz.domain.Deal;
import kr.co.dss.biz.domain.Delivery;
import kr.co.dss.biz.domain.Shipment;
import kr.co.dss.biz.service.*;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

/**
 * 내자 납품 = 출하증 작성 · 확인 화면.
 * P.O 발행 완료와 견적서/발주서(안건 0단계에서 등록)를 여기서 함께 확인하고,
 * 출하증마다 수리소 담당 → 납품담당 → 차장 → 부장 → 대표이사 확인을 체크한다.
 */
@Controller
@RequestMapping("/{biz:dm}/deals/{id}/deliveries")
public class DeliveryController {
    private final DealService deals;
    private final DeliveryService svc;
    private final MasterService master;
    private final ArchiveService archive;
    private final PoParser parser;
    private final PoImportService importer;
    private final ShipmentPrintService print;

    public DeliveryController(DealService deals, DeliveryService svc, MasterService master,
                              ArchiveService archive,
                              PoParser parser, PoImportService importer, ShipmentPrintService print) {
        this.deals = deals; this.svc = svc; this.master = master; this.archive = archive;
        this.parser = parser; this.importer = importer; this.print = print;
    }

    /** 출하증 품명 선택 목록 (설정 · 선택 목록에서 고친다) */
    public static final String PRODUCT_CAT = "biz.출하품명";

    private static String back(Long id) { return "redirect:/dm/deals/" + id + "/deliveries"; }

    private Deal dm(Long id) {
        Deal d = deals.get(id);
        if (!d.isDm()) throw new IllegalArgumentException("내자 안건이 아닙니다: " + d.getDocNo());
        return d;
    }

    /** 이 안건의 출하증인지 확인하고 돌려준다 */
    private Shipment sheetOf(Long id, Long shipmentId) {
        Shipment s = svc.get(shipmentId);
        if (!s.getDealId().equals(id)) throw new IllegalArgumentException("다른 안건의 출하증입니다.");
        return s;
    }

    @GetMapping
    public String page(@PathVariable Long id, @RequestParam(required = false) Long edit, Model m) {
        Deal d = dm(id);
        m.addAttribute("biz", BizType.DM);
        m.addAttribute("deal", d);
        m.addAttribute("stages", kr.co.dss.biz.Stages.of(BizType.DM));        // 안건 화면과 같은 단계 칩
        m.addAttribute("done", deals.doneSet(id));
        m.addAttribute("progress", deals.progress(d));
        m.addAttribute("deliveryStage", kr.co.dss.biz.Stages.DM_DELIVERY);
        m.addAttribute("stepNames", kr.co.dss.biz.Stages.of(BizType.DM).stream().map(s -> kr.co.dss.biz.Stages.shortName(BizType.DM, s.no())).toList());
        m.addAttribute("sheets", svc.sheets(id));
        m.addAttribute("roles", Approval.SHIP_LINE);
        m.addAttribute("shipTos", svc.shipToChoices());
        m.addAttribute("products", master.codes(PRODUCT_CAT));
        Shipment target = null;
        if (edit != null) {
            Shipment s = svc.get(edit);
            if (s.getDealId().equals(id) && !s.isFixed()) target = s;
        }
        m.addAttribute("edit", target);
        m.addAttribute("form", target == null ? ShipmentForm.blank(UserContext.current().display(), d, !alreadyShipped(d))
                                              : ShipmentForm.of(target, svc.items(target.getId())));
        m.addAttribute("quoteOk", archive.fileExists(d.getQuoteFile()));
        m.addAttribute("poOk", archive.fileExists(d.getPoFile()));
        m.addAttribute("rootOk", archive.rootExists());
        m.addAttribute("today", LocalDate.now().toString());
        m.addAttribute("active_menu", "deals");
        return "deals/delivery";
    }

    /**
     * 안건의 품목이 이미 출하증에 올라갔는가 — 그렇다면 새 출하증 첫 줄을 다시 채우지 않는다.
     * S/N 이 있으면 같은 S/N 줄이 있는지로, 없으면 출하증 품목이 하나라도 있는지로 본다.
     */
    private boolean alreadyShipped(Deal d) {
        List<Delivery> all = svc.list(d.getId());
        String sn = d.getSerialNo();
        if (sn != null && !sn.isBlank()) return all.stream().anyMatch(x -> sn.trim().equals(x.getSerialNo()));
        return !all.isEmpty();
    }

    // P.O 발행 완료 · 견적서 · 고객 발주서 입력과 첨부는 안건 0단계(DealController)로 옮겼다.

    // ---- 발주서 내용 자동 채우기 (안건 0단계에서 들어온다) ------------------------------
    /** 등록된 발주서(엑셀)를 읽어 줄 목록을 보여준다 */
    @GetMapping("/scan")
    public String scan(@PathVariable Long id,
                       @RequestParam(required = false) String path,
                       @RequestParam(required = false) String q, Model m) {
        Deal d = dm(id);
        String rel = (path == null || path.isBlank()) ? d.getPoFile() : path;
        String query = q != null ? q : (d.getPoNo() == null ? "" : d.getPoNo());
        java.nio.file.Path file = null;
        try { if (rel != null && !rel.isBlank()) file = archive.resolve(rel); }
        catch (RuntimeException ignore) {}

        m.addAttribute("biz", BizType.DM);
        m.addAttribute("deal", d);
        m.addAttribute("rel", rel == null ? "" : rel);
        m.addAttribute("q", query);
        m.addAttribute("scan", parser.scan(file, query, 200));
        m.addAttribute("labels", PoParser.LABELS);
        m.addAttribute("active_menu", "deals");
        return "deals/po-scan";
    }

    /** 고른 줄을 안건에 채운다 */
    @PostMapping("/scan/apply")
    public String apply(@PathVariable Long id, @RequestParam String rel, @RequestParam(defaultValue = "") String q,
                        @RequestParam int index,
                        @RequestParam(defaultValue = "") String overwrite,
                        @RequestParam(defaultValue = "") String makeDelivery,
                        RedirectAttributes ra) {
        Deal d = dm(id);
        try {
            PoParser.Scan s = parser.scan(archive.resolve(rel), q, 200);
            PoParser.PoRow row = s.rows().stream().filter(r -> r.index() == index).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("고른 줄을 찾지 못했습니다. 다시 읽어주세요."));
            PoImportService.Applied a = importer.apply(d, row, on(overwrite), on(makeDelivery));
            if (a.nothing()) ra.addFlashAttribute("err", "채울 내용이 없습니다. 이미 값이 있는 칸은 그대로 두었습니다 — 덮어쓰려면 '이미 입력된 값도 덮어쓰기' 를 켜세요.");
            else {
                StringBuilder sb = new StringBuilder("발주서에서 " + a.filled().size() + "개 칸을 채웠습니다: ");
                sb.append(String.join(", ", a.filled()));
                if (!a.kept().isEmpty()) sb.append("   |   그대로 둔 칸: ").append(String.join(", ", a.kept()));
                if (a.delivery() != null) sb.append("   |   ").append(a.delivery());
                ra.addFlashAttribute("msg", sb.toString());
            }
            if (!a.missed().isEmpty()) ra.addFlashAttribute("err", String.join(" / ", a.missed()));
        } catch (Exception e) { ra.addFlashAttribute("err", e.getMessage()); }
        return "redirect:/dm/deals/" + id + "?step=" + kr.co.dss.biz.Stages.DM_PURCHASE;   // 들어온 안건 0단계로
    }

    private static boolean on(String v) { return "on".equals(v) || "true".equals(v); }

    // ---- 출하증 작성 · 수정 · 삭제 -------------------------------------------------
    @PostMapping
    public String save(@PathVariable Long id, @RequestParam(required = false) Long shipmentId,
                       @ModelAttribute("form") ShipmentForm form, RedirectAttributes ra) {
        Deal d = dm(id);
        try {
            if (shipmentId != null) sheetOf(id, shipmentId);
            Shipment s = svc.save(d, shipmentId, form.head(), form.lines(master));
            ra.addFlashAttribute("msg", "출하증 " + s.no() + "번 " + (shipmentId == null ? "작성" : "수정")
                    + " — 품목 " + svc.items(s.getId()).size() + "줄");
        } catch (Exception e) {
            ra.addFlashAttribute("err", e.getMessage());
            if (shipmentId != null) return back(id) + "?edit=" + shipmentId;
        }
        return back(id);
    }

    @PostMapping("/{shipmentId}/delete")
    public String delete(@PathVariable Long id, @PathVariable Long shipmentId, RedirectAttributes ra) {
        dm(id);
        try {
            Shipment s = sheetOf(id, shipmentId);
            svc.delete(shipmentId);
            ra.addFlashAttribute("msg", "출하증 " + s.no() + "번을 지웠습니다.");
        } catch (Exception e) { ra.addFlashAttribute("err", e.getMessage()); }
        return back(id);
    }

    // ---- 확인 (체크하면 확인, 체크를 풀면 취소) --------------------------------------
    @PostMapping("/{shipmentId}/approve")
    public String approve(@PathVariable Long id, @PathVariable Long shipmentId,
                          @RequestParam int step, @RequestParam(defaultValue = "") String memo,
                          @RequestParam(defaultValue = "") String on,
                          @RequestParam(defaultValue = "") String back, RedirectAttributes ra) {
        Deal d = dm(id);
        Shipment s = null;
        try {
            s = sheetOf(id, shipmentId);
            ra.addFlashAttribute("msg", "on".equals(on) || "true".equals(on)
                    ? svc.approve(d, shipmentId, step, memo)
                    : svc.cancel(shipmentId, step));
        } catch (Exception e) { ra.addFlashAttribute("err", e.getMessage()); }
        // 안건 관리 [납품 · 출하증] 목록에서 체크했으면 그 목록으로 돌아간다 — 다른 주소로는 보내지 않는다
        if (back.startsWith("/dm/deals?view=deliver") && !back.contains("//") && !back.contains("\\")) {
            Object msg = ra.getFlashAttributes().get("msg");
            if (s != null && msg != null) ra.addFlashAttribute("msg", d.getDocNo() + " 출하증 " + s.no() + "번 — " + msg);
            return "redirect:" + back;
        }
        return back(id);
    }

    // ---- 출하증 엑셀 (회사 양식에 채워서) --------------------------------------------
    @GetMapping("/{shipmentId}/print.xlsx")
    public ResponseEntity<byte[]> printXlsx(@PathVariable Long id, @PathVariable Long shipmentId) throws Exception {
        Deal d = dm(id);
        Shipment s = sheetOf(id, shipmentId);
        byte[] body = print.build(s, svc.items(shipmentId), svc.line(shipmentId));
        String enc = URLEncoder.encode(print.fileName(d, s), StandardCharsets.UTF_8).replace("+", "%20");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + enc)
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(body);
    }
}
