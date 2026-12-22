-- =====================================================================
-- DSS 내자·외자 업무 모듈 — V7 (mariadb)
--  내자 납품을 회사 출하증(出荷証) 양식으로 바꾼다.
--  · biz_shipment : 출하증 한 장 (날짜 · 특이사항 · 납품자 · 상태)
--  · biz_delivery : 출하증의 품목 줄. 모델 · 발주번호 칸을 더하고 shipment_id 로 출하증에 묶는다
--  · 확인란(biz_approval, target_type = 'SHIPMENT') : 수리소 담당 · 납품담당 · 차장 · 부장 · 대표이사
--  기존 납품 줄은 한 줄당 출하증 한 장으로 옮기고, 그 줄의 결재 기록도 출하증 확인으로 옮긴다.
-- =====================================================================

CREATE TABLE biz_shipment (
  id                  BIGINT AUTO_INCREMENT PRIMARY KEY,
  deal_id             BIGINT       NOT NULL,
  seq                 INT          NOT NULL DEFAULT 0,
  ship_date           DATE,                                  -- 출하(납품) 일자
  remark              VARCHAR(1000),                         -- 특이사항
  deliverer           VARCHAR(50),                           -- 납품자
  status              VARCHAR(10)  NOT NULL DEFAULT '작성중', -- 작성중 / 결재중(화면: 확인중) / 확정
  legacy_delivery_id  BIGINT,                                -- V7 이관용 (옛 납품 줄 id)
  created_at          TIMESTAMP,
  created_by          VARCHAR(50),
  updated_at          TIMESTAMP,
  updated_by          VARCHAR(50),
  CONSTRAINT fk_biz_shipment_deal FOREIGN KEY (deal_id) REFERENCES biz_deal (id)
);
CREATE INDEX ix_biz_shipment_deal ON biz_shipment (deal_id);

ALTER TABLE biz_delivery ADD COLUMN shipment_id BIGINT;
ALTER TABLE biz_delivery ADD COLUMN model       VARCHAR(200);  -- 모델
ALTER TABLE biz_delivery ADD COLUMN order_no    VARCHAR(50);   -- 발주번호
CREATE INDEX ix_biz_delivery_shipment ON biz_delivery (shipment_id);

-- 기존 납품 줄 → 한 줄당 출하증 한 장
INSERT INTO biz_shipment (deal_id, seq, ship_date, remark, status, legacy_delivery_id, created_at, created_by, updated_at, updated_by)
SELECT deal_id, seq, delivery_date, note, status, id, created_at, created_by, updated_at, updated_by
  FROM biz_delivery;
UPDATE biz_delivery
   SET shipment_id = (SELECT s.id FROM biz_shipment s WHERE s.legacy_delivery_id = biz_delivery.id);

-- 납품 줄의 결재 기록 → 출하증 확인 (구분과 대상을 한 번에 바꿔 겹침을 피한다)
UPDATE biz_approval
   SET target_type = 'SHIPMENT',
       target_id   = (SELECT s.id FROM biz_shipment s WHERE s.legacy_delivery_id = biz_approval.target_id),
       role_name   = CASE step_no WHEN 0 THEN '수리소 담당' WHEN 1 THEN '납품담당' WHEN 2 THEN '차장'
                                  WHEN 3 THEN '부장' ELSE '대표이사' END
 WHERE target_type = 'DELIVERY';

-- 출하증 품명 선택 목록 (양식의 RFG / MB / CABLE)
INSERT INTO com_code (category, code_value, sort) VALUES ('biz.출하품명', 'RFG', 0);
INSERT INTO com_code (category, code_value, sort) VALUES ('biz.출하품명', 'MB', 1);
INSERT INTO com_code (category, code_value, sort) VALUES ('biz.출하품명', 'CABLE', 2);
