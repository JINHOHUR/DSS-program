-- =====================================================================
-- DSS 내자·외자 업무 모듈 — V11 (mariadb)
--  국내 발주 대장 — 「2026 - 국내발주 부품목록.xlsx」 형식을 옮긴다.
--  안건과 상관없는 발주(소모품 · 교정 · 운송비 등)도 담는다.
--  구분 A 케이블 관련 · B 그 외 · C 수리소용(기기 교정 등) · D 기타 · E 운송건
-- =====================================================================

CREATE TABLE biz_order (
  id             BIGINT AUTO_INCREMENT PRIMARY KEY,
  order_no       VARCHAR(50),                          -- DSS 발주서 번호 (예: DSS2026PO-0118)
  order_date     DATE,                                 -- 발주일
  category       VARCHAR(2),                           -- 구분 A~E
  vendor_name    VARCHAR(100),                         -- 제작사 · 구매처
  orderer        VARCHAR(50),                          -- 발주자
  need_date      DATE,                                 -- 희망 납기일
  arrival_date   DATE,                                 -- DSS 도착일
  note           VARCHAR(1000),                        -- 비고
  tax_date       DATE,                                 -- 세금계산서 발행일
  remit_date     DATE,                                 -- 송금일
  customer_name  VARCHAR(100),                         -- 고객사
  quote_no       VARCHAR(50),                          -- DSS 견적서
  customer_po    VARCHAR(50),                          -- 설비사(고객사) PO
  deal_no        VARCHAR(20),                          -- 관련 안건 관리번호
  created_at     TIMESTAMP,
  created_by     VARCHAR(50),
  updated_at     TIMESTAMP,
  updated_by     VARCHAR(50),
  deleted_at     TIMESTAMP
);
CREATE INDEX ix_biz_order_date ON biz_order (order_date);

CREATE TABLE biz_order_item (
  id             BIGINT AUTO_INCREMENT PRIMARY KEY,
  order_id       BIGINT       NOT NULL,
  seq            INT          NOT NULL DEFAULT 0,
  product        VARCHAR(300),                         -- 제품명 · 제품번호
  qty_num        DECIMAL(12,2),
  qty_unit       VARCHAR(10),
  unit_price     DECIMAL(18,2),                        -- 단가
  amount         DECIMAL(18,2),                        -- 금액 (VAT 별도)
  CONSTRAINT fk_biz_order_item FOREIGN KEY (order_id) REFERENCES biz_order (id)
);
CREATE INDEX ix_biz_order_item ON biz_order_item (order_id);