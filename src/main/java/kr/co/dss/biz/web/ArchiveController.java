package kr.co.dss.biz.web;

import kr.co.dss.biz.BizType;
import kr.co.dss.biz.service.ArchiveService;
import org.springframework.core.io.FileSystemResource;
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
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 자료방. 파일은 그대로 두고 화면에서만 내자/외자로 나눠 본다.
 * biz 가 비어 있으면 전체, FX/DM 이면 그 구분 + 공통(CM) 만 보인다.
 */
@Controller
@RequestMapping("/archive")
public class ArchiveController {
    private final ArchiveService archive;
    public ArchiveController(ArchiveService archive) { this.archive = archive; }

    private static BizType parse(String biz) {
        if (biz == null || biz.isBlank() || "ALL".equalsIgnoreCase(biz)) return null;
        return BizType.of(biz);
    }

    @GetMapping
    public String browse(@RequestParam(defaultValue = "") String path,
                         @RequestParam(defaultValue = "") String q,
                         @RequestParam(defaultValue = "") String biz, Model m) {
        BizType b = parse(biz);
        m.addAttribute("root", archive.rootText());
        m.addAttribute("rootOk", archive.rootExists());
        m.addAttribute("tops", archive.topFolders(b));
        m.addAttribute("path", path);
        m.addAttribute("q", q);
        m.addAttribute("biz", b);
        m.addAttribute("bizParam", b == null ? "" : b.code());
        if (!q.isBlank()) m.addAttribute("results", archive.search(path, q, b));
        m.addAttribute("listing", archive.list(path, b));
        m.addAttribute("active_menu", "archive");
        return "archive";
    }

    @GetMapping("/download")
    public ResponseEntity<FileSystemResource> download(@RequestParam String path) throws Exception {
        Path p = archive.resolve(path);
        if (!Files.isRegularFile(p)) return ResponseEntity.notFound().build();
        String name = p.getFileName().toString();
        String enc = URLEncoder.encode(name, StandardCharsets.UTF_8).replace("+", "%20");
        String ct = Files.probeContentType(p);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename*=UTF-8''" + enc)
                .contentType(ct == null ? MediaType.APPLICATION_OCTET_STREAM : MediaType.parseMediaType(ct))
                .body(new FileSystemResource(p));
    }

    @PostMapping("/upload")
    public String upload(@RequestParam String path, @RequestParam("files") MultipartFile[] files,
                         @RequestParam(defaultValue = "rename") String conflict,
                         @RequestParam(defaultValue = "") String biz, RedirectAttributes ra) {
        try {
            var msgs = archive.upload(path, files, conflict);
            ra.addFlashAttribute("msg", msgs.size() + "개 처리: " + String.join(", ", msgs.subList(0, Math.min(5, msgs.size()))) + (msgs.size() > 5 ? " …" : ""));
        } catch (Exception e) { ra.addFlashAttribute("err", e.getMessage()); }
        return back(path, biz);
    }

    @PostMapping("/mkdir")
    public String mkdir(@RequestParam String path, @RequestParam String name,
                        @RequestParam(defaultValue = "") String biz, RedirectAttributes ra) {
        try { archive.mkdir(path, name); ra.addFlashAttribute("msg", "폴더 생성: " + name); }
        catch (Exception e) { ra.addFlashAttribute("err", e.getMessage()); }
        return back(path, biz);
    }

    @PostMapping("/rename")
    public String rename(@RequestParam String path, @RequestParam String target, @RequestParam String name,
                         @RequestParam(defaultValue = "") String biz, RedirectAttributes ra) {
        try { archive.rename(target, name); ra.addFlashAttribute("msg", "이름 변경: " + name); }
        catch (Exception e) { ra.addFlashAttribute("err", e.getMessage()); }
        return back(path, biz);
    }

    @PostMapping("/delete")
    public String delete(@RequestParam String path, @RequestParam("targets") java.util.List<String> targets,
                         @RequestParam(defaultValue = "") String biz, RedirectAttributes ra) {
        int ok = 0;
        for (String t : targets) { try { archive.trash(t); ok++; } catch (Exception ignore) {} }
        ra.addFlashAttribute("msg", ok + "개를 휴지통(" + ArchiveService.TRASH + ")으로 옮겼습니다");
        return back(path, biz);
    }

    /** 폴더의 업무구분 지정 — 파일은 옮기지 않고 표시만 바꾼다 */
    @PostMapping("/classify")
    public String classify(@RequestParam String path, @RequestParam String target,
                           @RequestParam("bizType") String bizType, @RequestParam(defaultValue = "") String note,
                           @RequestParam(defaultValue = "") String biz, RedirectAttributes ra) {
        try {
            if (bizType == null || bizType.isBlank()) archive.deleteMap(target);
            else archive.setMap(target, bizType, note);
            ra.addFlashAttribute("msg", "업무구분 지정: " + target + " → "
                    + switch (bizType == null ? "" : bizType) { case "FX" -> "외자"; case "DM" -> "내자"; case "CM" -> "공통"; default -> "(해제)"; });
        } catch (Exception e) { ra.addFlashAttribute("err", e.getMessage()); }
        return back(path, biz);
    }

    private static String back(String path, String biz) {
        return "redirect:/archive?path=" + URLEncoder.encode(path == null ? "" : path, StandardCharsets.UTF_8)
                + "&biz=" + (biz == null ? "" : biz);
    }
}
