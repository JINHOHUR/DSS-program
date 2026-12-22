package kr.co.dss.biz.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

/**
 * 자료방 폴더 ↔ 업무구분 매핑.
 * 실제 파일은 옮기지 않고, 이 표로 화면에서만 내자/외자를 나눠 보여준다.
 * path 는 자료방 루트 기준 상대경로. 하위 폴더는 가장 긴 상위 경로의 구분을 물려받는다.
 */
@Entity
@Table(name = "com_archive_map")
@Getter @Setter
public class ArchiveMap {
    @Id
    @Column(length = 300)
    private String path;

    /** FX(외자) / DM(내자) / CM(공통) */
    @Column(name = "biz_type", nullable = false, length = 2)
    private String bizType;

    @Column(length = 200)
    private String note;

    public ArchiveMap() {}
    public ArchiveMap(String path, String bizType, String note) {
        this.path = path; this.bizType = bizType; this.note = note;
    }

    public String label() {
        return switch (bizType == null ? "" : bizType) {
            case "FX" -> "외자"; case "DM" -> "내자"; default -> "공통";
        };
    }
}
