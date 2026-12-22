package kr.co.dss.biz.service;

import kr.co.dss.biz.domain.Deal;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * NAS 내자견적서 폴더에서 안건에 맞는 견적서를 찾는다.
 * 폴더 구조 : 「4. DSS 내자견적서 (활용)」 / 「NN. YYYY 내자견적서」 / 「DSS 2026-001 고객사 모델 L/N S/N 설명」 / 파일들
 * 찾는 순서 : 견적번호 → S/N → L/N → 모델(+고객사). 한 건으로 좁혀질 때만 자동으로 붙인다.
 */
@Service
public class QuoteFinder {
    private final SettingService settings;

    public QuoteFinder(SettingService settings) { this.settings = settings; }

    /**
     * @param file       안건에 붙일 파일 (도장 찍은 有印 PDF 우선)
     * @param amountFile 금액을 읽을 파일 (엑셀 우선 — 스캔한 PDF 는 글자가 없어 금액을 못 읽는다)
     * @param how        무엇으로 찾았는지 (화면 안내용)
     */
    public record Found(Path file, Path amountFile, String folder, String how, List<String> others) {}

    public Path nasRoot() {
        String r = settings.dmQuoteNas();
        if (r == null || r.isBlank()) return null;
        try {
            Path p = Paths.get(r.replace('/', java.io.File.separatorChar));
            return Files.isDirectory(p) ? p : null;
        } catch (Exception e) { return null; }
    }

    /**
     * 안건 값(견적번호 · S/N · L/N · 모델)으로 견적서 폴더를 찾는다.
     * @return 한 건으로 좁혀지면 그 견적서, 아니면 null (여러 건이면 others 에 폴더 이름을 담아 돌려준다)
     */
    public Found find(Deal d) {
        Path root = nasRoot();
        if (root == null) return null;
        List<Path> folders = quoteFolders(root, year(d));
        if (folders.isEmpty()) return null;

        String qno = norm(d.getQuoteNo()), sn = norm(d.getSerialNo()), ln = norm(d.getLotNo()), model = norm(d.getModel());
        List<Path> hit;
        String how;
        if (!qno.isBlank() && !(hit = folders.stream().filter(p -> norm(p.getFileName().toString()).startsWith(qno)).toList()).isEmpty())
            how = "견적번호 " + d.getQuoteNo();
        else if (!sn.isBlank() && sn.length() >= 4
                && !(hit = folders.stream().filter(p -> norm(p.getFileName().toString()).contains(sn)).toList()).isEmpty())
            how = "S/N " + d.getSerialNo();
        else if (!ln.isBlank() && ln.length() >= 4
                && !(hit = folders.stream().filter(p -> norm(p.getFileName().toString()).contains(ln)).toList()).isEmpty())
            how = "L/N " + d.getLotNo();
        else if (!model.isBlank() && model.length() >= 4
                && !(hit = folders.stream().filter(p -> norm(p.getFileName().toString()).contains(model)).toList()).isEmpty())
            how = "모델 " + d.getModel();
        else return null;

        if (hit.size() > 1) {
            // 고객사 이름으로 한 번 더 좁혀 본다
            String cust = norm(d.customerName());
            List<Path> narrow = cust.isBlank() ? List.of()
                    : hit.stream().filter(p -> norm(p.getFileName().toString()).contains(cust)).toList();
            if (narrow.size() == 1) { hit = narrow; how += " · 고객사"; }
            else return new Found(null, null, null, how,
                    hit.stream().map(p -> p.getFileName().toString()).sorted().limit(10).toList());
        }
        Path file = pickFile(hit.get(0));
        if (file == null) return null;
        return new Found(file, pickAmountFile(hit.get(0), file), hit.get(0).getFileName().toString(), how, List.of());
    }

    /** 견적서 폴더 안에서 붙일 파일 — 도장 찍은 有印 PDF → 그 밖의 PDF → 엑셀 순 */
    private static Path pickFile(Path folder) {
        List<Path> files;
        try (Stream<Path> s = Files.list(folder)) {
            files = s.filter(Files::isRegularFile).toList();
        } catch (IOException e) { return null; }
        if (files.isEmpty()) return null;
        Comparator<Path> rank = Comparator.comparingInt(p -> {
            String n = p.getFileName().toString().toLowerCase();
            if (n.endsWith(".pdf") && (n.contains("有印") || n.contains("유인"))) return 0;
            if (n.endsWith(".pdf")) return 1;
            if (n.endsWith(".xlsx") || n.endsWith(".xls")) return 2;
            return 3;
        });
        return files.stream().min(rank.thenComparing(p -> p.getFileName().toString())).orElse(null);
    }

    /** 금액을 읽을 파일 — 같은 폴더의 엑셀이 있으면 그것, 없으면 붙인 파일 그대로 */
    private static Path pickAmountFile(Path folder, Path attached) {
        try (Stream<Path> s = Files.list(folder)) {
            return s.filter(Files::isRegularFile)
                    .filter(p -> { String n = p.getFileName().toString().toLowerCase(); return n.endsWith(".xls") || n.endsWith(".xlsx"); })
                    .min(Comparator.comparing(p -> p.getFileName().toString()))
                    .orElse(attached);
        } catch (IOException e) { return attached; }
    }

    /** 연도 폴더들의 견적서 폴더 목록 — 안건 연도를 먼저 보고, 없으면 최근 연도부터 */
    private List<Path> quoteFolders(Path root, int year) {
        List<Path> years = new ArrayList<>();
        try (Stream<Path> s = Files.list(root)) {
            years = s.filter(Files::isDirectory).toList();
        } catch (IOException ignore) {}
        List<Path> ordered = new ArrayList<>(years.stream()
                .sorted(Comparator.comparing((Path p) -> yearOf(p.getFileName().toString())).reversed()).toList());
        ordered.sort(Comparator.comparingInt(p -> yearOf(p.getFileName().toString()) == year ? 0 : 1));
        List<Path> out = new ArrayList<>();
        for (Path y : ordered.stream().limit(3).toList()) {                 // 안건 연도 + 최근 2개 연도까지만 본다
            try (Stream<Path> s = Files.list(y)) { out.addAll(s.filter(Files::isDirectory).toList()); }
            catch (IOException ignore) {}
        }
        return out;
    }

    private static int yearOf(String folderName) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(20\\d{2})").matcher(folderName);
        return m.find() ? Integer.parseInt(m.group(1)) : 0;
    }

    private static int year(Deal d) {
        LocalDate x = d.getQuoteDate() != null ? d.getQuoteDate()
                : (d.getPoDate() != null ? d.getPoDate() : (d.getNeedDate() != null ? d.getNeedDate() : LocalDate.now()));
        return x.getYear();
    }

    /** 띄어쓰기 · 대소문자 · ㈜ 를 무시하고 견준다 ("DSS2026-074" 와 "DSS 2026-074" 를 같게) */
    private static String norm(String s) {
        return s == null ? "" : s.replaceAll("[\\s㈜()]", "").replace("(주)", "").toLowerCase();
    }
}
