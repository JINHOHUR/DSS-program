package kr.co.dss.biz.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** 부속케이블 단가표 한 줄 — 품명 하나에 길이별 단가가 붙는다 */
@Entity
@Table(name = "biz_cable_price")
@Getter @Setter
public class CablePrice {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 200) private String name;          // 품명
    @Column(name = "drawing_no", length = 200) private String drawingNo;  // 도면번호
    @Column(length = 100) private String maker;                           // 구분 · 제작처
    @Column(length = 100) private String freq;                            // 발주 빈도수
    @Column(length = 300) private String note;                            // 비고
    @Column(nullable = false) private Integer sort = 0;
    /** 어디서 온 단가인가 — HTC(단가표 엑셀) · 용진일렉콤 … 엑셀을 다시 가져올 때 HTC 줄만 바꾼다 */
    @Column(nullable = false, length = 30) private String source = "HTC";
    @Column(name = "created_at") private LocalDateTime createdAt;
    @Column(name = "created_by", length = 50) private String createdBy;

    @OneToMany(mappedBy = "price", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("lenM asc")
    private List<CablePriceLen> lens = new ArrayList<>();

    /** 화면 · 선택 목록에 쓰는 이름 — "RF-SIG (KR16840YA601)" */
    public String label() {
        return drawingNo == null || drawingNo.isBlank() ? name : name + " (" + drawingNo + ")";
    }

    /** 그 길이의 단가 (표에 없으면 null) */
    public BigDecimal priceOf(BigDecimal lenM) {
        if (lenM == null) return null;
        for (CablePriceLen l : lens)
            if (l.getLenM() != null && l.getLenM().compareTo(lenM) == 0) return l.getUnitPrice();
        return null;
    }

    /** 단가표 엑셀에서 가져온 줄인가 (가져오기로 지워지는 줄) */
    public boolean isFromExcel() { return source == null || "HTC".equals(source); }

    public String sourceText() { return source == null || source.isBlank() ? "HTC" : source; }

    public String lenText() {
        StringBuilder sb = new StringBuilder();
        for (CablePriceLen l : lens) {
            if (sb.length() > 0) sb.append(" · ");
            sb.append(l.lenText());
        }
        return sb.toString();
    }
}
