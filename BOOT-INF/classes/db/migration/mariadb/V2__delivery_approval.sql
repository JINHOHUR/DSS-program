-- =====================================================================
-- DSS 내자·외자 업무 모듈 — V2 (mariadb)
--  · 내자 P.O 발행 완료 등록 + 견적서/발주서 파일 등록
--  · 납품 등록 (납품일자·인수번호·제품명·L/N·S/N·수량·출고처·유무상)
--  · 결재선 5단계 (담당 · 대리 · 과장 · 부장 · 대표)
-- =====================================================================

-- 안건: P.O 발행 여부와 근거 문서
ALTER TABLE biz_deal ADD COLUMN po_issued  CHAR(1) DEFAULT 'N';
ALTER TABLE biz_deal ADD COLUMN po_file    VARCHAR(300);
ALTER TABLE biz_deal ADD COLUMN quote_no   VARCHAR(50);
ALTER TABLE biz_deal ADD COLUMN quote_date DATE;
ALTER TABLE biz_deal ADD COLUMN quote_file VARCHAR(300);

-- 납품 등록. 한 안건에 여러 건(품목별)을 넣을 수 있다.
CREATE TABLE biz_delivery (
  id             BIGINT AUTO_INCREMENT PRIMARY KEY,
  deal_id        BIGINT       NOT NULL,
  seq            INT          NOT NULL DEFAULT 0,
  delivery_date  DATE,                                 -- 납품일자
  receipt_no     VARCHAR(50),                          -- 인수번호
  product        VARCHAR(200),                         -- 제품명
  lot_no         VARCHAR(50),                          -- L/N
  serial_no      VARCHAR(50),                          -- S/N
  qty_num        DECIMAL(12,2),
  qty_unit       VARCHAR(10),
  ship_to_code   VARCHAR(20),                          -- 출고처 (발주서상 고객사)
  charge_type    VARCHAR(10)  NOT NULL DEFAULT '유상',  -- 유상 / 무상
  status         VARCHAR(10)  NOT NULL DEFAULT '작성중', -- 작성중 / 결재중 / 확정
  note           VARCHAR(300),
  created_at     TIMESTAMP,
  created_by     VARCHAR(50),
  updated_at     TIMESTAMP,
  updated_by     VARCHAR(50),
  CONSTRAINT fk_biz_delivery_deal FOREIGN KEY (deal_id) REFERENCES biz_deal (id)
);
CREATE INDEX ix_biz_delivery_deal ON biz_delivery (deal_id);

-- 결재선. 아래 단계가 끝나야 위 단계를 찍을 수 있다.
CREATE TABLE biz_approval (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  target_type   VARCHAR(20) NOT NULL,                  -- DELIVERY
  target_id     BIGINT      NOT NULL,
  step_no       INT         NOT NULL,                  -- 0 담당 · 1 대리 · 2 과장 · 3 부장 · 4 대표
  role_name     VARCHAR(20) NOT NULL,
  approver      VARCHAR(50),                           -- 로그인ID
  approver_name VARCHAR(50),
  approved_at   TIMESTAMP,
  memo          VARCHAR(200),
  CONSTRAINT uq_biz_approval UNIQUE (target_type, target_id, step_no)
);
CREATE INDEX ix_biz_approval_target ON biz_approval (target_type, target_id);

-- 내자 문서를 올릴 자료방 기본 폴더
INSERT INTO biz_setting (skey, sval) VALUES ('dm_quote_folder', '04. 견적/002_내자견적서');
INSERT INTO biz_setting (skey, sval) VALUES ('dm_po_folder',    '05. 수주_PO/002_내자 수주');
