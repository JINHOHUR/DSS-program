package kr.co.dss.biz.service;

import kr.co.dss.biz.domain.Setting;
import kr.co.dss.biz.repo.Repos.SettingRepo;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.Map;

@Service
public class SettingService {
    private final SettingRepo repo;
    @Value("${dss.archive.root:}") private String archiveRootYml;

    /** 설정 화면에 나오는 항목 (키 → 라벨) */
    public static final Map<String, String> LABELS = new LinkedHashMap<>();
    static {
        LABELS.put("company", "회사명");
        LABELS.put("ship_days", "외자 기본 Latest shipment (FCA + n일)");
        LABELS.put("expiry_days", "외자 기본 Expiry date (FCA + n일)");
        LABELS.put("lc_lead", "외자 L/C 개설요청 기한 (FCA − n일)");
        LABELS.put("comm_due", "외자 커미션 입금 기준 (청구 후 n일)");
        LABELS.put("horizon", "알림 표시 범위 (n일 앞까지)");
        LABELS.put("archive_path", "자료방 폴더");
        LABELS.put("fx_deal_folder", "외자 안건 자료를 올릴 자료방 기본 폴더 (그 아래 관리번호 · 단계 폴더)");
        LABELS.put("dm_quote_folder", "내자 견적서를 올릴 자료방 폴더");
        LABELS.put("dm_po_folder", "내자 발주서를 올릴 자료방 폴더");
        LABELS.put("dom_order_folder", "국내 발주서(DSS → 구매처)를 올릴 자료방 폴더 (그 아래 연도 폴더)");
        LABELS.put("dom_order_nas", "국내 발주서를 저장할 NAS 폴더 (비우면 자료방에 저장)");
        LABELS.put("dm_quote_nas", "내자 견적서를 찾을 NAS 폴더 (발주서 첨부 시 자동으로 찾아 붙임)");
        LABELS.put("loan_lead", "인수품 회수 알림 (회수예정일 n일 전부터)");
        LABELS.put("loan_nas_file", "인수품 목록 엑셀 (NAS) — [엑셀에서 가져오기] 가 읽는 파일");
        LABELS.put("cable_price_file", "부속케이블 단가표 엑셀 — 발주서에서 품명·길이로 단가를 찾는 표");
        LABELS.put("loan_file_dir", "인수증(차용증) 첨부를 저장할 폴더 (비우면 자료방 아래 「10. 인수품 대여」)");
    }

    public SettingService(SettingRepo repo) { this.repo = repo; }

    public String get(String key, String def) {
        return repo.findById(key).map(Setting::getValue).filter(v -> v != null && !v.isBlank()).orElse(def);
    }

    public int getInt(String key, int def) {
        try { return Integer.parseInt(get(key, String.valueOf(def)).trim()); }
        catch (NumberFormatException e) { return def; }
    }

    @Transactional
    public void set(String key, String value) { repo.save(new Setting(key, value == null ? "" : value.trim())); }

    public Map<String, String> all() {
        Map<String, String> m = new LinkedHashMap<>();
        for (String k : LABELS.keySet()) m.put(k, get(k, ""));
        return m;
    }

    /** 자료방 루트: DB 설정 > application.yml */
    public String archiveRoot() {
        String v = get("archive_path", "");
        return v.isBlank() ? archiveRootYml : v;
    }

    public int shipDays()   { return getInt("ship_days", 14); }
    public int expiryDays() { return getInt("expiry_days", 28); }
    public int lcLead()     { return getInt("lc_lead", 7); }
    public int commDue()    { return getInt("comm_due", 30); }
    public int horizon()    { return getInt("horizon", 21); }

    // ---- 알림 설정 (전체) — [사용자 · 결재 권한] 화면의 「알림 설정」 에서 정한다 ------------
    /** 인수품 회수 알림을 쓸지 */
    public boolean alertLoanOn()  { return on("alert_loan_on"); }
    /** 발주서 결재 대기 알림을 쓸지 */
    public boolean alertOrderOn() { return on("alert_order_on"); }
    /** 견적서 결재 대기 알림을 쓸지 */
    public boolean alertQuoteOn() { return on("alert_quote_on"); }
    /** 외자 기한 알림을 쓸지 */
    public boolean alertFxOn()    { return on("alert_fx_on"); }

    /** 'N' 이 아니면 켜진 것으로 본다 (설정하지 않았으면 켜짐) */
    private boolean on(String key) { return !"N".equalsIgnoreCase(get(key, "Y").trim()); }
    public String company() { return get("company", "㈜디에스에스"); }

    /** 부속케이블 단가표 엑셀 — [단가표 가져오기] 가 읽는다 */
    public String cablePriceFile() {
        return get("cable_price_file", "C:/Users/허진호/Desktop/ERP/(주)HTC_ DSS _ 부속케이블 단가표 260220(DSS결정).xlsx");
    }

    /** 인수품 회수 알림 — 회수예정일 n일 전부터 메뉴 · 목록에 띄운다 */
    public int loanLead() { return getInt("loan_lead", 7); }
    /** 인수품 목록 엑셀 (NAS) — [엑셀에서 가져오기] 가 읽는다 */
    public String loanNasFile() {
        return get("loan_nas_file", "//192.168.0.222/1_기술자료/4. 업체별 관련 자료/9. 내방등록 및 납품관련/"
                + "2. 인수증 및 차용증/인수품 목록 및 회수 현황/인수품 목록 및 회수 현황_" + java.time.LocalDate.now().getYear() + ".xls");
    }

    /** 인수증 첨부를 저장할 폴더 — 비우면 자료방 아래 「10. 인수품 대여」 (NAS UNC 경로도 넣을 수 있다) */
    public String loanFileDir() {
        String v = get("loan_file_dir", "");
        if (!v.isBlank()) return v;
        String root = archiveRoot();
        return (root == null || root.isBlank()) ? "" : root + "/10. 인수품 대여";
    }

    /** 외자 안건 자료를 올릴 자료방 기본 폴더 — 안건의 [자료방 폴더]가 비어 있을 때 그 아래 관리번호 폴더를 만든다 */
    public String fxDealFolder() { return get("fx_deal_folder", "01. 프로젝트별 관리"); }

    /** 내자 근거문서를 올릴 자료방 기본 폴더 (안건 폴더가 지정돼 있으면 그쪽이 우선) */
    public String dmQuoteFolder() { return get("dm_quote_folder", "04. 견적/002_내자견적서"); }
    public String dmPoFolder()    { return get("dm_po_folder", "05. 수주_PO/002_내자 수주"); }
    /** 국내 발주 대장의 발주서 — 이 폴더 아래 「NN. YYYY 발주서」 연도 폴더에 넣는다 */
    public String domOrderFolder() { return get("dom_order_folder", "06. 발주/003_내자 부품 및 기타 발주/7. DSS 국내 발주서 (활용)"); }
    /** 발주서를 바로 저장할 NAS 폴더 (없으면 자료방으로) — 그 아래 「NN. YYYY 발주서」 연도 폴더에 넣는다 */
    public String domOrderNas() { return get("dom_order_nas", "//192.168.0.222/3_견적-세금계산서-국내발주/7. DSS 국내 발주서 (활용)"); }
    /** 내자 견적서 보관 NAS 폴더 — 그 아래 「NN. YYYY 내자견적서」 연도 폴더, 다시 견적서마다 폴더 */
    public String dmQuoteNas() { return get("dm_quote_nas", "//192.168.0.222/3_견적-세금계산서-국내발주/4. DSS 내자견적서 (활용)"); }
}
