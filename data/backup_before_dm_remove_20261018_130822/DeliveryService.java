package kr.co.dss.biz.service;

import kr.co.dss.biz.Stages;
import kr.co.dss.biz.auth.UserContext;
import kr.co.dss.biz.domain.Approval;
import kr.co.dss.biz.domain.Company;
import kr.co.dss.biz.domain.Deal;
import kr.co.dss.biz.domain.Delivery;
import kr.co.dss.biz.domain.Shipment;
import kr.co.dss.biz.repo.Repos.DeliveryRepo;
import kr.co.dss.biz.repo.Repos.ShipmentRepo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

/**
 * 내자 납품 = 출하증(出荷証) 작성 + 확인 (단계 2).
 *
 *  1. 출하증 한 장에 품목 줄이 여러 개 붙는다 (회사 양식은 한 장에 4줄, 넘치면 엑셀에서 다음 장으로).
 *  2. 확인란은 양식 그대로 수리소 담당 → 납품담당 → 차장 → 부장 → 대표이사. 순서·취소 규칙은 ApprovalService.
 *     확인은 P.O 발행이 끝나고 고객 발주서가 등록된 안건에서만 할 수 있다.
 *  3. 다섯 칸이 모두 체크되면 출하증이 '확정' 되어 잠기고,
 *     안건의 납품일을 갱신하고 2단계(납품·출하)를 완료 처리한다.
 */
@Service
public class DeliveryService {
    public static final int STAGE = Stages.DM_DELIVERY;
    public static final String TYPE = Approval.SHIPMENT;

    private final ShipmentRepo shipments;
    private final DeliveryRepo deliveries;
    private final ApprovalService approvals;
    private final DealService deals;
    private final MasterService master;
    private final ApproverService approvers;

    public DeliveryService(ShipmentRepo shipments, DeliveryRepo deliveries, ApprovalService approvals,
                           DealService deals, MasterService master, ApproverService approvers) {
        this.shipments = shipments; this.deliveries = deliveries; this.approvals = approvals;
        this.deals = deals; this.master = master; this.approvers = approvers;
    }

    // ---- 조회 ----------------------------------------------------------------
    public List<Shipment> shipments(Long dealId) { return shipments.findByDealIdOrderBySeqAscIdAsc(dealId); }

    public Shipment get(Long id) {
        return shipments.findById(id).orElseThrow(() -> new NoSuchElementException("출하증이 없습니다: " + id));
    }

    /** 출하증 한 장의 품목 줄 */
    public List<Delivery> items(Long shipmentId) { return deliveries.findByShipmentIdOrderBySeqAscIdAsc(shipmentId); }

    /** 안건의 모든 품목 줄 (여러 출하증에 걸쳐) */
    public List<Delivery> list(Long dealId) { return deliveries.findByDealIdOrderBySeqAscIdAsc(dealId); }

    public List<Approval> line(Long shipmentId) { return approvals.line(TYPE, shipmentId); }
    public int doneCount(Long shipmentId) { return approvals.doneCount(TYPE, shipmentId); }

    // ---- 저장 ----------------------------------------------------------------
    /**
     * 출하증 머리(날짜 · 특이사항 · 납품자)와 품목 줄을 저장한다.
     * 빈 줄은 버리고, 화면에서 빠진 줄은 지운다. 출고처 · 발주번호를 비우면 안건의 고객사 · P.O 번호로 채운다.
     */
    @Transactional
    public Shipment save(Deal deal, Long id, Shipment head, List<Delivery> lines) {
        boolean any = lines.stream().anyMatch(x -> x != null && !x.isEmptyLine());
        Shipment s;
        if (id == null) {
            if (!any) throw new IllegalArgumentException("품목을 한 줄 이상 적으세요.");
            s = new Shipment();
            s.setDealId(deal.getId());
            s.setSeq(shipments(deal.getId()).stream().mapToInt(Shipment::getSeq).max().orElse(-1) + 1);
            s.setCreatedAt(LocalDateTime.now());
            s.setCreatedBy(UserContext.id());
        } else {
            s = get(id);
            if (!s.getDealId().equals(deal.getId())) throw new IllegalArgumentException("다른 안건의 출하증입니다.");
            if (s.isFixed()) throw new IllegalStateException("확인이 끝난 출하증은 고칠 수 없습니다. 먼저 체크를 풀어주세요.");
        }
        s.setShipDate(head.getShipDate());
        s.setRemark(t(head.getRemark()));
        s.setDeliverer(t(head.getDeliverer()));
        s.setStatus(s.getId() == null || doneCount(s.getId()) == 0 ? Shipment.DRAFT : Shipment.ONGOING);
        s.setUpdatedAt(LocalDateTime.now());
        s.setUpdatedBy(UserContext.id());
        s = shipments.save(s);

        Map<Long, Delivery> old = new HashMap<>();
        for (Delivery x : items(s.getId())) old.put(x.getId(), x);
        int seq = 0;
        for (Delivery in : lines) {
            if (in == null || in.isEmptyLine()) continue;
            Delivery x = in.getId() != null && old.containsKey(in.getId()) ? old.remove(in.getId()) : new Delivery();
            if (x.getId() == null) {
                x.setDealId(deal.getId());
                x.setCreatedAt(LocalDateTime.now());
                x.setCreatedBy(UserContext.id());
            }
            x.setShipmentId(s.getId());
            x.setSeq(seq++);
            x.setDeliveryDate(s.getShipDate());
            x.setReceiptNo(t(in.getReceiptNo()));
            x.setProduct(t(in.getProduct()));
            x.setModel(t(in.getModel()));
            x.setLotNo(t(in.getLotNo()));
            x.setSerialNo(t(in.getSerialNo()));
            x.setQtyNum(in.getQtyNum());
            x.setQtyUnit(t(in.getQtyUnit()) != null ? t(in.getQtyUnit()) : "EA");
            x.setShipTo(in.getShipTo() != null ? in.getShipTo() : deal.getCustomer());
            x.setOrderNo(t(in.getOrderNo()) != null ? t(in.getOrderNo()) : t(deal.getPoNo()));
            x.setChargeType("무상".equals(in.getChargeType()) ? "무상" : "유상");
            x.setStatus(s.getStatus());
            x.setUpdatedAt(LocalDateTime.now());
            x.setUpdatedBy(UserContext.id());
            deliveries.save(x);
        }
        deliveries.deleteAll(old.values());
        return s;
    }

    /** 발주서에서 읽은 품목을 아직 확인 전인 마지막 출하증에 붙인다. 없으면 새 출하증을 만든다 */
    @Transactional
    public Shipment addItem(Deal deal, Delivery item, LocalDate date) {
        Shipment open = null;
        for (Shipment x : shipments(deal.getId())) if (!x.isFixed() && doneCount(x.getId()) == 0) open = x;
        Shipment head = new Shipment();
        List<Delivery> lines = new ArrayList<>();
        if (open != null) {
            head.setShipDate(open.getShipDate() != null ? open.getShipDate() : date);
            head.setRemark(open.getRemark());
            head.setDeliverer(open.getDeliverer());
            lines.addAll(items(open.getId()));
        } else {
            head.setShipDate(date != null ? date : LocalDate.now());
            head.setDeliverer(UserContext.current().display());
        }
        lines.add(item);
        return save(deal, open == null ? null : open.getId(), head, lines);
    }

    @Transactional
    public void delete(Long id) {
        Shipment s = get(id);
        if (s.isFixed()) throw new IllegalStateException("확인이 끝난 출하증은 지울 수 없습니다.");
        if (doneCount(id) > 0) throw new IllegalStateException("확인이 진행 중입니다. 체크를 먼저 풀어주세요.");
        approvals.clear(TYPE, id);
        deliveries.deleteAll(items(id));
        shipments.delete(s);
    }

    // ---- 확인 (체크) ----------------------------------------------------------
    @Transactional
    public String approve(Deal deal, Long shipmentId, int step, String memo) {
        Shipment s = get(shipmentId);
        if (!approvers.canShipNow())
            throw new IllegalStateException("출하증 확인 권한이 없습니다 — [결재 권한] 화면에서 권한을 받으세요.");
        if (!deal.canApprove())
            throw new IllegalStateException("P.O 발행 완료로 표시하고 고객 발주서를 등록해야 확인할 수 있습니다.");
        if (s.isFixed()) throw new IllegalStateException("이미 확인이 끝났습니다.");
        List<Delivery> its = items(shipmentId);
        if (s.getShipDate() == null || its.isEmpty()
                || its.stream().anyMatch(x -> isBlank(x.getReceiptNo()) || isBlank(x.getProduct())))
            throw new IllegalStateException("출하 날짜와, 줄마다 인수번호 · 품명을 채운 뒤 확인하세요.");

        int done = approvals.approve(TYPE, shipmentId, step, memo);
        int total = ApprovalService.steps(TYPE);
        if (done >= total) {
            setStatus(s, its, Shipment.FIXED);
            fixDeal(deal);
            return "대표이사 확인까지 끝나 출하증 " + s.no() + "번이 확정되었습니다.";
        }
        setStatus(s, its, Shipment.ONGOING);
        return ApprovalService.roleOf(TYPE, step) + " 확인 (" + done + "/" + total + ")";
    }

    @Transactional
    public String cancel(Long shipmentId, int step) {
        Shipment s = get(shipmentId);
        int done = approvals.cancel(TYPE, shipmentId, step);
        setStatus(s, items(shipmentId), done == 0 ? Shipment.DRAFT : Shipment.ONGOING);
        return ApprovalService.roleOf(TYPE, step) + " 확인을 풀었습니다.";
    }

    /** 출하증과 그 품목 줄의 상태를 함께 바꾼다 */
    private void setStatus(Shipment s, List<Delivery> its, String status) {
        s.setStatus(status);
        s.setUpdatedAt(LocalDateTime.now());
        s.setUpdatedBy(UserContext.id());
        shipments.save(s);
        for (Delivery x : its) { x.setStatus(status); deliveries.save(x); }
    }

    /** 확정된 출하증이 생기면 안건의 납품일을 맞추고 2단계(납품·출하)를 완료로 둔다 */
    private void fixDeal(Deal deal) {
        LocalDate last = null;
        for (Shipment x : shipments.findByDealIdAndStatus(deal.getId(), Shipment.FIXED))
            if (x.getShipDate() != null && (last == null || x.getShipDate().isAfter(last))) last = x.getShipDate();
        if (last == null) return;
        deal.setDeliveryDate(last);
        deals.save(deal);
        if (!deals.doneSet(deal.getId()).contains(STAGE))
            deals.setStage(deal.getId(), STAGE, last, "출하증 확인 완료");
    }

    // ---- 화면 도우미 ----------------------------------------------------------
    /** 출하증 한 장 + 품목 줄 + 확인란 */
    public record Sheet(Shipment s, List<Delivery> items, List<Approval> line, int done, int total) {
        public String progress() { return done + "/" + total; }
        public boolean editable() { return !s.isFixed(); }
        public boolean deletable() { return !s.isFixed() && done == 0; }
    }

    public List<Sheet> sheets(Long dealId) {
        List<Sheet> out = new ArrayList<>();
        for (Shipment s : shipments(dealId)) {
            List<Approval> ln = line(s.getId());
            out.add(new Sheet(s, items(s.getId()), ln, (int) ln.stream().filter(Approval::isDone).count(),
                    ApprovalService.steps(TYPE)));
        }
        return out;
    }

    /** 출하증 확인 목록 한 줄 — 안건 + 출하증 한 장 */
    public record Board(Deal deal, Sheet sheet) {
        /** 다음에 체크할 사람 (확정이면 null) */
        public String nextRole() {
            return sheet.line().stream().filter(a -> !a.isDone()).map(Approval::getRoleName).findFirst().orElse(null);
        }
        public String itemsText() {
            List<Delivery> its = sheet.items();
            if (its.isEmpty()) return "";
            Delivery f = its.get(0);
            String s = String.join(" ", java.util.stream.Stream.of(f.getProduct(), f.getModel())
                    .filter(x -> x != null && !x.isBlank()).toList());
            return s + (its.size() > 1 ? " 외 " + (its.size() - 1) + "줄" : "");
        }
        public String tag() {
            if (sheet.s().isFixed()) return "ok";
            return deal.canApprove() ? "soon" : "late";
        }
    }

    /** 내자 모든 안건의 출하증 — 출하일 최근 순 */
    public List<Board> board() {
        List<Board> out = new ArrayList<>();
        for (Deal d : deals.all(kr.co.dss.biz.BizType.DM))
            for (Sheet x : sheets(d.getId())) out.add(new Board(d, x));
        out.sort(Comparator.comparing((Board b) -> b.sheet().s().getShipDate(), Comparator.nullsFirst(Comparator.naturalOrder()))
                .reversed());
        return out;
    }

    public static final List<String> BOARD_STATES = List.of("확인 대기", "확정", "전체");

    /** 출하증 확인 목록 — 걸러낸 줄과 위쪽 카드 숫자 */
    public record BoardResult(List<Board> rows, long waiting, long blocked, long fixed) {}

    /**
     * @param state    확인 대기(기본) · 확정 · 전체
     * @param role     다음 확인 차례 (빈 값이면 전체)
     * @param q        검색어 — 관리번호 · 고객사 · P.O · 납품자 · 품목(품명 · 모델 · S/N · 인수번호)
     * @param customer 고객사 코드 (빈 값이면 전체)
     */
    public BoardResult board(String state, String role, String q, String customer) {
        List<Board> all = board().stream()
                .filter(b -> customer == null || customer.isBlank() || customer.equals(b.deal().customerCode())).toList();
        String kw = q == null ? "" : q.trim().toLowerCase();
        List<Board> rows = all.stream()
                .filter(b -> switch (state == null ? "" : state) {
                    case "확정" -> b.sheet().s().isFixed();
                    case "전체" -> true;
                    default -> !b.sheet().s().isFixed();
                })
                .filter(b -> role == null || role.isBlank() || role.equals(b.nextRole()))
                .filter(b -> kw.isEmpty() || searchText(b).contains(kw))
                .toList();
        return new BoardResult(rows,
                all.stream().filter(b -> !b.sheet().s().isFixed()).count(),
                all.stream().filter(b -> !b.sheet().s().isFixed() && !b.deal().canApprove()).count(),
                all.stream().filter(b -> b.sheet().s().isFixed()).count());
    }

    private static String searchText(Board b) {
        StringBuilder sb = new StringBuilder();
        sb.append(b.deal().getDocNo()).append(' ').append(b.deal().customerName()).append(' ')
          .append(b.deal().getPoNo()).append(' ').append(b.sheet().s().getDeliverer()).append(' ');
        b.sheet().items().forEach(x -> sb.append(x.getProduct()).append(' ').append(x.getModel()).append(' ')
                .append(x.getSerialNo()).append(' ').append(x.getReceiptNo()).append(' '));
        return sb.toString().toLowerCase();
    }

    /** 출고처 후보 — 고객사 목록 */
    public List<Company> shipToChoices() { return master.companies("고객사"); }

    private static String t(String s) { return s == null ? null : (s.trim().isEmpty() ? null : s.trim()); }
    private static boolean isBlank(String s) { return s == null || s.isBlank(); }
}
