package kr.co.dss.biz.service;

import kr.co.dss.biz.BizType;
import kr.co.dss.biz.Stages;
import kr.co.dss.biz.domain.ArchiveMap;
import kr.co.dss.biz.domain.Deal;
import kr.co.dss.biz.repo.Repos.ArchiveMapRepo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Stream;

/**
 * 자료방 — 설정된 루트(로컬 또는 NAS UNC) 아래를 탐색·업로드·정리한다.
 * 파일은 옮기지 않고, com_archive_map 으로 폴더마다 내자/외자/공통을 표시한다.
 * 경로는 항상 루트 기준 상대경로로 주고받고, 루트 밖 접근은 막는다.
 */
@Service
public class ArchiveService {
    private final SettingService settings;
    private final ArchiveMapRepo maps;
    public static final String TRASH = "_휴지통";
    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    public ArchiveService(SettingService settings, ArchiveMapRepo maps) {
        this.settings = settings; this.maps = maps;
    }

    public record Entry(String name, String rel, boolean dir, long size, String mtime, int count,
                        String kind, String biz) {
        public String sizeText() { return dir ? count + "개" : ArchiveService.size(size); }
        public String bizLabel() {
            return switch (biz == null ? "" : biz) { case "FX" -> "외자"; case "DM" -> "내자"; default -> "공통"; };
        }
    }
    public record Listing(String rel, List<String> crumbs, List<Entry> entries, int dirs, int files,
                          long total, boolean ok, String error, String biz) {
        public String totalText() { return ArchiveService.size(total); }
    }

    // ---- 분류 -----------------------------------------------------------------
    /** 경로에 해당하는 업무구분. 가장 긴 상위 경로의 지정을 물려받는다. */
    public String bizOf(String rel) {
        if (rel == null || rel.isBlank()) return "CM";
        String norm = rel.replace('\\', '/');
        String best = null, bestBiz = "CM";
        for (ArchiveMap m : maps.findAll()) {
            String p = m.getPath().replace('\\', '/');
            if (norm.equals(p) || norm.startsWith(p + "/")) {
                if (best == null || p.length() > best.length()) { best = p; bestBiz = m.getBizType(); }
            }
        }
        return bestBiz;
    }

    public List<ArchiveMap> allMaps() { return maps.findAllByOrderByPathAsc(); }

    @Transactional
    public void setMap(String path, String biz, String note) {
        maps.save(new ArchiveMap(path.replace('\\', '/'), biz, note));
    }
    @Transactional
    public void deleteMap(String path) { maps.deleteById(path); }

    // ---- 경로 -----------------------------------------------------------------
    public Path root() {
        String r = settings.archiveRoot();
        return (r == null || r.isBlank()) ? null : Paths.get(r).toAbsolutePath().normalize();
    }
    public boolean rootExists() { Path r = root(); return r != null && Files.isDirectory(r); }
    public String rootText() { Path r = root(); return r == null ? "" : r.toString(); }

    public Path resolve(String rel) {
        Path root = root();
        if (root == null) throw new IllegalStateException("자료방 경로가 설정되지 않았습니다.");
        Path p = (rel == null || rel.isBlank() || ".".equals(rel)) ? root : root.resolve(rel.replace('\\', '/')).normalize();
        if (!p.startsWith(root)) throw new IllegalArgumentException("자료방 밖의 경로입니다.");
        return p;
    }
    public String rel(Path p) {
        Path root = root();
        return root.relativize(p.toAbsolutePath().normalize()).toString().replace('\\', '/');
    }

    public List<String> topFolders() {
        Path root = root();
        if (root == null || !Files.isDirectory(root)) return List.of();
        try (Stream<Path> st = Files.list(root)) {
            return st.filter(Files::isDirectory).map(p -> p.getFileName().toString())
                    .filter(n -> !n.startsWith("_") && !n.startsWith("#")).sorted().toList();
        } catch (IOException e) { return List.of(); }
    }

    /** 업무구분으로 거른 최상위 폴더 */
    public List<String> topFolders(BizType biz) {
        if (biz == null) return topFolders();
        List<String> out = new ArrayList<>();
        for (String t : topFolders()) {
            String b = bizOf(t);
            if (b.equals(biz.code()) || "CM".equals(b) || hasChildOf(t, biz)) out.add(t);
        }
        return out;
    }
    private boolean hasChildOf(String top, BizType biz) {
        for (ArchiveMap m : maps.findAll())
            if (m.getPath().startsWith(top + "/") && biz.code().equals(m.getBizType())) return true;
        return false;
    }

    public Listing list(String rel) { return list(rel, null); }

    /** biz 가 주어지면 그 구분(및 공통)에 해당하는 항목만 보여준다 */
    public Listing list(String rel, BizType biz) {
        Path dir;
        try { dir = resolve(rel); } catch (RuntimeException e) {
            return new Listing(rel, List.of(), List.of(), 0, 0, 0, false, e.getMessage(), "CM");
        }
        if (!Files.isDirectory(dir)) return new Listing(rel, List.of(), List.of(), 0, 0, 0, false, "폴더가 없습니다: " + rel, "CM");
        List<Entry> dirs = new ArrayList<>(), files = new ArrayList<>();
        long total = 0;
        try (Stream<Path> st = Files.list(dir)) {
            for (Path p : st.sorted(Comparator.comparing(x -> x.getFileName().toString(), String.CASE_INSENSITIVE_ORDER)).toList()) {
                String name = p.getFileName().toString();
                if (name.startsWith("#") || name.equalsIgnoreCase("Thumbs.db") || name.startsWith("~$")) continue;
                if (Files.isDirectory(p)) {
                    String b = bizOf(rel(p));
                    if (biz != null && !b.equals(biz.code()) && !"CM".equals(b) && !hasChildOf(rel(p), biz)) continue;
                    int cnt = 0;
                    try (Stream<Path> c = Files.list(p)) { cnt = (int) c.count(); } catch (IOException ignore) {}
                    dirs.add(new Entry(name, rel(p), true, 0, mtime(p), cnt, "폴더", b));
                } else {
                    long sz = 0; try { sz = Files.size(p); } catch (IOException ignore) {}
                    total += sz;
                    files.add(new Entry(name, rel(p), false, sz, mtime(p), 0, kind(name), bizOf(rel(dir))));
                }
            }
        } catch (IOException e) { return new Listing(rel, List.of(), List.of(), 0, 0, 0, false, e.getMessage(), "CM"); }
        List<Entry> all = new ArrayList<>(dirs); all.addAll(files);
        return new Listing(rel(dir), crumbs(rel(dir)), all, dirs.size(), files.size(), total, true, null, bizOf(rel(dir)));
    }

    public List<Entry> search(String rel, String q, BizType biz) {
        Path base;
        try { base = resolve(rel); } catch (RuntimeException e) { return List.of(); }
        String qq = q.toLowerCase();
        List<Entry> out = new ArrayList<>();
        try (Stream<Path> st = Files.walk(base)) {
            for (Path p : (Iterable<Path>) st::iterator) {
                if (out.size() >= 500) break;
                String name = p.getFileName() == null ? "" : p.getFileName().toString();
                if (!Files.isRegularFile(p) || !name.toLowerCase().contains(qq)) continue;
                if (name.equalsIgnoreCase("Thumbs.db") || name.startsWith("~$")) continue;
                String b = bizOf(rel(p.getParent()));
                if (biz != null && !b.equals(biz.code()) && !"CM".equals(b)) continue;
                long sz = 0; try { sz = Files.size(p); } catch (IOException ignore) {}
                out.add(new Entry(name, rel(p), false, sz, mtime(p), 0, rel(p.getParent()), b));
            }
        } catch (IOException ignore) {}
        return out;
    }

    // ---- 쓰기 ------------------------------------------------------------------
    public List<String> upload(String rel, MultipartFile[] files, String conflict) throws IOException {
        Path dir = resolve(rel);
        if (!Files.isDirectory(dir)) throw new IllegalArgumentException("폴더가 없습니다.");
        List<String> msgs = new ArrayList<>();
        for (MultipartFile f : files) {
            if (f.isEmpty()) continue;
            String name = Paths.get(f.getOriginalFilename() == null ? "file" : f.getOriginalFilename()).getFileName().toString();
            Path dst = dir.resolve(name);
            if (Files.exists(dst)) {
                if ("skip".equals(conflict)) { msgs.add("건너뜀: " + name); continue; }
                if (!"overwrite".equals(conflict)) dst = unique(dir, name);
            }
            try (var in = f.getInputStream()) { Files.copy(in, dst, StandardCopyOption.REPLACE_EXISTING); }
            msgs.add("올림: " + dst.getFileName());
        }
        return msgs;
    }

    /**
     * 문서 한 개를 자료방 폴더에 넣고 루트 기준 상대경로를 돌려준다.
     * 폴더가 없으면 만든다. 같은 이름이 있으면 "이름 (2).pdf" 로 피한다.
     */
    public String putDocument(String relFolder, MultipartFile file, String prefix) throws IOException {
        if (file == null || file.isEmpty()) throw new IllegalArgumentException("파일을 선택하세요.");
        Path dir = resolve(relFolder);
        Files.createDirectories(dir);
        String raw = file.getOriginalFilename() == null ? "문서" : file.getOriginalFilename();
        String name = Paths.get(raw).getFileName().toString();
        if (prefix != null && !prefix.isBlank() && !name.startsWith(prefix)) name = prefix + "_" + name;
        Path dst = dir.resolve(name);
        if (Files.exists(dst)) dst = unique(dir, name);
        try (var in = file.getInputStream()) { Files.copy(in, dst, StandardCopyOption.REPLACE_EXISTING); }
        return rel(dst);
    }

    /** 파일(디스크 · NAS)을 자료방 폴더에 복사하고 루트 기준 상대경로를 돌려준다 */
    public String putFile(String relFolder, Path src, String prefix) throws IOException {
        if (src == null || !Files.isRegularFile(src)) throw new IllegalArgumentException("파일이 없습니다: " + src);
        Path dir = resolve(relFolder);
        Files.createDirectories(dir);
        String name = src.getFileName().toString();
        if (prefix != null && !prefix.isBlank() && !name.startsWith(prefix)) name = prefix + "_" + name;
        Path dst = dir.resolve(name);
        if (Files.exists(dst)) dst = unique(dir, name);
        Files.copy(src, dst, StandardCopyOption.REPLACE_EXISTING);
        return rel(dst);
    }
    /**
     * 안건 폴더 — 지정돼 있으면 그대로, 없으면 설정의 기본 폴더 / 관리번호.
     * (올릴 때 폴더가 없으면 만든다 — {@link #putDocument})
     */
    public String dealFolder(Deal d) {
        String ad = d.getArchiveDir();
        if (ad != null && !ad.isBlank()) return ad.replace('\\', '/');
        return settings.fxDealFolder() + "/" + d.getDocNo();
    }

    /** 안건의 단계 자료 폴더 — 안건 폴더 아래 단계 폴더(예: 02_견적). 없으면 올릴 때 만든다 */
    public String dealStageFolder(Deal d, int stageNo) {
        String sub = Stages.get(d.getBizType(), stageNo).subfolder();
        String base = dealFolder(d);
        return (sub == null || sub.isBlank()) ? base : base + "/" + sub;
    }

    /** 내자 안건의 발주서 폴더 — 안건 폴더가 있으면 그곳, 없으면 설정의 내자 발주서 폴더 / 관리번호 */
    public String dmPoFolder(Deal d) {
        return (d.getArchiveDir() != null && !d.getArchiveDir().isBlank())
                ? d.getArchiveDir() : settings.dmPoFolder() + "/" + d.getDocNo();
    }

    /** 내자 견적서를 올릴 폴더 — 안건 폴더가 지정돼 있으면 그쪽 */
    public String dmQuoteFolder(Deal d) {
        return (d.getArchiveDir() != null && !d.getArchiveDir().isBlank())
                ? d.getArchiveDir() : settings.dmQuoteFolder() + "/" + d.getDocNo();
    }

    /** 폴더 안의 파일만 (폴더가 없으면 빈 목록) */
    public List<Entry> files(String relFolder) {
        Listing l = list(relFolder);
        return l.ok() ? l.entries().stream().filter(e -> !e.dir()).toList() : List.of();
    }

    /** 자료방 안에 실제로 있는 파일인가 */
    public boolean fileExists(String rel) {
        if (rel == null || rel.isBlank()) return false;
        try { return Files.isRegularFile(resolve(rel)); } catch (RuntimeException e) { return false; }
    }

    public Path mkdir(String rel, String name) throws IOException {
        check(name);
        Path p = resolve(rel).resolve(name);
        if (Files.exists(p)) throw new IllegalArgumentException("이미 같은 이름이 있습니다.");
        return Files.createDirectories(p);
    }

    public Path rename(String rel, String newName) throws IOException {
        check(newName);
        Path src = resolve(rel);
        Path dst = src.resolveSibling(newName);
        if (Files.exists(dst)) throw new IllegalArgumentException("이미 같은 이름이 있습니다.");
        return Files.move(src, dst);
    }

    public Path trash(String rel) throws IOException {
        Path src = resolve(rel);
        Path trash = root().resolve(TRASH);
        Files.createDirectories(trash);
        String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
        return Files.move(src, trash.resolve(stamp + "_" + src.getFileName()), StandardCopyOption.REPLACE_EXISTING);
    }

    // ---- 단계 ↔ 폴더 ----------------------------------------------------------
    public String stageFolder(Deal d, Integer stageNo) {
        Path root = root();
        if (root == null || !Files.isDirectory(root)) return "";
        String ad = d == null ? null : d.getArchiveDir();
        Path base = null;
        if (ad != null && !ad.isBlank()) {
            try { base = resolve(ad); } catch (RuntimeException ignore) {}
            if (base != null && !Files.isDirectory(base)) base = null;
        }
        if (stageNo == null) return base == null ? "" : rel(base);
        BizType biz = d == null ? BizType.FX : d.getBizType();
        Stages.Stage st = Stages.get(biz, stageNo);
        if (base != null) {
            try (Stream<Path> s = Files.list(base)) {
                Optional<Path> hit = s.filter(Files::isDirectory)
                        .filter(p -> p.getFileName().toString().equalsIgnoreCase(st.subfolder())).findFirst();
                if (hit.isPresent()) return rel(hit.get());
            } catch (IOException ignore) {}
            return rel(base);
        }
        return keywordFolder(st.keyword(), biz);
    }

    /** 자료방에서 키워드를 포함하는 폴더. 업무구분이 맞는 하위 폴더를 우선한다. */
    public String keywordFolder(String keyword, BizType biz) {
        if (keyword == null) return "";
        for (String top : topFolders()) {
            if (!top.contains(keyword)) continue;
            if (biz != null) {
                // 하위에 해당 구분 폴더가 있으면 그쪽으로
                for (ArchiveMap m : maps.findAllByOrderByPathAsc()) {
                    if (m.getPath().startsWith(top + "/") && biz.code().equals(m.getBizType())) {
                        Path p = null;
                        try { p = resolve(m.getPath()); } catch (RuntimeException ignore) {}
                        if (p != null && Files.isDirectory(p)) return m.getPath();
                    }
                }
            }
            return top;
        }
        return "";
    }
    public String keywordFolder(String keyword) { return keywordFolder(keyword, null); }

    // ---- 유틸 ------------------------------------------------------------------
    private static Path unique(Path dir, String name) {
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name, ext = dot > 0 ? name.substring(dot) : "";
        for (int i = 2; ; i++) {
            Path p = dir.resolve(base + " (" + i + ")" + ext);
            if (!Files.exists(p)) return p;
        }
    }
    private static void check(String name) {
        if (name == null || name.isBlank() || name.matches(".*[\\\\/:*?\"<>|].*") || name.startsWith("."))
            throw new IllegalArgumentException("이름에 \\ / : * ? \" < > | 는 쓸 수 없습니다.");
    }
    private static List<String> crumbs(String rel) {
        List<String> out = new ArrayList<>();
        if (rel == null || rel.isBlank()) return out;
        StringBuilder acc = new StringBuilder();
        for (String part : rel.split("/")) {
            if (part.isBlank()) continue;
            if (acc.length() > 0) acc.append('/');
            acc.append(part);
            out.add(acc.toString());
        }
        return out;
    }
    private static String mtime(Path p) {
        try {
            BasicFileAttributes a = Files.readAttributes(p, BasicFileAttributes.class);
            return LocalDateTime.ofInstant(a.lastModifiedTime().toInstant(), ZoneId.systemDefault()).format(TS);
        } catch (IOException e) { return ""; }
    }
    public static String size(long n) {
        if (n < 1024) return n + " B";
        if (n < 1024 * 1024) return (n / 1024) + " KB";
        if (n < 1024L * 1024 * 1024) return String.format("%.1f MB", n / 1048576.0);
        return String.format("%.1f GB", n / 1073741824.0);
    }
    public static String kind(String name) {
        String ext = name.contains(".") ? name.substring(name.lastIndexOf('.') + 1).toLowerCase() : "";
        return switch (ext) {
            case "xlsx", "xlsm", "xls" -> "Excel"; case "csv" -> "CSV";
            case "docx", "doc" -> "Word"; case "pptx", "ppt" -> "PowerPoint"; case "pdf" -> "PDF";
            case "hwp", "hwpx" -> "한글"; case "msg", "eml" -> "메일"; case "txt" -> "텍스트";
            case "png", "jpg", "jpeg", "gif", "bmp", "tif", "tiff" -> "이미지";
            case "zip", "7z", "rar", "alz" -> "압축"; case "dwg" -> "도면"; case "lnk" -> "바로가기";
            default -> "파일";
        };
    }
}
