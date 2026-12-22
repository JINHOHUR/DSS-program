-- =====================================================================
-- DSS 내자·외자 업무 모듈 — V15 (mariadb)
--  CS 재고 관리 — AS센터 「RF SYSTEM Cable 및 부품.xlsx」 를 옮긴다.
--  cs_item : 품목 한 줄 (분류 · 모델/품명 · 품번 · 길이/규격 · 제조사 · 현재 수량 · 안전재고 …)
--  cs_move : 입고 · 출고 · 조정(실사) · 등록 이력 — 수량이 바뀔 때마다 한 줄씩 남는다
-- =====================================================================

CREATE TABLE cs_item (
  id           BIGINT AUTO_INCREMENT PRIMARY KEY,
  category     VARCHAR(50)  NOT NULL,                 -- 분류 (RF 부속 Cable · RF SYSTEM 부품 · 동축케이블 …)
  name         VARCHAR(200) NOT NULL,                 -- 모델 / 품명
  part_no      VARCHAR(100),                          -- 품번 · 관리번호
  spec         VARCHAR(200),                          -- 길이 · 규격
  maker        VARCHAR(100),                          -- 제조사
  unit         VARCHAR(10),                           -- 개 · ea · set
  qty          DECIMAL(12,2),                         -- 현재 수량 (NULL = 수량 미확인, 예: 多)
  min_qty      DECIMAL(12,2),                         -- 안전재고 — 이보다 적으면 '부족'
  owner        VARCHAR(50),                           -- 소유 · 구분 (ICD · INVENIA · JUSUNG · 기타 · 고장)
  serial_no    VARCHAR(100),                          -- S/N (동축케이블 등 낱개 관리)
  location     VARCHAR(100),                          -- 보관 위치
  note         VARCHAR(500),
  sort         INT          NOT NULL DEFAULT 0,
  created_at   TIMESTAMP,
  created_by   VARCHAR(50),
  updated_at   TIMESTAMP,
  updated_by   VARCHAR(50),
  deleted_at   TIMESTAMP
);
CREATE INDEX ix_cs_item_cat ON cs_item (category);

CREATE TABLE cs_move (
  id           BIGINT AUTO_INCREMENT PRIMARY KEY,
  item_id      BIGINT       NOT NULL,
  move_date    DATE         NOT NULL,
  kind         VARCHAR(10)  NOT NULL,                 -- 입고 · 출고 · 조정 · 등록
  qty          DECIMAL(12,2) NOT NULL,                -- 바뀐 양 (+ 늘어남 / − 줄어듦)
  before_qty   DECIMAL(12,2),
  after_qty    DECIMAL(12,2),
  partner      VARCHAR(100),                          -- 거래처 · 고객사 · 사이트
  deal_no      VARCHAR(30),                           -- 관련 안건 · 발주 번호
  memo         VARCHAR(300),
  created_at   TIMESTAMP,
  created_by   VARCHAR(50),
  CONSTRAINT fk_cs_move_item FOREIGN KEY (item_id) REFERENCES cs_item (id)
);
CREATE INDEX ix_cs_move_item ON cs_move (item_id);
CREATE INDEX ix_cs_move_date ON cs_move (move_date);