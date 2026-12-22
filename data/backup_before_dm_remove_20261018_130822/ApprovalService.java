package kr.co.dss.biz.service;

import kr.co.dss.biz.auth.UserContext;
import kr.co.dss.biz.domain.Approval;
import kr.co.dss.biz.repo.Repos.ApprovalRepo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;

/**
 * 결재선 공용 처리.
 *  · 외주·부품 발주(PURCHASE): 담당 → 대리 → 과장 → 부장 → 대표
 *  · 출하증(SHIPMENT): 수리소 담당 → 납품담당 → 차장 → 부장 → 대표이사 (회사 출하증 양식의 확인란)
 *  · 찍는 것은 아래에서 위로, 취소는 위에서 아래로. 누가 언제 찍었는지 남긴다.
 */
@Service
public class ApprovalService {
    private final ApprovalRepo repo;

    public ApprovalService(ApprovalRepo repo) { this.repo = repo; }

    /** 외주·부품 발주 결재 칸 수 */
    public static int steps() { return Approval.LINE.size(); }
    public static int steps(String targetType) { return Approval.lineOf(targetType).size(); }
    public static String roleOf(int step) { return Approval.LINE.get(step); }
    public static String roleOf(String targetType, int step) { return Approval.lineOf(targetType).get(step); }
    private static boolean ship(String targetType) { return Approval.SHIPMENT.equals(targetType); }

    /** 칸을 모두 채워 돌려준다. 아직 안 찍은 칸은 빈 Approval. */
    public List<Approval> line(String targetType, Long targetId) {
        List<String> roles = Approval.lineOf(targetType);
        Map<Integer, Approval> got = new HashMap<>();
        if (targetId != null)
            for (Approval a : repo.findByTargetTypeAndTargetIdOrderByStepNoAsc(targetType, targetId))
                got.put(a.getStepNo(), a);
        List<Approval> out = new ArrayList<>();
        for (int i = 0; i < roles.size(); i++) {
            Approval a = got.get(i);
            if (a == null) {
                a = new Approval();
                a.setTargetType(targetType); a.setTargetId(targetId);
                a.setStepNo(i); a.setRoleName(roles.get(i));
            }
            out.add(a);
        }
        return out;
    }

    public int doneCount(String targetType, Long targetId) {
        return (int) line(targetType, targetId).stream().filter(Approval::isDone).count();
    }

    public boolean allDone(String targetType, Long targetId) {
        return doneCount(targetType, targetId) >= steps(targetType);
    }

    /** 결재(확인). 아래 단계가 비어 있으면 거부한다. 찍고 나서 완료된 칸 수를 돌려준다. */
    @Transactional
    public int approve(String targetType, Long targetId, int step, String memo) {
        List<String> roles = Approval.lineOf(targetType);
        if (step < 0 || step >= roles.size()) throw new IllegalArgumentException("단계가 잘못됐습니다.");
        List<Approval> line = line(targetType, targetId);
        for (int i = 0; i < step; i++)
            if (!line.get(i).isDone())
                throw new IllegalStateException(roles.get(i) + (ship(targetType) ? " 확인이" : " 결재가") + " 먼저입니다.");
        if (line.get(step).isDone()) return doneCount(targetType, targetId);

        Approval a = line.get(step);
        a.setApprover(UserContext.id());
        a.setApproverName(UserContext.current().display());
        a.setApprovedAt(LocalDateTime.now());
        a.setMemo(memo == null || memo.isBlank() ? null : memo.trim());
        repo.save(a);
        return doneCount(targetType, targetId);
    }

    /** 결재(확인) 취소. 위 단계가 남아 있으면 거부한다. 남은 칸 수를 돌려준다. */
    @Transactional
    public int cancel(String targetType, Long targetId, int step) {
        List<String> roles = Approval.lineOf(targetType);
        if (step < 0 || step >= roles.size()) throw new IllegalArgumentException("단계가 잘못됐습니다.");
        List<Approval> line = line(targetType, targetId);
        if (!line.get(step).isDone()) return doneCount(targetType, targetId);
        for (int i = step + 1; i < roles.size(); i++)
            if (line.get(i).isDone())
                throw new IllegalStateException(roles.get(i) + (ship(targetType) ? " 확인을" : " 결재를") + " 먼저 취소하세요.");
        repo.delete(line.get(step));
        return doneCount(targetType, targetId);
    }

    @Transactional
    public void clear(String targetType, Long targetId) {
        repo.deleteByTargetTypeAndTargetId(targetType, targetId);
    }
}
