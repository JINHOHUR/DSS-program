package kr.co.dss.biz.service;

import kr.co.dss.biz.auth.UserContext;
import kr.co.dss.biz.domain.CsIcdUnit;
import kr.co.dss.biz.repo.Repos.CsIcdRepo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/** ICD 피팅 제품(반출 part) 관리 — 견적대기가 5건이 되면 견적을 보낸다 */
@Service
public class CsIcdService {
    private final CsIcdRepo repo;

    public CsIcdService(CsIcdRepo repo) { this.repo = repo; }

    /** 견적 발송 기준 안내 */
    public record Pending(int count, int need, boolean ready) {
        public int left() { return Math.max(0, need - count); }
    }

    public List<CsIcdUnit> all() { return repo.findAllActive(); }

    public Optional<CsIcdUnit> get(Long id) { return repo.findById(id).filter(u -> u.getDeletedAt() == null); }

    public Pending pending() {
        int n = (int) all().stream().filter(CsIcdUnit::isPending).count();
        return new Pending(n, CsIcdUnit.QUOTE_AT, n >= CsIcdUnit.QUOTE_AT);
    }

    @Transactional
    public CsIcdUnit save(Long id, CsIcdUnit in) {
        CsIcdUnit u = id == null ? new CsIcdUnit() : get(id).orElseThrow(() -> new IllegalArgumentException("없는 제품입니다: " + id));
        if (id == null) {
            u.setCreatedAt(LocalDateTime.now()); u.setCreatedBy(UserContext.id());
            u.setSeq(all().stream().map(CsIcdUnit::getSeq).filter(java.util.Objects::nonNull)
                    .mapToInt(Integer::intValue).max().orElse(0) + 1);
        }
        u.setSite(t(in.getSite())); u.setModel(t(in.getModel())); u.setLotNo(t(in.getLotNo()));
        u.setSerialNo(t(in.getSerialNo())); u.setOutDate(in.getOutDate()); u.setQuoteDate(in.getQuoteDate());
        u.setDeliveryDate(in.getDeliveryDate()); u.setNote(t(in.getNote()));
        u.setStatus(CsIcdUnit.STATUSES.contains(in.getStatus()) ? in.getStatus() : CsIcdUnit.PENDING);
        u.setUpdatedAt(LocalDateTime.now()); u.setUpdatedBy(UserContext.id());
        return repo.save(u);
    }

    /** 견적대기 ↔ 발주 뒤집기 (고객 발주가 들어오면 발주로) */
    @Transactional
    public String toggle(Long id) {
        CsIcdUnit u = get(id).orElseThrow(() -> new IllegalArgumentException("없는 제품입니다: " + id));
        u.setStatus(u.isPending() ? CsIcdUnit.ORDERED : CsIcdUnit.PENDING);
        u.setUpdatedAt(LocalDateTime.now()); u.setUpdatedBy(UserContext.id());
        repo.save(u);
        return u.label() + " → " + u.getStatus();
    }

    @Transactional
    public void delete(Long id) {
        get(id).ifPresent(u -> { u.setDeletedAt(LocalDateTime.now()); u.setUpdatedBy(UserContext.id()); });
    }

    private static String t(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
