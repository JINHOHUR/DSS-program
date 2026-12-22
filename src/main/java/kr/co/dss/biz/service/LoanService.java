package kr.co.dss.biz.service;

import kr.co.dss.biz.auth.UserContext;
import kr.co.dss.biz.domain.Loan;
import kr.co.dss.biz.repo.Repos.LoanRepo;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 인수품 대여 관리 — NAS 「인수품 목록 및 회수 현황_YYYY.xls」 를 그대로 옮겨 관리한다.
 * 회수예정일 칸은 "10월말", "4/15대여(대여기간:3개월)" 처럼 자유롭게 적혀 있어
 * 원문(dueText)을 남기고 알림용 날짜(dueDate)를 뽑아 둔다.
 */
@Service
public class LoanService {
    private final LoanRepo repo;
    private final kr.co.dss.biz.repo.Repos.LoanExtRepo extRepo;
    private final SettingService settings;
    private final ApproverService approvers;

    public LoanService(LoanRepo repo, kr.co.dss.biz.repo.Repos.LoanExtRepo extRepo, SettingService settings,
                       ApproverService approvers) {
        this.repo = repo; this.extRepo = extRepo; this.settings = settings; this.approvers = approvers;
    }

    /** 지금 로그인한 사람이 [회수 완료] 를 누를 수 있는가 */
    public boolean canReturn() { return approvers.canLoanNow(); }

    /** 엑셀 칸 순서 (제목줄 찾기 · 내보내기 공통) */
    public static final List<String> COLS = List.of("인수번호", "", "대여일", "고객처", "제품", "型式", "L/N", "S/N",
            "회수예정일", "담당자", "회수완료", "비고");

    // ---------------------------------------------------------------- 조회
    public List<Loan> all() { return repo.findAllActive(); }

    public Optional<Loan> get(Long id) { return repo.findById(id).filter(l -> l.getDeletedAt() == null); }

    public int lead() { return settings.loanLead(); }

    /** 미회수 · 회수예정일이 lead 일 이내(지난 건 포함) — 알림 대상 */
    public List<Loan> alerts() {
        int lead = lead();
        return all().stream()
                .filter(l -> !l.isReturned() && l.getDueDate() != null)
                .filter(l -> Dates.dday(l.getDueDate()) <= lead)
                .sorted(Comparator.comparing(Loan::getDueDate))
                .toList();
    }

    /** 메뉴 배지용 — [지연, 임박] 건수 */
    public int[] alertCounts() {
        int late = 0, soon = 0;
        for (Loan l : alerts()) {
            if (Dates.dday(l.getDueDate()) < 0) late++; else soon++;
        }
        return new int[]{late, soon};
    }

    /** 회수예정일을 넣지 않아 알림을 띄울 수 없는 미회수 건 */
    public List<Loan> noDue() {
        return all().stream().filter(l -> !l.isReturned() && l.getDueDate() == null).toList();
    }

    /**
     * 목록 — state 는 전체 · 대여중 · 회수 임박 · 회수 지연 · 회수완료 · 예정일 미정
     */
    public List<Loan> list(String state, String customer, String q) {
        int lead = lead();
        String kw = q == null ? "" : q.trim().toLowerCase();
        return all().stream()
                .filter(l -> state == null || state.isBlank() || "전체".equals(state) || state.equals(l.state(lead))
                        || ("미회수".equals(state) && !l.isReturned()))
                .filter(l -> customer == null || customer.isBlank() || customer.equals(l.getCustomer()))
                .filter(l -> kw.isEmpty() || text(l).contains(kw))
                .sorted(Comparator
                        .comparing((Loan l) -> l.isReturned() ? 1 : 0)                 // 미회수 먼저
                        .thenComparing(l -> l.getDueDate() == null ? LocalDate.MAX : l.getDueDate())
                        .thenComparing(l -> l.getId() == null ? 0L : l.getId()))
                .toList();
    }

    private static String text(Loan l) {
        return String.join(" ", nz(l.noText()), nz(l.getCustomer()), nz(l.getProduct()), nz(l.getModel()),
                nz(l.getLotNo()), nz(l.getSerialNo()), nz(l.getOwner()), nz(l.getDueText()), nz(l.getNote()))
                .toLowerCase();
    }

    public List<String> customers() {
        return all().stream().map(Loan::getCustomer).filter(x -> x != null && !x.isBlank())
                .distinct().sorted().toList();
    }

    public static final List<String> STATES = List.of("미회수", "회수 임박", "회수 지연", "대여중", "예정일 미정", "회수완료", "전체");

    // ---------------------------------------------------------------- 저장
    @Transactional
    public Loan save(Long id, Loan in) {
        Loan l = id == null ? new Loan() : get(id).orElseThrow(() -> new IllegalArgumentException("없는 인수품입니다: " + id));
        if (t(in.getCustomer()) == null) throw new IllegalArgumentException("고객처를 넣으세요.");
        if (t(in.getModel()) == null && t(in.getProduct()) == null) throw new IllegalArgumentException("제품 또는 型式을 넣으세요.");
        l.setReceiptNo(t(in.getReceiptNo()) == null ? "DSS" : t(in.getReceiptNo()));
        l.setLoanNo(t(in.getLoanNo()));
        l.setLoanDate(in.getLoanDate());
        l.setCustomer(t(in.getCustomer())); l.setProduct(t(in.getProduct())); l.setModel(t(in.getModel()));
        l.setLotNo(t(in.getLotNo())); l.setSerialNo(t(in.getSerialNo()));
        if (in.getDueText() != null) l.setDueText(t(in.getDueText()));   // 화면에는 없는 칸 — 보내온 값만 반영
        // 날짜 칸이 비어 있으면 비고(예: "10/16~12/16(대여기간:2개월)")에서 날짜를 뽑아 본다
        l.setDueDate(in.getDueDate() != null ? in.getDueDate()
                : parseDue(in.getNote() != null && !in.getNote().isBlank() ? in.getNote() : in.getDueText(),
                           in.getLoanDate()));
        l.setOwner(t(in.getOwner()));
        l.setNote(t(in.getNote()));
        // 회수 완료는 권한이 있는 사람만 바꾼다 (목록의 [회수 완료] 단추와 같은 규칙).
        // 권한이 없으면 지금 값을 그대로 두고, 나머지 내용만 저장한다 (화면에서도 칸이 잠겨 있다).
        boolean back = approvers.canLoanNow() ? in.isReturned() : (id != null && l.isReturned());
        l.setReturned(back ? "Y" : "N");
        if (!back) l.setReturnDate(null);
        else if (approvers.canLoanNow())
            l.setReturnDate(in.getReturnDate() != null ? in.getReturnDate() : LocalDate.now());
        if (id == null) { l.setCreatedAt(LocalDateTime.now()); l.setCreatedBy(UserContext.id()); }
        touch(l);
        return repo.save(l);
    }

    /** 회수 처리 · 되돌리기 (목록에서 바로) */
    @Transactional
    public String markReturned(Long id, boolean on, LocalDate when) {
        if (!approvers.canLoanNow())
            throw new IllegalStateException("인수품 회수 확인 권한이 없습니다 — [결재 권한] 화면에서 권한을 받으세요.");
        Loan l = get(id).orElseThrow(() -> new IllegalArgumentException("없는 인수품입니다: " + id));
        l.setReturned(on ? "Y" : "N");
        l.setReturnDate(on ? (when == null ? LocalDate.now() : when) : null);
        touch(l);
        repo.save(l);
        return on ? "회수 완료로 바꿨습니다 — " + l.getCustomer() + " " + nz(l.getModel()) + " (" + l.getReturnDate() + ")"
                  : "회수 완료를 되돌렸습니다 — " + l.getCustomer() + " " + nz(l.getModel());
    }

    @Transactional
    public void delete(Long id) {
        get(id).ifPresent(l -> { l.setDeletedAt(LocalDateTime.now()); touch(l); repo.save(l); });
    }

    private void touch(Loan l) { l.setUpdatedAt(LocalDateTime.now()); l.setUpdatedBy(UserContext.id()); }

    /**
     * 목록에서 회수예정일(날짜)과 비고를 바로 저장한다 — 건을 열지 않고 고칠 수 있다.
     * note 가 null 이면 비고는 건드리지 않는다.
     */
    @Transactional
    public String setDue(Long id, LocalDate due, String note) {
        Loan l = get(id).orElseThrow(() -> new IllegalArgumentException("없는 인수품입니다: " + id));
        boolean dueChanged = !Objects.equals(l.getDueDate(), due);
        boolean noteChanged = note != null && !Objects.equals(nz(l.getNote()), note.trim());
        l.setDueDate(due);
        if (note != null) l.setNote(t(note));
        touch(l);
        repo.save(l);

        String who = l.getCustomer() + (l.getModel() == null ? "" : " " + l.getModel());
        if (!dueChanged && !noteChanged) return "바뀐 내용이 없습니다 — " + who;
        StringBuilder sb = new StringBuilder("저장했습니다 — ").append(who);
        if (due == null) sb.append(" · 회수예정일 없음 (알림 안 뜸)");
        else {
            int n = Dates.dday(due);
            sb.append(" · 회수예정일 ").append(due).append(" (").append(Dates.ddayText(n))
              .append(n <= lead() ? ", 알림 대상" : "").append(")");
        }
        if (noteChanged) sb.append(" · 비고 저장");
        return sb.toString();
    }

    // ---------------------------------------------------------------- 대여기간 연장
    public List<kr.co.dss.biz.domain.LoanExt> exts(Long loanId) {
        return extRepo.findByLoanIdOrderByExtDueAscIdAsc(loanId);
    }

    /** 연장 횟수 — 목록에 「연장 N회」 로 보여 준다 */
    public Map<Long, Long> extCounts() {
        Map<Long, Long> m = new HashMap<>();
        for (kr.co.dss.biz.domain.LoanExt e : extRepo.findAll()) m.merge(e.getLoanId(), 1L, Long::sum);
        return m;
    }

    /**
     * 대여기간 연장 — 연장 대여일과 연장 회수예정일을 한 줄 남기고,
     * 인수품의 회수예정일(알림 기준)을 가장 나중 연장 회수예정일로 맞춘다.
     */
    @Transactional
    public String addExt(Long loanId, LocalDate extDate, LocalDate extDue, String memo) {
        Loan l = get(loanId).orElseThrow(() -> new IllegalArgumentException("없는 인수품입니다: " + loanId));
        if (extDue == null) throw new IllegalArgumentException("연장 회수예정일을 넣으세요.");
        if (extDate != null && extDue.isBefore(extDate))
            throw new IllegalArgumentException("연장 회수예정일이 연장 대여일보다 앞섭니다 — 날짜를 확인하세요.");
        if (l.getOrigDue() == null && l.getDueDate() != null) l.setOrigDue(l.getDueDate());   // 최초 회수예정일 보관

        kr.co.dss.biz.domain.LoanExt e = new kr.co.dss.biz.domain.LoanExt();
        e.setLoanId(loanId);
        e.setExtDate(extDate == null ? (l.getDueDate() != null ? l.getDueDate() : LocalDate.now()) : extDate);
        e.setExtDue(extDue);
        e.setMemo(t(memo));
        e.setCreatedAt(LocalDateTime.now());
        e.setCreatedBy(UserContext.id());
        extRepo.save(e);

        syncDue(l);
        int n = Dates.dday(l.getDueDate());
        return "대여기간을 연장했습니다 — " + l.getCustomer() + " · " + e.getExtDate() + " ~ " + extDue
                + " (회수예정일 " + l.getDueDate() + ", " + Dates.ddayText(n) + ")";
    }

    @Transactional
    public String deleteExt(Long extId) {
        kr.co.dss.biz.domain.LoanExt e = extRepo.findById(extId)
                .orElseThrow(() -> new IllegalArgumentException("없는 연장입니다: " + extId));
        Loan l = get(e.getLoanId()).orElseThrow(() -> new IllegalArgumentException("품목이 지워졌습니다."));
        extRepo.delete(e);
        syncDue(l);
        return "연장 한 줄을 지웠습니다 — 회수예정일 "
                + (l.getDueDate() == null ? "없음" : l.getDueDate().toString());
    }

    /** 회수예정일 = 가장 나중 연장의 회수예정일, 연장이 없으면 최초 회수예정일 */
    private void syncDue(Loan l) {
        List<kr.co.dss.biz.domain.LoanExt> list = exts(l.getId());
        LocalDate due = list.isEmpty() ? l.getOrigDue() : list.get(list.size() - 1).getExtDue();
        if (list.isEmpty()) l.setOrigDue(null);
        l.setDueDate(due);
        touch(l);
        repo.save(l);
    }

    // ---------------------------------------------------------------- 인수증 첨부
    public record FileInfo(String name, long size, String mtime) {
        public String sizeText() {
            if (size < 1024) return size + " B";
            if (size < 1024 * 1024) return (size / 1024) + " KB";
            return String.format("%.1f MB", size / 1048576.0);
        }
    }

    /** 건별 첨부 폴더 — <설정 폴더>/<대여 연도>/<id>_<고객처> */
    public Path dir(Loan l) {
        String base = settings.loanFileDir();
        if (base == null || base.isBlank()) return null;
        int year = (l.getLoanDate() != null ? l.getLoanDate() : LocalDate.now()).getYear();
        String name = l.getId() + "_" + safe(nz(l.getCustomer()));
        return Paths.get(base).resolve(String.valueOf(year)).resolve(name);
    }

    public String dirText(Loan l) {
        Path p = dir(l);
        return p == null ? "" : p.toString();
    }

    public List<FileInfo> files(Loan l) {
        Path d = dir(l);
        if (d == null || !Files.isDirectory(d)) return List.of();
        try (var st = Files.list(d)) {
            return st.filter(Files::isRegularFile)
                    .sorted(Comparator.comparing(p -> p.getFileName().toString(), String.CASE_INSENSITIVE_ORDER))
                    .map(p -> {
                        long sz = 0; String mt = "";
                        try {
                            sz = Files.size(p);
                            mt = java.time.LocalDateTime.ofInstant(Files.getLastModifiedTime(p).toInstant(),
                                    java.time.ZoneId.systemDefault())
                                    .format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"));
                        } catch (IOException ignore) {}
                        return new FileInfo(p.getFileName().toString(), sz, mt);
                    }).toList();
        } catch (IOException e) { return List.of(); }
    }

    /** 인수증 파일을 건별 폴더에 넣는다. 같은 이름이 있으면 "이름 (2).pdf" 로 피한다 */
    @Transactional
    public int attach(Long id, org.springframework.web.multipart.MultipartFile[] in) throws IOException {
        Loan l = get(id).orElseThrow(() -> new IllegalArgumentException("없는 인수품입니다: " + id));
        Path d = dir(l);
        if (d == null) throw new IllegalStateException("첨부를 저장할 폴더가 없습니다 — [설정] 의 자료방 폴더나 인수증 폴더를 지정하세요.");
        Files.createDirectories(d);
        int n = 0;
        for (org.springframework.web.multipart.MultipartFile f : in) {
            if (f == null || f.isEmpty()) continue;
            String raw = f.getOriginalFilename() == null ? "인수증" : f.getOriginalFilename();
            String name = safe(Paths.get(raw).getFileName().toString());
            Path dst = d.resolve(name);
            if (Files.exists(dst)) dst = unique(d, name);
            try (var s = f.getInputStream()) { Files.copy(s, dst, java.nio.file.StandardCopyOption.REPLACE_EXISTING); }
            if (l.getReceiptFile() == null || l.getReceiptFile().isBlank()) l.setReceiptFile(dst.getFileName().toString());
            n++;
        }
        if (n > 0) { touch(l); repo.save(l); }
        return n;
    }

    /** 건별 폴더 안의 파일 — 폴더 밖 이름은 막는다 (다운로드용) */
    public Path file(Loan l, String name) {
        Path d = dir(l);
        if (d == null || name == null || name.isBlank()) return null;
        Path p = d.resolve(name).normalize();
        if (!p.startsWith(d.normalize()) || !Files.isRegularFile(p)) return null;
        return p;
    }

    /** 첨부 파일을 건별 폴더의 _휴지통 으로 옮긴다 */
    @Transactional
    public String trashFile(Long id, String name) throws IOException {
        Loan l = get(id).orElseThrow(() -> new IllegalArgumentException("없는 인수품입니다: " + id));
        Path p = file(l, name);
        if (p == null) throw new IllegalArgumentException("이 건의 첨부가 아닙니다: " + name);
        Path trash = p.getParent().resolve("_휴지통");
        Files.createDirectories(trash);
        String stamp = java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
        Files.move(p, trash.resolve(stamp + "_" + p.getFileName()), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        if (name.equals(l.getReceiptFile())) {
            List<FileInfo> left = files(l);
            l.setReceiptFile(left.isEmpty() ? null : left.get(0).name());
            touch(l);
            repo.save(l);
        }
        return "휴지통으로 옮겼습니다: " + name;
    }

    /** 파일 · 폴더 이름에 쓸 수 없는 글자를 뺀다 */
    private static String safe(String s) {
        String x = s.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
        return x.isEmpty() ? "파일" : x;
    }

    private static Path unique(Path dir, String name) {
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name, ext = dot > 0 ? name.substring(dot) : "";
        for (int i = 2; ; i++) {
            Path p = dir.resolve(base + " (" + i + ")" + ext);
            if (!Files.exists(p)) return p;
        }
    }

    // ---------------------------------------------------------------- 회수예정일 읽기
    private static final Pattern P_YMD = Pattern.compile("(20\\d{2})[./-](\\d{1,2})[./-](\\d{1,2})");
    private static final Pattern P_MD = Pattern.compile("(\\d{1,2})/(\\d{1,2})");
    private static final Pattern P_MONTH_END = Pattern.compile("(\\d{1,2})\\s*월\\s*말");
    private static final Pattern P_MONTH_MID = Pattern.compile("(\\d{1,2})\\s*월\\s*중");
    private static final Pattern P_MONTHS = Pattern.compile("대여\\s*기간\\s*[:：]?\\s*(\\d{1,2})\\s*개월");
    private static final Pattern P_DAYS = Pattern.compile("대여\\s*기간\\s*[:：]?\\s*(\\d{1,3})\\s*일");

    /**
     * 자유 문구에서 회수예정일을 뽑는다. 못 뽑으면 null (화면에서 직접 넣도록 안내한다).
     * 우선순위 — ① 2026-11-06 같은 완전한 날짜 ② "10/16~12/16" 의 뒤 날짜 ③ "10월말 / 10월중"
     * ④ "대여기간:2개월 · 30일" (대여일 기준) ⑤ 단독 "10/22"
     */
    public static LocalDate parseDue(String raw, LocalDate loanDate) {
        if (raw == null || raw.isBlank()) return null;
        String s = raw.trim();
        int year = loanDate != null ? loanDate.getYear() : LocalDate.now().getYear();

        Matcher m = P_YMD.matcher(s);
        LocalDate last = null;
        while (m.find()) last = date(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)));
        if (last != null) return last;

        // "10/16~12/16" — 물결 뒤쪽을 회수예정일로 본다
        int wave = indexOfAny(s, "~", "∼", "-–—");
        if (wave > 0) {
            Matcher m2 = P_MD.matcher(s.substring(wave));
            if (m2.find()) return monthDay(Integer.parseInt(m2.group(1)), Integer.parseInt(m2.group(2)), year, loanDate);
        }

        Matcher me = P_MONTH_END.matcher(s);
        if (me.find()) {
            int mm = Integer.parseInt(me.group(1));
            LocalDate d = monthDay(mm, 1, year, loanDate);
            return d == null ? null : d.withDayOfMonth(d.lengthOfMonth());
        }
        Matcher mi = P_MONTH_MID.matcher(s);
        if (mi.find()) return monthDay(Integer.parseInt(mi.group(1)), 15, year, loanDate);

        if (loanDate != null) {
            Matcher mo = P_MONTHS.matcher(s);
            if (mo.find()) return loanDate.plusMonths(Integer.parseInt(mo.group(1)));
            Matcher md = P_DAYS.matcher(s);
            if (md.find()) return loanDate.plusDays(Integer.parseInt(md.group(1)));
        }

        // 단독 "10/22" — 대여일과 같은 날짜(대여일 표기)면 회수예정일이 아니므로 버린다
        Matcher mm = P_MD.matcher(s);
        LocalDate found = null;
        while (mm.find()) {
            LocalDate d = monthDay(Integer.parseInt(mm.group(1)), Integer.parseInt(mm.group(2)), year, loanDate);
            if (d == null) continue;
            if (loanDate != null && d.equals(loanDate) && mm.hitEnd() == false && s.contains("대여")) continue;
            found = d;
        }
        return found;
    }

    private static int indexOfAny(String s, String... set) {
        for (String x : set) for (char c : x.toCharArray()) { int i = s.indexOf(c); if (i >= 0) return i; }
        return -1;
    }

    /** 월/일 → 날짜. 대여일보다 앞서면 다음 해로 본다 (12월 대여 → 2월 회수) */
    private static LocalDate monthDay(int month, int day, int year, LocalDate loanDate) {
        LocalDate d = date(year, month, day);
        if (d == null) return null;
        if (loanDate != null && d.isBefore(loanDate)) d = d.plusYears(1);
        return d;
    }

    private static LocalDate date(int y, int m, int d) {
        try { return LocalDate.of(y, m, Math.max(1, d)); } catch (Exception e) { return null; }
    }

    // ---------------------------------------------------------------- NAS 엑셀 가져오기
    public record ImportResult(int added, int updated, int skipped, List<String> messages) {}

    public Path nasFile() {
        String p = settings.loanNasFile();
        return p == null || p.isBlank() ? null : Paths.get(p);
    }

    /** 설정에 적힌 NAS 엑셀을 읽어 없는 건만 넣는다 (같은 대여일 · 고객처 · 型式 은 건너뜀) */
    @Transactional
    public ImportResult importNas() throws IOException {
        Path f = nasFile();
        if (f == null) throw new IllegalStateException("설정에 인수품 엑셀 경로가 없습니다. [설정] 에서 넣어 주세요.");
        if (!Files.isRegularFile(f)) throw new IllegalStateException("엑셀 파일을 찾을 수 없습니다: " + f);
        try (InputStream in = Files.newInputStream(f)) { return importXls(in); }
    }

    @Transactional
    public ImportResult importXls(InputStream in) throws IOException {
        List<String> msg = new ArrayList<>();
        int added = 0, skipped = 0;
        Set<String> exist = new HashSet<>();
        all().forEach(l -> exist.add(key(l.getLoanDate(), l.getCustomer(), l.getModel())));
        DataFormatter fmt = new DataFormatter();
        try (Workbook wb = WorkbookFactory.create(in)) {
            Sheet sh = wb.getSheetAt(0);
            int head = -1;
            for (int r = sh.getFirstRowNum(); r <= Math.min(sh.getLastRowNum(), 20); r++) {
                Row row = sh.getRow(r);
                if (row == null) continue;
                for (Cell c : row)
                    if ("인수번호".equals(fmt.formatCellValue(c).replace(" ", "").trim())) { head = r; break; }
                if (head >= 0) break;
            }
            if (head < 0) throw new IllegalArgumentException("제목줄('인수번호')을 찾지 못했습니다 — 양식이 맞는지 확인하세요.");
            for (int r = head + 1; r <= sh.getLastRowNum(); r++) {
                Row row = sh.getRow(r);
                if (row == null) continue;
                String cust = cellText(row, 3, fmt), model = cellText(row, 5, fmt), product = cellText(row, 4, fmt);
                if (cust == null && model == null && product == null) continue;
                if (cust == null) { skipped++; continue; }
                LocalDate loanDate = cellDate(row, 2, fmt);
                String k = key(loanDate, cust, model);
                if (exist.contains(k)) { skipped++; continue; }

                Loan l = new Loan();
                l.setReceiptNo(or(cellText(row, 0, fmt), "DSS"));
                l.setLoanNo(cellText(row, 1, fmt));
                l.setLoanDate(loanDate);
                l.setCustomer(cust); l.setProduct(product); l.setModel(model);
                l.setLotNo(clean(cellText(row, 6, fmt))); l.setSerialNo(clean(cellText(row, 7, fmt)));
                String dueRaw = cellText(row, 8, fmt);
                LocalDate dueCell = cellDate(row, 8, fmt);                    // 날짜로 적혀 있으면 그대로
                l.setDueText(dueRaw);
                l.setDueDate(dueCell != null ? dueCell : parseDue(dueRaw, loanDate));
                l.setOwner(cellText(row, 9, fmt));
                String ret = cellText(row, 10, fmt);
                boolean back = ret != null && (ret.equalsIgnoreCase("O") || ret.equals("ㅇ") || ret.contains("완료"));
                l.setReturned(back ? "Y" : "N");
                if (back) l.setReturnDate(dueCell != null ? dueCell : parseDue(dueRaw, loanDate));
                // 엑셀의 회수예정일 문구는 비고에 함께 적는다 (날짜는 위에서 뽑아 뒀다)
                l.setNote(join(cellText(row, 11, fmt), dueCell != null ? null : dueRaw));
                l.setCreatedAt(LocalDateTime.now()); l.setCreatedBy(UserContext.id());
                touch(l);
                repo.save(l);
                exist.add(k);
                added++;
                if (!back && l.getDueDate() == null && dueRaw != null)
                    msg.add((r + 1) + "행: 회수예정일을 날짜로 읽지 못했습니다 — \"" + dueRaw + "\" (직접 넣어 주세요)");
            }
        }
        return new ImportResult(added, 0, skipped, msg);
    }

    private static String key(LocalDate d, String cust, String model) {
        return (d == null ? "" : d.toString()) + "|" + nz(cust).trim().toLowerCase() + "|" + nz(model).trim().toLowerCase();
    }

    private static String cellText(Row row, int c, DataFormatter fmt) {
        Cell x = row.getCell(c);
        if (x == null) return null;
        String v = fmt.formatCellValue(x).trim();
        return v.isEmpty() ? null : v;
    }

    /** 날짜 칸이면 날짜로, 아니면 null */
    private static LocalDate cellDate(Row row, int c, DataFormatter fmt) {
        Cell x = row.getCell(c);
        if (x == null) return null;
        try {
            if (x.getCellType() == CellType.NUMERIC && x.getNumericCellValue() > 20000)
                return x.getLocalDateTimeCellValue().toLocalDate();
        } catch (Exception ignore) {}
        return null;
    }

    private static String clean(String s) { return s == null || "-".equals(s.trim()) ? null : s; }

    /** 두 글귀를 " / " 로 잇는다 (같은 내용이면 그대로) */
    private static String join(String a, String b) {
        String x = t(a), y = t(b);
        if (x == null) return y;
        if (y == null || x.contains(y)) return x;
        return x + " / " + y;
    }
    private static String or(String a, String b) { return a == null || a.isBlank() ? b : a; }

    // ---------------------------------------------------------------- 엑셀 내보내기
    public byte[] excel(List<Loan> rows) throws IOException {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet s = wb.createSheet("인수품 목록 및 회수 현황");
            CellStyle head = wb.createCellStyle();
            Font hf = wb.createFont(); hf.setBold(true); head.setFont(hf);
            head.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
            head.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            // 화면과 같은 색 — 지연 빨강 · 임박 주황 · 대여중 파랑 · 예정일 미정 보라 · 회수완료 초록
            CellStyle late = fill(wb, IndexedColors.ROSE), soon = fill(wb, IndexedColors.LEMON_CHIFFON),
                    ok = fill(wb, IndexedColors.LIGHT_GREEN), on = fill(wb, IndexedColors.PALE_BLUE),
                    warn = fill(wb, IndexedColors.LAVENDER);
            String[] h = {"인수번호", "구분", "대여일", "고객처", "제품", "型式", "L/N", "S/N",
                    "회수예정일", "D-Day", "연장", "최초 회수예정일", "담당자", "회수완료", "회수일", "상태", "비고", "인수증"};
            Row hr = s.createRow(0);
            for (int i = 0; i < h.length; i++) { Cell c = hr.createCell(i); c.setCellValue(h[i]); c.setCellStyle(head); }
            int lead = lead(), r = 1;
            Map<Long, Long> ec = extCounts();
            for (Loan l : rows) {
                Row row = s.createRow(r++);
                long n = ec.getOrDefault(l.getId(), 0L);
                String[] v = {nz(l.getReceiptNo()), nz(l.getLoanNo()), Dates.iso(l.getLoanDate()), nz(l.getCustomer()),
                        nz(l.getProduct()), nz(l.getModel()), nz(l.getLotNo()), nz(l.getSerialNo()),
                        Dates.iso(l.getDueDate()), l.ddayText(), n == 0 ? "" : n + "회", Dates.iso(l.getOrigDue()),
                        nz(l.getOwner()),
                        l.isReturned() ? "O" : "X", Dates.iso(l.getReturnDate()), l.state(lead), nz(l.getNote()),
                        nz(l.getReceiptFile())};
                for (int i = 0; i < v.length; i++) row.createCell(i).setCellValue(v[i]);
                CellStyle cs = switch (l.tag(lead)) {
                    case "late" -> late; case "soon" -> soon; case "ok" -> ok;
                    case "on" -> on; case "warn" -> warn; default -> null; };
                if (cs != null) for (Cell c : row) c.setCellStyle(cs);
            }
            int[] w = {10, 8, 12, 12, 12, 30, 12, 12, 13, 8, 7, 14, 12, 9, 12, 11, 40, 24};
            for (int i = 0; i < w.length; i++) s.setColumnWidth(i, w[i] * 256);
            s.createFreezePane(0, 1);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            wb.write(out);
            return out.toByteArray();
        }
    }

    private static CellStyle fill(Workbook wb, IndexedColors c) {
        CellStyle cs = wb.createCellStyle();
        cs.setFillForegroundColor(c.getIndex()); cs.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        return cs;
    }

    private static String nz(String s) { return s == null ? "" : s; }
    /** 빈 값은 null, 줄바꿈 · 겹친 공백은 한 칸으로 (입력칸에서 한 줄로 보이게) */
    private static String t(String s) {
        if (s == null || s.isBlank()) return null;
        return s.replaceAll("\\s+", " ").trim();
    }
}
