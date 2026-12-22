package kr.co.dss.biz;

/** 업무 구분. 관리번호 접두사이자 화면·단계·자료방 분류의 기준. */
public enum BizType {
    FX("외자", "수입·중개 — 해외 제조사 ↔ 국내 고객사"),
    DM("내자", "국내 수리·납품·매출");

    public final String label;
    public final String desc;

    BizType(String label, String desc) { this.label = label; this.desc = desc; }

    public String code() { return name(); }
    public String label() { return label; }
    public String desc() { return desc; }
    public boolean isFx() { return this == FX; }
    public boolean isDm() { return this == DM; }

    public static BizType of(String s) {
        if (s == null) return FX;
        for (BizType b : values()) if (b.name().equalsIgnoreCase(s.trim()) || b.label.equals(s.trim())) return b;
        return FX;
    }
}
