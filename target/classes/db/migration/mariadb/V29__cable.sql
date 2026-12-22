-- =====================================================================
-- DSS 내자·외자 업무 모듈 — V29 (mariadb)
--  케이블 발주 진행 — 고객 요청을 받아 견적을 내고, 고객 P.O 를 받아 제작사에 발주하고,
--  입고·검사 후 납품·정산까지 6단계로 관리한다. 관리 번호는 「케이블 견적번호」.
--  단계는 각 단계의 날짜가 채워지면 자동으로 올라간다 (따로 단계 칸을 두지 않는다).
--  제작사 발주는 국내 발주 대장(biz_order)의 건을 연결해 쓴다 (발주서 · 결재는 그쪽 그대로).
-- =====================================================================

CREATE TABLE biz_cable (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  quote_no      VARCHAR(60) NOT NULL,                -- 케이블 견적번호 (관리 번호)
  status        VARCHAR(10) NOT NULL DEFAULT '진행중', -- 진행중 · 보류 · 완료 · 취소
  -- 0 요청 · 사양 접수
  request_date  DATE,
  customer      VARCHAR(100),
  site          VARCHAR(100),
  product       VARCHAR(200),                        -- 품명 (동축케이블 · Interface Cable …)
  spec          VARCHAR(300),                        -- 사양 (길이 · 커넥터 · 도면)
  qty_num       DECIMAL(12,2),
  qty_unit      VARCHAR(20),
  need_date     DATE,                                -- 고객 필요시기
  -- 1 견적 제출
  quote_date    DATE,
  quote_amount  DECIMAL(18,2),
  -- 2 고객 P.O 수령
  po_no         VARCHAR(60),
  po_date       DATE,
  order_amount  DECIMAL(18,2),                       -- 수주금액
  -- 3 제작사 발주 (국내 발주 대장 연결)
  order_id      BIGINT,                              -- biz_order.id
  vendor_name   VARCHAR(100),                        -- 제작사 (연결 전에도 적어 둘 수 있다)
  order_date    DATE,
  -- 4 입고 · 검사
  arrival_date  DATE,
  arrival_qty   DECIMAL(12,2),
  check_note    VARCHAR(300),
  -- 5 납품 · 정산
  delivery_date DATE,
  tax_date      DATE,
  -- 공통
  owner         VARCHAR(50),
  note          VARCHAR(500),
  created_at    TIMESTAMP,
  created_by    VARCHAR(50),
  updated_at    TIMESTAMP,
  updated_by    VARCHAR(50),
  deleted_at    TIMESTAMP
);
CREATE INDEX ix_biz_cable_quote ON biz_cable (quote_no);
CREATE INDEX ix_biz_cable_cust ON biz_cable (customer);
CREATE INDEX ix_biz_cable_order ON biz_cable (order_id);
