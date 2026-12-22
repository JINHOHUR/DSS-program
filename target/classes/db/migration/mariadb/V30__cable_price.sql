-- =====================================================================
-- DSS 내자·외자 업무 모듈 — V30 (mariadb)
--  부속케이블 단가표 — 「(주)HTC_ DSS _ 부속케이블 단가표」 엑셀을 그대로 옮긴다.
--  품명마다 길이별 단가를 두고, 발주서 품목 줄에서 품명을 고르고 길이를 적으면 단가가 채워진다.
--  단가표는 [엑셀에서 가져오기] 로 통째로 바꾼다 (지난 표는 지우고 새로 넣는다).
-- =====================================================================

CREATE TABLE biz_cable_price (
  id          BIGINT AUTO_INCREMENT PRIMARY KEY,
  name        VARCHAR(200) NOT NULL,                -- 품명 (엑셀 B열)
  drawing_no  VARCHAR(200),                         -- 도면번호 (C열)
  maker       VARCHAR(100),                         -- 구분 · 제작처 (D열: 신규 단가 · HTC 제작 · 일산전선 …)
  freq        VARCHAR(100),                         -- 발주 빈도수 (U열)
  note        VARCHAR(300),                         -- 비고 (V열)
  sort        INT NOT NULL DEFAULT 0,
  created_at  TIMESTAMP,
  created_by  VARCHAR(50)
);
CREATE INDEX ix_biz_cable_price_name ON biz_cable_price (name);

CREATE TABLE biz_cable_price_len (
  id          BIGINT AUTO_INCREMENT PRIMARY KEY,
  price_id    BIGINT NOT NULL,                      -- biz_cable_price.id
  len_m       DECIMAL(10,2) NOT NULL,               -- 길이 (m)
  unit_price  DECIMAL(18,2) NOT NULL                -- 그 길이의 단가 (VAT 별도)
);
CREATE INDEX ix_biz_cable_price_len ON biz_cable_price_len (price_id, len_m);

-- 발주 품목 줄에 길이(m) 를 남겨 둔다 — 다시 열 때 길이 칸을 복원하고 단가를 다시 찾는다
ALTER TABLE biz_order_item ADD COLUMN len_m DECIMAL(10,2);
