-- =====================================================================
-- DSS 내자·외자 업무 모듈 — V3 (mariadb)
--  내자를 '발주'와 '납품' 두 항목으로 줄이고, 발주에도 결재선을 붙인다.
--  발주 = DSS → 외주처 (부품 구매 · 가공 외주). 돈이 나가는 건이라 결재를 받는다.
--
--  biz_deal 의 세금계산서·입금 칸(tax_invoice_no, tax_invoice_date, payment_date)은
--  프로그램에서 완전히 뺐다. 컬럼은 지우지 않고 그대로 둔다 —
--  쓰지 않는 컬럼은 무시되고, 나중에 회계 모듈을 붙일 때 되살릴 수 있다.
-- =====================================================================

CREATE TABLE biz_purchase (
  id             BIGINT AUTO_INCREMENT PRIMARY KEY,
  deal_id        BIGINT       NOT NULL,
  seq            INT          NOT NULL DEFAULT 0,
  purchase_date  DATE,                                 -- 발주일자
  purchase_no    VARCHAR(50),                          -- 발주번호 (예: DSS KPO26-10)
  vendor_code    VARCHAR(20),                          -- 외주처 · 구매처
  product        VARCHAR(200),                         -- 품명
  spec           VARCHAR(200),                         -- 규격 · 사양
  qty_num        DECIMAL(12,2),
  qty_unit       VARCHAR(10),
  unit_price     DECIMAL(18,2),                        -- 단가
  amount         DECIMAL(18,2),                        -- 금액
  currency       CHAR(3)      DEFAULT 'KRW',
  due_date       DATE,                                 -- 입고 요청일
  kind           VARCHAR(20),                          -- 부품 / 가공 / 외주 / 기타
  status         VARCHAR(10)  NOT NULL DEFAULT '작성중', -- 작성중 / 결재중 / 확정
  note           VARCHAR(300),
  created_at     TIMESTAMP,
  created_by     VARCHAR(50),
  updated_at     TIMESTAMP,
  updated_by     VARCHAR(50),
  CONSTRAINT fk_biz_purchase_deal FOREIGN KEY (deal_id) REFERENCES biz_deal (id)
);
CREATE INDEX ix_biz_purchase_deal ON biz_purchase (deal_id);

-- 발주 구분 선택 목록
INSERT INTO com_code (category, code_value, sort) VALUES ('biz.발주구분', '부품', 0);
INSERT INTO com_code (category, code_value, sort) VALUES ('biz.발주구분', '가공', 1);
INSERT INTO com_code (category, code_value, sort) VALUES ('biz.발주구분', '외주', 2);
INSERT INTO com_code (category, code_value, sort) VALUES ('biz.발주구분', '기타', 3);

-- 내자에서 뺀 설정값 정리 (세금계산서 후 입금 기준 · 월 마감 확인일)
DELETE FROM biz_setting WHERE skey IN ('payment_due', 'closing_day');
