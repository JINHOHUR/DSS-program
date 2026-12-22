package kr.co.dss.biz.service;

import kr.co.dss.biz.auth.UserContext;
import kr.co.dss.biz.domain.Approver;
import kr.co.dss.biz.repo.Repos.ApproverRepo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * 사용자 · 권한 관리 — 발주서 결재 · 견적서 결재 · CS 재고 수정 · 인수품 회수 확인.
 * <p><b>한 명도 등록하지 않으면 모두가 할 수 있다</b> (지금까지 쓰던 방식 그대로).
 * 한 명이라도 등록하면 그때부터 등록된 사람만 할 수 있고, 그 밖의 사용자는 보기만 된다.
 * <p><b>정지</b>된 사람은 등록돼 있어도 모든 권한이 멈춘다.
 * 권한 화면 자체는 <b>역할 '관리자'</b>로 지정된 사람만 바꿀 수 있고,
 * 관리자가 한 명도 없으면 (지금까지처럼) 누구나 바꿀 수 있다.
 */
@Service
public class ApproverService {
    private final ApproverRepo repo;

    public ApproverService(ApproverRepo repo) { this.repo = repo; }

    public List<Approver> all() { return repo.findAllByOrderByIdAsc(); }

    /** 정지되지 않은 사람만 (결재 지정자 목록에 쓴다) */
    public List<Approver> active() { return all().stream().filter(Approver::isActive).toList(); }

    public Optional<Approver> get(Long id) { return repo.findById(id); }

    /** 로그인 ID 로 찾기 */
    public Optional<Approver> byUserId(String userId) {
        if (userId == null || userId.isBlank()) return Optional.empty();
        return repo.findByUserIdIgnoreCase(userId.trim()).stream().findFirst();
    }

    /** 권한 관리를 쓰고 있는가 (한 명이라도 등록돼 있는가) */
    public boolean inUse() { return repo.count() > 0; }

    /** 발주서 결재 */
    public boolean canOrder(String userId) { return can(userId, Approver::isOrderOk); }
    /** 케이블 견적서 결재 */
    public boolean canQuote(String userId) { return can(userId, Approver::isQuoteOk); }
    /** CS 재고 수정 (품목 · 입출고 · 이력) — 없으면 보기(뷰어)만 */
    public boolean canStock(String userId) { return can(userId, Approver::isStockOk); }
    /** 인수품 [회수 완료] · 되돌리기 */
    public boolean canLoan(String userId) { return can(userId, Approver::isLoanOk); }

    /** 지금 로그인한 사람 기준 */
    public boolean canOrderNow() { return canOrder(UserContext.id()); }
    public boolean canQuoteNow() { return canQuote(UserContext.id()); }
    public boolean canStockNow() { return canStock(UserContext.id()); }
    public boolean canLoanNow() { return canLoan(UserContext.id()); }

    /** 정지된 사람은 모든 권한이 멈춘다 */
    private boolean can(String userId, java.util.function.Predicate<Approver> ok) {
        if (!inUse()) return true;                       // 아무도 등록하지 않았으면 예전처럼 모두 허용
        if (userId == null || userId.isBlank()) return false;
        return repo.findByUserIdIgnoreCase(userId.trim()).stream()
                .anyMatch(a -> a.isActive() && ok.test(a));
    }

    // ---- 사용자 관리 (역할 '관리자') ------------------------------------------
    /** 역할이 '관리자' 인 사람 (정지되지 않은 사람만) */
    public List<Approver> admins() { return all().stream().filter(a -> a.isActive() && a.isAdminOk()).toList(); }

    /** 사용자 · 권한을 바꿀 수 있는가 — 관리자가 한 명도 없으면 누구나 */
    public boolean canAdmin(String userId) {
        if (admins().isEmpty()) return true;
        if (userId == null || userId.isBlank()) return false;
        return repo.findByUserIdIgnoreCase(userId.trim()).stream()
                .anyMatch(a -> a.isActive() && a.isAdminOk());
    }
    public boolean canAdminNow() { return canAdmin(UserContext.id()); }

    private void checkAdmin() {
        if (!canAdminNow())
            throw new IllegalStateException("사용자 · 권한을 바꿀 수 있는 역할이 아닙니다 — [결재 권한] 화면의 관리자에게 부탁하세요.");
    }

    // ---- 등록 · 수정 -----------------------------------------------------------
    /** 간단 등록 — 로그인 ID · 이름 · 직책만 넣고 항목별 권한은 기본값(모두 허용)으로 */
    @Transactional
    public Approver add(String userId, String name, String roleName, String note) {
        checkAdmin();
        if (userId == null || userId.isBlank()) throw new IllegalArgumentException("로그인 ID를 넣으세요.");
        Approver a = new Approver();
        a.setCreatedAt(LocalDateTime.now());
        a.setCreatedBy(UserContext.id());
        a.setUserId(userId.trim()); a.setName(t(name)); a.setRoleName(t(roleName)); a.setNote(t(note));
        a.setUpdatedAt(LocalDateTime.now()); a.setUpdatedBy(UserContext.id());
        return repo.save(a);
    }

    /** 사용자 한 사람의 모든 설정 — 시스템 접근 · 역할 · 항목별 권한 */
    @Transactional
    public Approver save(Long id, String userId, String name, String roleName,
                         boolean activeOk, boolean adminOk,
                         boolean orderOk, boolean quoteOk, boolean stockOk, boolean loanOk,
                         boolean alLoanOk, boolean alOrderOk, boolean alQuoteOk, boolean alFxOk,
                         String note) {
        checkAdmin();
        if (userId == null || userId.isBlank()) throw new IllegalArgumentException("로그인 ID를 넣으세요.");
        Approver a = id == null ? new Approver() : get(id).orElseThrow(() -> new IllegalArgumentException("없는 사용자입니다."));
        if (id == null) { a.setCreatedAt(LocalDateTime.now()); a.setCreatedBy(UserContext.id()); }
        a.setUserId(userId.trim()); a.setName(t(name)); a.setRoleName(t(roleName));
        a.setActiveOk(activeOk ? "Y" : "N");
        a.setAdminOk(adminOk ? "Y" : "N");
        a.setOrderOk(orderOk ? "Y" : "N");
        a.setQuoteOk(quoteOk ? "Y" : "N");
        a.setStockOk(stockOk ? "Y" : "N");
        a.setLoanOk(loanOk ? "Y" : "N");
        a.setAlLoanOk(alLoanOk ? "Y" : "N");
        a.setAlOrderOk(alOrderOk ? "Y" : "N");
        a.setAlQuoteOk(alQuoteOk ? "Y" : "N");
        a.setAlFxOk(alFxOk ? "Y" : "N");
        a.setNote(t(note));
        a.setUpdatedAt(LocalDateTime.now()); a.setUpdatedBy(UserContext.id());
        return repo.save(a);
    }

    /** 정지 · 정지 해제 */
    @Transactional
    public String suspend(Long id, boolean on) {
        checkAdmin();
        Approver a = get(id).orElseThrow(() -> new IllegalArgumentException("없는 사용자입니다."));
        a.setActiveOk(on ? "N" : "Y");
        if (on) a.setAdminOk("N");                       // 정지하면 관리자 역할도 내린다
        a.setUpdatedAt(LocalDateTime.now()); a.setUpdatedBy(UserContext.id());
        repo.save(a);
        return on ? "정지했습니다 — " + a.display() + " (모든 권한이 멈춥니다. 지우려면 [삭제] 를 누르세요)"
                  : "정지를 풀었습니다 — " + a.display();
    }

    /** 역할 '관리자' 지정 · 해제 */
    @Transactional
    public String setAdmin(Long id, boolean on) {
        checkAdmin();
        Approver a = get(id).orElseThrow(() -> new IllegalArgumentException("없는 사용자입니다."));
        if (!on && admins().size() == 1 && a.isAdminOk())
            throw new IllegalStateException("마지막 관리자는 해제할 수 없습니다 — 다른 사람을 먼저 관리자로 지정하세요. "
                    + "(관리자를 모두 없애려면 그 사람을 [정지] 하세요)");
        if (on && !a.isActive()) throw new IllegalStateException("정지된 사용자는 관리자로 지정할 수 없습니다 — 먼저 정지를 푸세요.");
        a.setAdminOk(on ? "Y" : "N");
        a.setUpdatedAt(LocalDateTime.now()); a.setUpdatedBy(UserContext.id());
        repo.save(a);
        return on ? "관리자로 지정했습니다 — " + a.display() : "관리자를 해제했습니다 — " + a.display();
    }

    /** 사용자 지우기 — <b>정지된 사용자만</b> 지울 수 있다 */
    @Transactional
    public String delete(Long id) {
        checkAdmin();
        Approver a = get(id).orElseThrow(() -> new IllegalArgumentException("없는 사용자입니다."));
        if (a.isActive())
            throw new IllegalStateException("사용 중인 사용자는 바로 지울 수 없습니다 — 먼저 [정지] 를 누르세요.");
        String who = a.display();
        repo.delete(a);
        return who;
    }

    private static String t(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
