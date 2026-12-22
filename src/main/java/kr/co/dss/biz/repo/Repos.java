package kr.co.dss.biz.repo;

import kr.co.dss.biz.BizType;
import kr.co.dss.biz.domain.*;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

/** 저장소 모음. 작아서 한 파일에 둔다. */
public final class Repos {
    private Repos() {}

    public interface DealRepo extends JpaRepository<Deal, Long> {
        @Query("select d from Deal d where d.deletedAt is null order by d.docNo desc")
        List<Deal> findAllActive();

        @Query("select d from Deal d where d.deletedAt is null and d.bizType = ?1 order by d.docNo desc")
        List<Deal> findActiveByBiz(BizType bizType);

        @Query("select d.docNo from Deal d where d.docNo like ?1")
        List<String> docNosLike(String prefix);
    }

    public interface StageLogRepo extends JpaRepository<StageLog, Long> {
        List<StageLog> findByDealId(Long dealId);
        Optional<StageLog> findByDealIdAndStageNo(Long dealId, int stageNo);
        void deleteByDealId(Long dealId);
    }

    public interface PurchaseRepo extends JpaRepository<Purchase, Long> {
        List<Purchase> findByDealIdOrderBySeqAscIdAsc(Long dealId);
        List<Purchase> findByDealIdAndStatus(Long dealId, String status);
    }

    public interface DomOrderRepo extends JpaRepository<DomOrder, Long> {
        @Query("select o from DomOrder o where o.deletedAt is null order by o.orderDate desc, o.id desc")
        List<DomOrder> findAllActive();

        @Query("select distinct o.vendorName from DomOrder o where o.deletedAt is null and o.vendorName is not null order by o.vendorName")
        List<String> vendorNames();
    }

    public interface LoanRepo extends JpaRepository<Loan, Long> {
        @Query("select l from Loan l where l.deletedAt is null order by l.loanDate desc, l.id desc")
        List<Loan> findAllActive();
    }

    public interface LoanExtRepo extends JpaRepository<LoanExt, Long> {
        List<LoanExt> findByLoanIdOrderByExtDueAscIdAsc(Long loanId);
        long countByLoanId(Long loanId);
        void deleteByLoanId(Long loanId);
    }

    public interface QuoteRepo extends JpaRepository<Quote, Long> {
        @Query("select q from Quote q where q.deletedAt is null order by q.quoteNo desc, q.id desc")
        List<Quote> findAllActive();
    }

    public interface CablePriceRepo extends JpaRepository<CablePrice, Long> {
        @Query("select p from CablePrice p order by p.sort asc, p.id asc")
        List<CablePrice> findAllSorted();

        List<CablePrice> findBySource(String source);
    }

    public interface CableRepo extends JpaRepository<Cable, Long> {
        @Query("select c from Cable c where c.deletedAt is null order by c.quoteNo desc, c.id desc")
        List<Cable> findAllActive();
    }

    public interface CsItemRepo extends JpaRepository<CsItem, Long> {
        @Query("select i from CsItem i where i.deletedAt is null order by i.category, i.sort, i.id")
        List<CsItem> findAllActive();
    }

    public interface ApproverRepo extends JpaRepository<Approver, Long> {
        List<Approver> findAllByOrderByIdAsc();
        List<Approver> findByUserIdIgnoreCase(String userId);
    }

    /** 알림 「확인」 기록 — 정보확인용 알림을 그 사람이 눌러서 지운 자취 */
    public interface NoticeReadRepo extends JpaRepository<NoticeRead, Long> {
        List<NoticeRead> findByUserIdIgnoreCase(String userId);
        List<NoticeRead> findByUserIdIgnoreCaseAndKind(String userId, String kind);
        void deleteByUserIdIgnoreCaseAndKindAndRefId(String userId, String kind, String refId);
    }

    public interface CsIcdRepo extends JpaRepository<CsIcdUnit, Long> {
        @Query("select u from CsIcdUnit u where u.deletedAt is null order by u.seq, u.id")
        List<CsIcdUnit> findAllActive();
    }

    public interface CsMoveRepo extends JpaRepository<CsMove, Long> {
        List<CsMove> findByItemIdOrderByMoveDateDescIdDesc(Long itemId);

        @Query("select m from CsMove m where m.moveDate between ?1 and ?2 order by m.moveDate desc, m.id desc")
        List<CsMove> findBetween(java.time.LocalDate from, java.time.LocalDate to);
    }

    public interface CompanyRepo extends JpaRepository<Company, String> {
        List<Company> findByKindOrderBySortAscNameAsc(String kind);
        List<Company> findAllByOrderByKindAscSortAscNameAsc();
    }

    public interface CodeRepo extends JpaRepository<CodeItem, Long> {
        List<CodeItem> findByCategoryOrderBySortAscValueAsc(String category);
        Optional<CodeItem> findByCategoryAndValue(String category, String value);
    }

    public interface SettingRepo extends JpaRepository<Setting, String> {}

    public interface LcRuleRepo extends JpaRepository<LcRule, String> {}

    public interface ArchiveMapRepo extends JpaRepository<ArchiveMap, String> {
        List<ArchiveMap> findAllByOrderByPathAsc();
    }

    public interface FlowNodeRepo extends JpaRepository<FlowNode, Long> {
        List<FlowNode> findAllByOrderBySeqAscIdAsc();
        List<FlowNode> findByBizTypeOrderBySeqAscIdAsc(BizType bizType);
        long countByBizType(BizType bizType);
    }

    public interface FlowEdgeRepo extends JpaRepository<FlowEdge, Long> {
        List<FlowEdge> findAllByOrderByIdAsc();
        Optional<FlowEdge> findBySrcAndDst(Long src, Long dst);
        void deleteBySrcOrDst(Long src, Long dst);
    }
}
