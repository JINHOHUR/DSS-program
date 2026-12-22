package kr.co.dss.biz.service;

import kr.co.dss.biz.domain.CodeItem;
import kr.co.dss.biz.domain.Company;
import kr.co.dss.biz.domain.LcRule;
import kr.co.dss.biz.repo.Repos.CodeRepo;
import kr.co.dss.biz.repo.Repos.CompanyRepo;
import kr.co.dss.biz.repo.Repos.LcRuleRepo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

/** 거래처 · 선택목록 · 신용장 규칙 (기준정보) */
@Service
public class MasterService {
    private final CompanyRepo companies;
    private final CodeRepo codes;
    private final LcRuleRepo lcRules;
    private final SettingService settings;

    public MasterService(CompanyRepo companies, CodeRepo codes, LcRuleRepo lcRules, SettingService settings) {
        this.companies = companies; this.codes = codes; this.lcRules = lcRules; this.settings = settings;
    }

    // ---- 거래처 ------------------------------------------------------------
    public List<Company> companies(String kind) {
        return companies.findByKindOrderBySortAscNameAsc(kind).stream().filter(Company::isActive).collect(Collectors.toList());
    }
    public List<Company> allCompanies() { return companies.findAllByOrderByKindAscSortAscNameAsc(); }
    public Optional<Company> company(String code) { return code == null || code.isBlank() ? Optional.empty() : companies.findById(code); }
    public Map<String, String> nameMap() {
        Map<String, String> m = new HashMap<>();
        for (Company c : companies.findAll()) m.put(c.getCode(), c.getName());
        return m;
    }
    /**
     * 발주서에 적힌 이름으로 거래처 찾기. 정식명칭 · 약칭 · 코드를 차례로 본다.
     * 엑셀에는 '주성' 처럼 약칭이 적혀 있어 정확히 같지 않아도 찾아준다.
     */
    public Optional<Company> findByName(String kind, String raw) {
        if (raw == null || raw.isBlank()) return Optional.empty();
        String q = squeeze(raw);
        List<Company> pool = kind == null ? allCompanies() : companies(kind);
        for (Company c : pool)                      // 정확히 같은 이름
            if (squeeze(c.getName()).equals(q) || squeeze(c.getShortName()).equals(q)
                    || squeeze(c.getCode()).equals(q)) return Optional.of(c);
        for (Company c : pool) {                    // 한쪽이 다른 쪽을 품는 경우 ('주성' ↔ '주성엔지니어링㈜')
            String n = squeeze(c.getName()), s = squeeze(c.getShortName());
            if (q.length() >= 2 && (n.contains(q) || q.contains(n))) return Optional.of(c);
            if (!s.isEmpty() && q.length() >= 2 && (s.contains(q) || q.contains(s))) return Optional.of(c);
        }
        return Optional.empty();
    }
    /**
     * 긴 글(발주서 PDF 원문) 안에 이름이 들어 있는 거래처 — 가장 앞에 나오는 것.
     * 발주서는 '발주업체 : 주성엔지니어링(주)' 처럼 라벨과 값이 다른 줄로 흩어져 나와, 등록된 이름으로 거꾸로 찾는다.
     */
    public Optional<Company> findInText(String kind, String text) {
        if (text == null || text.isBlank()) return Optional.empty();
        String t = squeeze(text);
        Company best = null;
        int bestPos = Integer.MAX_VALUE;
        for (Company c : kind == null ? allCompanies() : companies(kind))
            for (String n : new String[]{ c.getName(), c.getShortName() }) {
                String s = squeeze(n);
                if (s.length() < 2) continue;
                int p = t.indexOf(s);
                if (p >= 0 && p < bestPos) { best = c; bestPos = p; }
            }
        return Optional.ofNullable(best);
    }

    private static String squeeze(String s) {
        return s == null ? "" : s.replaceAll("[\\s()㈜（）주식회사.,\\-_]", "").toUpperCase();
    }

    @Transactional public Company saveCompany(Company c) { return companies.save(c); }
    @Transactional public void deleteCompany(String code) { companies.deleteById(code); }

    // ---- 선택 목록 ---------------------------------------------------------
    public List<String> codes(String category) {
        return codes.findByCategoryOrderBySortAscValueAsc(category).stream().map(CodeItem::getValue).collect(Collectors.toList());
    }
    @Transactional
    public void addCode(String category, String value) {
        if (value == null || value.isBlank() || codes.findByCategoryAndValue(category, value).isPresent()) return;
        CodeItem c = new CodeItem();
        c.setCategory(category); c.setValue(value.trim());
        c.setSort(codes.findByCategoryOrderBySortAscValueAsc(category).size());
        codes.save(c);
    }
    @Transactional
    public void deleteCode(String category, String value) {
        codes.findByCategoryAndValue(category, value).ifPresent(codes::delete);
    }

    // ---- 신용장 규칙 --------------------------------------------------------
    public List<LcRule> lcRules() { return lcRules.findAll(); }

    /** (선적기한 가산일, 유효기간 가산일). 고객사 전용 규칙 없으면 기본값 */
    public int[] lcRule(String companyCode) {
        if (companyCode != null && !companyCode.isBlank()) {
            Optional<LcRule> r = lcRules.findById(companyCode);
            if (r.isPresent()) return new int[]{r.get().getShipDays(), r.get().getExpiryDays()};
        }
        return new int[]{settings.shipDays(), settings.expiryDays()};
    }
    public boolean hasCustomRule(String companyCode) {
        return companyCode != null && lcRules.existsById(companyCode);
    }
    @Transactional
    public void saveLcRule(String companyCode, int ship, int expiry) {
        LcRule r = new LcRule();
        r.setCompanyCode(companyCode); r.setShipDays(ship); r.setExpiryDays(expiry);
        lcRules.save(r);
    }
    @Transactional public void deleteLcRule(String companyCode) { lcRules.deleteById(companyCode); }
}
