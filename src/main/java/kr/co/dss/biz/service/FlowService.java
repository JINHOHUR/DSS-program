package kr.co.dss.biz.service;

import kr.co.dss.biz.BizType;
import kr.co.dss.biz.Stages;
import kr.co.dss.biz.domain.Deal;
import kr.co.dss.biz.domain.FlowEdge;
import kr.co.dss.biz.domain.FlowNode;
import kr.co.dss.biz.repo.Repos.FlowEdgeRepo;
import kr.co.dss.biz.repo.Repos.FlowNodeRepo;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/**
 * 업무 플로우차트 — 자유 배치 노드·연결선.
 * 구조는 업무구분별로 나뉘어 있지만 화면에 여는 것은 외자뿐이다(내자는 뺐다).
 * 내자를 다시 열려면 FlowController 의 경로 {biz:fx} 를 {biz:fx|dm} 으로 되돌리고 ONLY 를 지우면 된다.
 */
@Service
public class FlowService {
    private final FlowNodeRepo nodes;
    private final FlowEdgeRepo edges;
    private final DealService deals;

    public FlowService(FlowNodeRepo nodes, FlowEdgeRepo edges, DealService deals) {
        this.nodes = nodes; this.edges = edges; this.deals = deals;
    }

    /** 플로우차트는 외자만 쓴다 (내자는 화면에서 뺐다) */
    public static final BizType ONLY = BizType.FX;

    @Bean
    ApplicationRunner seedFlow() {
        return a -> { if (nodes.countByBizType(ONLY) == 0) reset(ONLY); };
    }

    public List<FlowNode> nodes(BizType biz) { return nodes.findByBizTypeOrderBySeqAscIdAsc(biz); }

    /** 그 업무구분의 노드에 걸린 연결선만 */
    public List<FlowEdge> edges(BizType biz) {
        Set<Long> ids = new HashSet<>();
        for (FlowNode n : nodes(biz)) ids.add(n.getId());
        List<FlowEdge> out = new ArrayList<>();
        for (FlowEdge e : edges.findAllByOrderByIdAsc())
            if (ids.contains(e.getSrc()) && ids.contains(e.getDst())) out.add(e);
        return out;
    }

    public Optional<FlowNode> node(Long id) { return nodes.findById(id); }

    /** 기본 단계 + 순서 연결선으로 되돌린다 (외자 0~8 / 내자 0~2) */
    @Transactional
    public void reset(BizType biz) {
        for (FlowEdge e : edges(biz)) edges.delete(e);
        for (FlowNode n : nodes(biz)) nodes.delete(n);
        List<FlowNode> saved = new ArrayList<>();
        for (Stages.Stage s : Stages.of(biz)) {
            FlowNode n = new FlowNode();
            n.setBizType(biz);
            n.setSeq(s.no() * 10); n.setTitle(s.no() + ". " + s.name()); n.setDescr(s.desc());
            n.setTip(s.tip()); n.setStore(s.store()); n.setFolder(""); n.setStageNo(s.no());
            n.setX(60 + (s.no() % 3) * 300); n.setY(50 + (s.no() / 3) * 160); n.setShape("box"); n.setColor("");
            saved.add(nodes.save(n));
        }
        for (int i = 0; i + 1 < saved.size(); i++) {
            FlowEdge e = new FlowEdge(); e.setSrc(saved.get(i).getId()); e.setDst(saved.get(i + 1).getId()); e.setLabel("");
            edges.save(e);
        }
    }

    @Transactional
    public FlowNode save(BizType biz, FlowNode in) {
        FlowNode n = in.getId() == null ? new FlowNode() : nodes.findById(in.getId()).orElseGet(FlowNode::new);
        if (n.getId() == null) {
            n.setBizType(biz);
            int[] spot = freeSpot(biz);
            n.setX(spot[0]); n.setY(spot[1]);
            n.setSeq(nodes(biz).stream().mapToInt(x -> x.getSeq() == null ? 0 : x.getSeq()).max().orElse(0) + 10);
        }
        n.setTitle(nz(in.getTitle())); n.setDescr(nz(in.getDescr())); n.setTip(nz(in.getTip()));
        n.setStore(nz(in.getStore())); n.setFolder(nz(in.getFolder()));
        n.setStageNo(in.getStageNo() == null ? -1 : in.getStageNo());
        n.setShape(in.getShape() == null || in.getShape().isBlank() ? "box" : in.getShape());
        n.setColor(nz(in.getColor()));
        if (in.getX() != null && in.getId() != null) n.setX(in.getX());
        if (in.getY() != null && in.getId() != null) n.setY(in.getY());
        return nodes.save(n);
    }

    @Transactional
    public void setPos(Long id, int x, int y) {
        nodes.findById(id).ifPresent(n -> { n.setX(Math.max(0, x)); n.setY(Math.max(0, y)); nodes.save(n); });
    }

    @Transactional
    public void deleteNode(Long id) { edges.deleteBySrcOrDst(id, id); nodes.deleteById(id); }

    @Transactional
    public FlowEdge addEdge(Long src, Long dst) {
        if (src.equals(dst)) return null;
        Optional<FlowEdge> dup = edges.findBySrcAndDst(src, dst);
        if (dup.isPresent()) return dup.get();
        FlowEdge e = new FlowEdge(); e.setSrc(src); e.setDst(dst); e.setLabel("");
        return edges.save(e);
    }
    @Transactional public void deleteEdge(Long id) { edges.deleteById(id); }
    @Transactional
    public void setEdgeLabel(Long id, String label) {
        edges.findById(id).ifPresent(e -> { e.setLabel(nz(label)); edges.save(e); });
    }

    @Transactional
    public void autoLayout(BizType biz) {
        int i = 0;
        for (FlowNode n : nodes(biz)) { n.setX(60 + (i % 3) * 300); n.setY(50 + (i / 3) * 160); nodes.save(n); i++; }
    }

    /** 단계별 '지금 그 단계에 있는' 진행중 안건 수 */
    public Map<Integer, Integer> stageCounts(BizType biz) {
        Map<Integer, Integer> out = new HashMap<>();
        for (Deal d : deals.all(biz)) {
            if (!"진행중".equals(d.getStatus())) continue;
            Integer nxt = deals.progress(d).next();
            if (nxt != null) out.merge(nxt, 1, Integer::sum);
        }
        return out;
    }

    /** 그 단계에 머물러 있는 진행중 안건 */
    public List<Deal> dealsAtStage(BizType biz, int stageNo) {
        List<Deal> out = new ArrayList<>();
        for (Deal d : deals.all(biz)) {
            if (!"진행중".equals(d.getStatus())) continue;
            Integer nxt = deals.progress(d).next();
            if (nxt != null && nxt == stageNo) out.add(d);
        }
        return out;
    }

    private int[] freeSpot(BizType biz) {
        List<FlowNode> ns = nodes(biz);
        for (int r = 0; r < 40; r++) for (int c = 0; c < 4; c++) {
            int x = 60 + c * 300, y = 50 + r * 160;
            boolean clash = false;
            for (FlowNode n : ns) if (Math.abs(n.getX() - x) <= 40 && Math.abs(n.getY() - y) <= 40) { clash = true; break; }
            if (!clash) return new int[]{x, y};
        }
        return new int[]{60, 50};
    }
    private static String nz(String s) { return s == null ? "" : s; }
}
