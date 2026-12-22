package kr.co.dss.biz.service;

import kr.co.dss.biz.auth.UserContext;
import kr.co.dss.biz.domain.Quote;
import kr.co.dss.biz.domain.QuoteItem;
import kr.co.dss.biz.repo.Repos.QuoteRepo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 내자(케이블) 견적서 — 작성 · 채번 · 회사 양식(.xls) 저장.
 * 발행번호는 「DSS 2026-001」, 같은 건을 고쳐 다시 낼 때는 「DSS 2026-001R1」.
 */
@Service
public class QuoteService {
    private final QuoteRepo repo;
    private final SettingService settings;
    private final ArchiveService archive;
    private final CablePriceService prices;

    public QuoteService(QuoteRepo repo, SettingService settings, ArchiveService archive, CablePriceService prices) {
        this.repo = repo; this.settings = settings; this.archive = archive; this.prices = prices;
    }

    public List<Quote> all() { return repo.findAllActive(); }

    public Optional<Quote> get(Long id) { return repo.findById(id).filter(q -> q.getDeletedAt() == null); }

    public List<Quote> list(String status, String customer, String q) {
        String kw = q == null ? "" : q.trim().toLowerCase();
        return all().stream()
                .filter(x -> status == null || status.isBlank() || "전체".equals(status) || status.equals(x.getStatus()))
                .filter(x -> customer == null || customer.isBlank() || customer.equals(x.getCustomer()))
                .filter(x -> kw.isEmpty() || text(x).contains(kw))
                .toList();
    }

    private static String text(Quote q) {
        StringBuilder sb = new StringBuilder(String.join(" ", nz(q.getQuoteNo()), nz(q.getCustomer()),
                nz(q.getTitle()), nz(q.getNote())));
        for (QuoteItem i : q.getItems()) sb.append(' ').append(nz(i.getName())).append(' ').append(nz(i.getSpec()));
        return sb.toString().toLowerCase();
    }

    public List<String> customers() {
        return all().stream().map(Quote::getCustomer).filter(x -> x != null && !x.isBlank())
                .distinct().sorted().toList();
    }

    // ---------------------------------------------------------------- 채번
    private static final Pattern NO = Pattern.compile("^DSS\\s*(\\d{4})-(\\d{1,4})(?:R(\\d+))?$");

    /** 다음 발행번호 — 그 해 마지막 번호 + 1 (폴더에 있는 번호도 함께 본다) */
    public String suggestNo(LocalDate d) {
        int y = (d == null ? LocalDate.now() : d).getYear();
        int max = 0;
        for (Quote q : all()) max = Math.max(max, numberOf(q.getQuoteNo(), y));
        for (String name : folderNames(y)) max = Math.max(max, numberOf(name, y));
        return "DSS " + y + "-" + String.format("%03d", max + 1);
    }

    /** 「DSS 2026-103 …」 에서 103 을 뽑는다 (그 해가 아니면 0) */
    private static int numberOf(String s, int year) {
        if (s == null) return 0;
        Matcher m = NO.matcher(s.trim().split("\\s{2,}")[0].trim());
        if (!m.matches()) {                       // 폴더 이름처럼 뒤에 제목이 붙은 경우
            Matcher m2 = Pattern.compile("DSS\\s*(\\d{4})-(\\d{1,4})").matcher(s);
            if (!m2.find()) return 0;
            return Integer.parseInt(m2.group(1)) == year ? Integer.parseInt(m2.group(2)) : 0;
        }
        return Integer.parseInt(m.group(1)) == year ? Integer.parseInt(m.group(2)) : 0;
    }

    /** 개정 번호 — DSS 2026-004 → DSS 2026-004R1 → R2 */
    public String revisionNo(String base) {
        if (base == null || base.isBlank()) return suggestNo(LocalDate.now());
        String root = base.trim().replaceAll("R\\d+$", "");
        int max = 0;
        for (Quote q : all()) {
            String n = nz(q.getQuoteNo()).trim();
            if (!n.startsWith(root)) continue;
            Matcher m = Pattern.compile("R(\\d+)$").matcher(n);
            if (m.find()) max = Math.max(max, Integer.parseInt(m.group(1)));
        }
        for (String name : folderNames(LocalDate.now().getYear())) {
            Matcher m = Pattern.compile(Pattern.quote(root) + "R(\\d+)").matcher(name);
            if (m.find()) max = Math.max(max, Integer.parseInt(m.group(1)));
        }
        return root + "R" + (max + 1);
    }

    /** 견적서 폴더(연도)의 폴더 이름들 — 번호를 이어 붙이려고 본다 */
    private List<String> folderNames(int year) {
        Path dir = yearFolder(year, false);
        if (dir == null || !Files.isDirectory(dir)) return List.of();
        try (var st = Files.list(dir)) {
            return st.map(p -> p.getFileName().toString()).toList();
        } catch (IOException e) { return List.of(); }
    }

    // ---------------------------------------------------------------- 저장 폴더
    /** 견적서를 둘 연도 폴더 — 설정의 NAS 아래 「NN. YYYY 내자견적서」 (없으면 만든다) */
    public Path yearFolder(int year, boolean make) {
        String root = settings.dmQuoteNas();
        if (root == null || root.isBlank()) return null;
        Path base;
        try { base = Paths.get(root.replace('/', java.io.File.separatorChar)); }
        catch (Exception e) { return null; }
        if (!Files.isDirectory(base)) return null;
        try (var st = Files.list(base)) {
            var hit = st.filter(Files::isDirectory)
                    .filter(p -> p.getFileName().toString().trim()
                            .matches("(\\d+\\.\\s*)?" + year + "\\s*내자견적서"))
                    .findFirst();
            if (hit.isPresent()) return hit.get();
        } catch (IOException e) { return null; }
        if (!make) return null;
        Path made = base.resolve((year - 2005) + ". " + year + " 내자견적서");
        try { Files.createDirectories(made); } catch (IOException e) { return null; }
        return made;
    }

    public String folderText(LocalDate d) {
        Path p = yearFolder((d == null ? LocalDate.now() : d).getYear(), false);
        return p != null ? p.toString() : "자료방 / " + settings.dmQuoteFolder();
    }

    /** 견적서(.xls)를 연도 폴더 아래 「발행번호 공급처 품명」 폴더에 저장한다 */
    @Transactional
    public String saveFile(Long id, byte[] xls) throws IOException {
        Quote q = get(id).orElseThrow(() -> new IllegalArgumentException("없는 견적서입니다: " + id));
        String name = q.docName();
        Path year = yearFolder((q.getIssueDate() == null ? LocalDate.now() : q.getIssueDate()).getYear(), true);
        Path dir = year != null ? year.resolve(name)
                                : archive.resolve(settings.dmQuoteFolder() + "/" + name);
        Files.createDirectories(dir);
        Path file = freeName(dir, name);
        Files.write(file, xls);
        q.setFilePath(year != null ? file.toString() : archive.rel(file));
        touch(q);
        repo.save(q);
        return q.getFilePath();
    }

    /** 같은 이름이 있으면 「… -1.xls」 「… -2.xls」 (먼저 보낸 견적서를 덮지 않는다) */
    private static Path freeName(Path dir, String name) {
        Path p = dir.resolve(name + ".xls");
        if (!Files.exists(p)) return p;
        for (int i = 1; ; i++) {
            Path x = dir.resolve(name + " -" + i + ".xls");
            if (!Files.exists(x)) return x;
        }
    }

    /**
     * 저장해 둔 견적서 파일만 지운다 — 견적서 항목(내용)은 그대로 남는다.
     * 지운 파일은 그 폴더의 _휴지통 으로 옮기고, 다시 저장해도 파일을 만들지 않게 꺼 둔다.
     */
    @Transactional
    public String deleteFile(Long id) throws IOException {
        Quote q = get(id).orElseThrow(() -> new IllegalArgumentException("없는 견적서입니다: " + id));
        Path p = file(q);
        String name = q.fileName();
        q.setFilePath(null);
        q.setFileOff("Y");
        touch(q);
        repo.save(q);
        if (p == null || !Files.isRegularFile(p))
            return "파일 표시를 지웠습니다 (파일은 이미 없었습니다). 이제 저장해도 파일을 만들지 않습니다.";
        Path trash = p.getParent().resolve("_휴지통");
        Files.createDirectories(trash);
        String stamp = LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
        Files.move(p, trash.resolve(stamp + "_" + p.getFileName()), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        return "견적서 파일을 휴지통으로 옮겼습니다: " + name + " — 견적 내용은 그대로 남아 있고, 저장해도 파일을 만들지 않습니다.";
    }

    /** 파일을 다시 만들 수 있게 되돌린다 */
    @Transactional
    public void fileOn(Long id) {
        get(id).ifPresent(q -> { q.setFileOff("N"); touch(q); repo.save(q); });
    }

    public Path file(Quote q) {
        String p = q.getFilePath();
        if (p == null || p.isBlank()) return null;
        try {
            Path abs = Paths.get(p);
            if (abs.isAbsolute()) return abs;
        } catch (Exception ignore) { }
        try { return archive.resolve(p); } catch (RuntimeException e) { return null; }
    }

    // ---------------------------------------------------------------- 저장
    @Transactional
    public Quote save(Long id, Quote in, List<QuoteItem> items) {
        Quote q = id == null ? new Quote() : get(id).orElseThrow(() -> new IllegalArgumentException("없는 견적서입니다: " + id));
        if (t(in.getQuoteNo()) == null) throw new IllegalArgumentException("발행번호를 넣으세요.");
        String no = t(in.getQuoteNo());
        for (Quote x : all())
            if (no.equalsIgnoreCase(nz(x.getQuoteNo()).trim()) && !x.getId().equals(id))
                throw new IllegalArgumentException("같은 발행번호가 이미 있습니다: " + no);
        q.setQuoteNo(no);
        q.setIssueDate(in.getIssueDate() == null ? LocalDate.now() : in.getIssueDate());
        q.setCustomer(t(in.getCustomer()));
        q.setTitle(t(in.getTitle()));
        q.setValidTerm(t(in.getValidTerm()) == null ? "발행일로 부터 4주" : in.getValidTerm().trim());
        q.setDueTerm(t(in.getDueTerm()));
        q.setPayTerms(t(in.getPayTerms()) == null ? "납입 후 결제 조건" : in.getPayTerms().trim());
        q.setSpecialNote(t(in.getSpecialNote()));
        q.setStatus(t(in.getStatus()) == null ? "작성중" : in.getStatus().trim());
        q.setSentDate(in.getSentDate());
        q.setCableId(in.getCableId());
        q.setNote(t(in.getNote()));
        q.setFormType(Quote.SET.equals(in.getFormType()) ? Quote.SET : Quote.NORMAL);
        if (in.getFileOff() != null) q.setFileOff("Y".equals(in.getFileOff()) ? "Y" : "N");
        q.setSetTitle(t(in.getSetTitle()));
        q.setSetCount(in.getSetCount());
        if (id == null) { q.setCreatedAt(LocalDateTime.now()); q.setCreatedBy(UserContext.id()); }
        touch(q);
        Quote saved = repo.save(q);

        saved.getItems().clear();
        int seq = 0;
        for (QuoteItem x : items) {
            if (x == null) continue;
            boolean empty = t(x.getName()) == null && t(x.getSpec()) == null
                    && x.getQtyNum() == null && x.getUnitPrice() == null && t(x.getPriceText()) == null;
            if (empty) continue;
            QuoteItem it = new QuoteItem();
            it.setQuote(saved);
            it.setSeq(seq++);
            it.setKind(t(x.getKind()) == null ? QuoteItem.ITEM : x.getKind());
            it.setNoText(t(x.getNoText()));
            it.setName(lines(x.getName()));            // 품명은 여러 줄로 적을 수 있다
            it.setSpec(t(x.getSpec()));
            it.setLenM(x.getLenM());
            it.setQtyNum(x.getQtyNum());
            it.setQtyUnit(t(x.getQtyUnit()));
            it.setUnitPrice(x.getUnitPrice());
            it.setPriceText(t(x.getPriceText()));
            it.setTargetAmount(x.getTargetAmount());
            it.setFixed(x.getFixed());                 // [고정] 체크한 줄은 금액 맞추기에서 건드리지 않는다
            BigDecimal a = x.getAmount();
            if (a == null && x.getQtyNum() != null && x.getUnitPrice() != null)
                a = x.getQtyNum().multiply(x.getUnitPrice()).setScale(0, java.math.RoundingMode.HALF_UP);
            it.setAmount(a);
            saved.getItems().add(it);
        }
        if (saved.isSetForm()) distribute(saved);        // 세트 목표 금액 → 하위 단가 배분
        return repo.save(saved);
    }

    /**
     * 세트 블록의 <b>목표 금액</b>(1세트 기준)을 그 블록 하위 품목 단가로 나눠 적는다.
     * <ol>
     *   <li><b>같은 규격 · 같은 길이</b>인 케이블은 한 무리로 묶어 <b>단가를 똑같이</b> 맞춘다</li>
     *   <li>원가(케이블 단가표 단가)에 <b>같은 인상률</b>을 곱해 나눈다 (원가 x 목표금액 / 원가합) —
     *       길이가 다른 케이블끼리도 원가 대비 인상률이 비슷하게 유지된다</li>
     *   <li>1,000원 단위로 내림한 뒤, 남는 돈은 <b>인상률이 가장 모자란 무리</b>부터 1,000원씩 올려
     *       합계를 목표 금액과 맞춘다</li>
     * </ol>
     * 단가표에 없는 품목은 지금 적혀 있는 단가를 원가로 쓰고, 그것도 없으면 똑같이 나눈다.
     * 「제외」 처럼 글자를 적은 줄과 <b>고정</b> 에 체크한 줄은 건드리지 않는다.
     */
    @Transactional
    public int distribute(Quote q) {
        final BigDecimal STEP = new BigDecimal("1000");
        int changed = 0;
        for (QuoteItem head : q.setHeads()) {
            BigDecimal target = head.getTargetAmount();
            if (target == null || target.signum() <= 0) continue;
            List<QuoteItem> rows = q.blockItems(head).stream()
                    .filter(i -> i.getPriceText() == null || i.getPriceText().isBlank())   // 글자로 적은 줄은 뺀다
                    .filter(i -> !Boolean.TRUE.equals(i.getFixed()))                       // 고정 줄은 그대로
                    .toList();
            if (rows.isEmpty()) continue;

            // 고정 줄 금액은 목표에서 뺀다
            BigDecimal fixedSum = BigDecimal.ZERO;
            for (QuoteItem i : q.blockItems(head))
                if (Boolean.TRUE.equals(i.getFixed()) && i.getUnitPrice() != null) fixedSum = fixedSum.add(i.getUnitPrice());
            BigDecimal pool = target.subtract(fixedSum);
            if (pool.signum() <= 0) continue;

            // 같은 규격 · 같은 길이끼리 묶는다
            LinkedHashMap<String, List<QuoteItem>> map = new LinkedHashMap<>();
            for (QuoteItem i : rows) map.computeIfAbsent(sameKey(i), k -> new ArrayList<>()).add(i);
            List<List<QuoteItem>> gs = new ArrayList<>(map.values());

            int n = gs.size();
            BigDecimal[] cost = new BigDecimal[n], ideal = new BigDecimal[n], unit = new BigDecimal[n];
            int[] cnt = new int[n];
            BigDecimal costSum = BigDecimal.ZERO;
            for (int j = 0; j < n; j++) {
                cost[j] = cost(gs.get(j));
                cnt[j] = gs.get(j).size();
                costSum = costSum.add(cost[j].multiply(BigDecimal.valueOf(cnt[j])));
            }
            if (costSum.signum() <= 0) continue;

            // 원가 x 인상률 → 1,000원 단위로 내림
            BigDecimal given = BigDecimal.ZERO;
            for (int j = 0; j < n; j++) {
                ideal[j] = cost[j].multiply(pool).divide(costSum, 6, RoundingMode.HALF_UP);
                unit[j] = ideal[j].divide(STEP, 0, RoundingMode.FLOOR).multiply(STEP);
                if (unit[j].signum() < 0) unit[j] = BigDecimal.ZERO;
                given = given.add(unit[j].multiply(BigDecimal.valueOf(cnt[j])));
            }

            // 남는 돈은 「인상률이 가장 모자란 무리」 부터 1,000원씩
            BigDecimal rest = pool.subtract(given);
            for (boolean moved = true; moved && rest.compareTo(STEP) >= 0; ) {
                moved = false;
                int best = -1;
                BigDecimal bestGap = null;
                for (int j = 0; j < n; j++) {
                    BigDecimal need = STEP.multiply(BigDecimal.valueOf(cnt[j]));
                    if (need.compareTo(rest) > 0) continue;
                    BigDecimal gap = ideal[j].subtract(unit[j])
                            .divide(cost[j].max(BigDecimal.ONE), 6, RoundingMode.HALF_UP);   // 비율로 본 모자람
                    if (best < 0 || gap.compareTo(bestGap) > 0) { best = j; bestGap = gap; }
                }
                if (best >= 0) {
                    unit[best] = unit[best].add(STEP);
                    rest = rest.subtract(STEP.multiply(BigDecimal.valueOf(cnt[best])));
                    moved = true;
                }
            }
            // 1,000원으로 딱 떨어지지 않는 잔돈은 줄 수가 가장 적은 무리에서 맞춘다
            if (rest.signum() != 0) {
                int j = 0;
                for (int x = 1; x < n; x++) if (cnt[x] < cnt[j]) j = x;
                unit[j] = unit[j].add(rest.divide(BigDecimal.valueOf(cnt[j]), 0, RoundingMode.HALF_UP));
                if (unit[j].signum() < 0) unit[j] = BigDecimal.ZERO;
            }

            for (int j = 0; j < n; j++)
                for (QuoteItem i : gs.get(j)) {
                    i.setUnitPrice(unit[j]);
                    i.setAmount(unit[j]);
                    changed++;
                }
        }
        return changed;
    }

    /** 견적서 결재 승인 · 취소 — 결재 권한이 있어야 한다 (국내 발주서와 같은 방식) */
    @Transactional
    public String approve(Long id, boolean on, ApproverService approvers) {
        Quote q = get(id).orElseThrow(() -> new IllegalArgumentException("없는 견적서입니다: " + id));
        if (!approvers.canQuoteNow())
            throw new IllegalStateException("견적서 결재 권한이 없습니다 — [결재 권한] 화면에서 권한을 받으세요.");
        if (on) {
            q.setApprovedAt(LocalDateTime.now());
            q.setApprovedBy(UserContext.id());
        } else {
            q.setApprovedAt(null);
            q.setApprovedBy(null);
        }
        repo.save(q);
        return on ? "결재했습니다 — " + q.approvedText() : "결재를 취소했습니다.";
    }

    /** 같은 품목으로 볼 열쇠 — 규격(없으면 품명) + 길이 */
    private static String sameKey(QuoteItem i) {
        String s = i.getSpec() != null && !i.getSpec().isBlank() ? i.getSpec() : i.getName();
        String base = s == null ? "" : s.replaceAll("\\s+", "").toLowerCase();
        return base + "|" + (i.getLenM() == null ? "" : i.getLenM().stripTrailingZeros().toPlainString());
    }

    /** 그 무리의 원가 — 케이블 단가표 단가 > 지금 적힌 단가 > 1 */
    private BigDecimal cost(List<QuoteItem> group) {
        for (QuoteItem i : group) {
            BigDecimal p = prices.price(i.getName(), i.getLenM());
            if (p == null && i.getSpec() != null) p = prices.price(drawingOf(i.getSpec()), i.getLenM());
            if (p != null && p.signum() > 0) return p;
        }
        for (QuoteItem i : group)
            if (i.getUnitPrice() != null && i.getUnitPrice().signum() > 0) return i.getUnitPrice();
        return BigDecimal.ONE;
    }

    /** 규격 「KR16840YA601(10M)」 에서 도면번호만 뽑는다 */
    private static String drawingOf(String spec) {
        if (spec == null) return null;
        int i = spec.indexOf('(');
        return (i > 0 ? spec.substring(0, i) : spec).trim();
    }

    /** 개정본 만들기 — 내용을 그대로 복사하고 번호만 R1 · R2 로 */
    @Transactional
    public Quote revise(Long id) {
        Quote o = get(id).orElseThrow(() -> new IllegalArgumentException("없는 견적서입니다: " + id));
        Quote q = new Quote();
        q.setQuoteNo(revisionNo(o.getQuoteNo()));
        q.setIssueDate(LocalDate.now());
        q.setCustomer(o.getCustomer()); q.setTitle(o.getTitle());
        q.setValidTerm(o.getValidTerm()); q.setDueTerm(o.getDueTerm()); q.setPayTerms(o.getPayTerms());
        q.setSpecialNote(o.getSpecialNote()); q.setCableId(o.getCableId()); q.setNote(o.getNote());
        q.setFormType(o.getFormType()); q.setSetTitle(o.getSetTitle()); q.setSetCount(o.getSetCount());
        q.setStatus("작성중");
        q.setCreatedAt(LocalDateTime.now()); q.setCreatedBy(UserContext.id());
        touch(q);
        Quote saved = repo.save(q);
        int seq = 0;
        for (QuoteItem x : o.getItems()) {
            QuoteItem it = new QuoteItem();
            it.setQuote(saved); it.setSeq(seq++); it.setKind(x.getKind()); it.setNoText(x.getNoText());
            it.setName(x.getName()); it.setSpec(x.getSpec()); it.setLenM(x.getLenM());
            it.setQtyNum(x.getQtyNum()); it.setQtyUnit(x.getQtyUnit());
            it.setUnitPrice(x.getUnitPrice()); it.setAmount(x.getAmount()); it.setPriceText(x.getPriceText());
            it.setTargetAmount(x.getTargetAmount());
            saved.getItems().add(it);
        }
        return repo.save(saved);
    }

    @Transactional
    public void delete(Long id) {
        get(id).ifPresent(q -> { q.setDeletedAt(LocalDateTime.now()); touch(q); repo.save(q); });
    }

    private void touch(Quote q) { q.setUpdatedAt(LocalDateTime.now()); q.setUpdatedBy(UserContext.id()); }

    private static String nz(String s) { return s == null ? "" : s; }
    private static String t(String s) { return s == null || s.isBlank() ? null : s.replaceAll("\\s+", " ").trim(); }

    /** 여러 줄 글(품명 등) — 줄 바꿈은 그대로 두고 윈도 줄 바꿈만 가지런히 한다 */
    private static String lines(String s) {
        if (s == null || s.isBlank()) return null;
        return s.replace("\r\n", "\n").replace("\r", "\n").trim();
    }
}
