-- =====================================================================
-- DSS 내자·외자 업무 모듈 — 초기 스키마 (mariadb)
-- 규약: 공통 com_*, 영업(내자·외자) biz_*. 모든 업무 테이블에 감사 컬럼.
--       한 테이블에 biz_type(FX 외자 / DM 내자)로 구분한다.
-- =====================================================================

CREATE TABLE com_company (
  code        VARCHAR(20)  NOT NULL PRIMARY KEY,
  name        VARCHAR(100) NOT NULL,
  short_name  VARCHAR(50),
  kind        VARCHAR(20)  NOT NULL,          -- 고객사 / 최종고객사 / 공급사 / 외주처 / 기타
  biz_no      VARCHAR(20),
  active      CHAR(1)      NOT NULL DEFAULT 'Y',
  sort        INT          NOT NULL DEFAULT 0
);

CREATE TABLE com_code (
  id         BIGINT AUTO_INCREMENT PRIMARY KEY,
  category   VARCHAR(50)  NOT NULL,           -- 예: biz.구분, com.통화
  code_value VARCHAR(100) NOT NULL,
  sort       INT          NOT NULL DEFAULT 0,
  CONSTRAINT uq_com_code UNIQUE (category, code_value)
);

-- 자료방 폴더 ↔ 업무구분. 파일은 옮기지 않고 화면에서만 나눠 본다.
CREATE TABLE com_archive_map (
  path      VARCHAR(300) NOT NULL PRIMARY KEY,
  biz_type  VARCHAR(2)   NOT NULL,            -- FX 외자 / DM 내자 / CM 공통
  note      VARCHAR(200)
);

CREATE TABLE biz_setting (
  skey  VARCHAR(50)  NOT NULL PRIMARY KEY,
  sval  VARCHAR(500)
);

-- 외자 전용: 고객사별 신용장 기한 규칙
CREATE TABLE biz_lc_rule (
  company_code  VARCHAR(20) NOT NULL PRIMARY KEY,
  ship_days     INT NOT NULL,
  expiry_days   INT NOT NULL
);

CREATE TABLE biz_deal (
  id               BIGINT AUTO_INCREMENT PRIMARY KEY,
  biz_type         VARCHAR(2)   NOT NULL DEFAULT 'FX',   -- FX 외자 / DM 내자
  doc_no           VARCHAR(20)  NOT NULL,
  ref_no           VARCHAR(20),
  status           VARCHAR(10)  NOT NULL DEFAULT '진행중',
  customer_code    VARCHAR(20),
  customer_pic     VARCHAR(50),
  end_user_code    VARCHAR(20),                          -- 외자: 최종고객사
  vendor_code      VARCHAR(20),                          -- 내자: 외주처
  site             VARCHAR(100),
  model            VARCHAR(200),
  qty_num          DECIMAL(12,2),
  qty_unit         VARCHAR(10),
  kind             VARCHAR(20),
  need_date        DATE,
  po_no            VARCHAR(50),
  po_date          DATE,
  -- 외자 전용
  debit_no         VARCHAR(50),
  offer_no         VARCHAR(50),
  fca_date         DATE,
  latest_shipment  DATE,
  expiry_date      DATE,
  lc_no            VARCHAR(50),
  lc_request_date  DATE,
  lc_open_date     DATE,
  lc_bank          VARCHAR(50),
  lc_amend         VARCHAR(500),
  comm_rate        DECIMAL(5,2),
  comm_amount      DECIMAL(18,2),
  comm_invoice_no  VARCHAR(100),
  comm_billed      DATE,
  comm_received    DATE,
  -- 내자 전용
  purchase_no      VARCHAR(50),
  purchase_date    DATE,
  delivery_date    DATE,
  tax_invoice_no   VARCHAR(50),
  tax_invoice_date DATE,
  payment_date     DATE,
  -- 공통
  amount           DECIMAL(18,2),
  currency         CHAR(3),
  note             TEXT,
  archive_dir      VARCHAR(300),
  owner            VARCHAR(50),
  created_at       TIMESTAMP,
  created_by       VARCHAR(50),
  updated_at       TIMESTAMP,
  updated_by       VARCHAR(50),
  deleted_at       TIMESTAMP,
  CONSTRAINT uq_biz_deal_doc_no UNIQUE (doc_no)
);
CREATE INDEX ix_biz_deal_type   ON biz_deal (biz_type);
CREATE INDEX ix_biz_deal_status ON biz_deal (status);
CREATE INDEX ix_biz_deal_cust   ON biz_deal (customer_code);

CREATE TABLE biz_stage_log (
  id         BIGINT AUTO_INCREMENT PRIMARY KEY,
  deal_id    BIGINT NOT NULL,
  stage_no   INT    NOT NULL,
  done_date  DATE,
  memo       VARCHAR(300),
  CONSTRAINT uq_biz_stage UNIQUE (deal_id, stage_no),
  CONSTRAINT fk_biz_stage_deal FOREIGN KEY (deal_id) REFERENCES biz_deal (id)
);

-- 업무 플로우차트 (업무구분별로 따로 그린다)
CREATE TABLE biz_flow_node (
  id        BIGINT AUTO_INCREMENT PRIMARY KEY,
  biz_type  VARCHAR(2) NOT NULL DEFAULT 'FX',
  seq       INT,
  title     VARCHAR(100),
  descr     TEXT,
  tip       VARCHAR(500),
  store     VARCHAR(100),
  folder    VARCHAR(300),
  stage_no  INT,
  x         INT,
  y         INT,
  shape     VARCHAR(10),
  color     VARCHAR(10)
);

CREATE TABLE biz_flow_edge (
  id     BIGINT AUTO_INCREMENT PRIMARY KEY,
  src    BIGINT NOT NULL,
  dst    BIGINT NOT NULL,
  label  VARCHAR(50)
);

-- ---------------------------------------------------------------- 기본값
INSERT INTO biz_setting (skey, sval) VALUES
  ('company', '㈜디에스에스'),
  ('ship_days', '14'),
  ('expiry_days', '28'),
  ('lc_lead', '7'),
  ('comm_due', '30'),
  ('horizon', '21'),
  ('payment_due', '45'),
  ('closing_day', '20'),
  ('archive_path', '');

INSERT INTO com_code (category, code_value, sort) VALUES
  ('biz.구분', '일반', 0),
  ('biz.구분', '예비기', 1),
  ('biz.구분', '케이블', 2),
  ('biz.구분', '부품', 3),
  ('biz.구분', '수리', 4),
  ('biz.구분', '기타', 5),
  ('com.통화', 'JPY', 0),
  ('com.통화', 'USD', 1),
  ('com.통화', 'KRW', 2),
  ('com.통화', 'EUR', 3),
  ('biz.수량단위', 'CH', 0),
  ('biz.수량단위', 'SET', 1),
  ('biz.수량단위', 'EA', 2),
  ('biz.수량단위', 'Unit', 3),
  ('biz.수량단위', '식', 4);

INSERT INTO com_company (code, name, short_name, kind, sort) VALUES
  ('ICD', '㈜아이씨디', 'ICD', '고객사', 0),
  ('INV', '인베니아㈜', '인베니아', '고객사', 1),
  ('WIPS', '원익아이피에스㈜', '원익IPS', '고객사', 2),
  ('JUS', '주성엔지니어링㈜', '주성', '고객사', 3),
  ('DWC', '동우화인켐㈜', '동우', '고객사', 4),
  ('SJP', '세진프리시젼', '세진', '고객사', 5),
  ('KYS', '교산제작소', 'Kyosan', '공급사', 0),
  ('SDC', 'SDC', 'SDC', '최종고객사', 0),
  ('LGD', 'LGD', 'LGD', '최종고객사', 1),
  ('BOE', 'BOE', 'BOE', '최종고객사', 2),
  ('CSOT', 'CSOT', 'CSOT', '최종고객사', 3),
  ('VSN', 'VISIONOX', 'VISIONOX', '최종고객사', 4),
  ('HKC', 'HKC', 'HKC', '최종고객사', 5),
  ('TMA', 'Tianma', 'Tianma', '최종고객사', 6),
  ('SHP', '샤프', '샤프', '최종고객사', 7),
  ('ABS', 'ABSOLICS', 'ABSOLICS', '최종고객사', 8),
  ('EDO', 'EDO', 'EDO', '최종고객사', 9);

-- 엑셀 'OfferSheet 송부' 시트: 아이씨디는 +1주 / +2주
INSERT INTO biz_lc_rule (company_code, ship_days, expiry_days) VALUES ('ICD', 7, 14);

-- 자료방 폴더 분류 (실제 폴더를 훑어 판정한 결과. 설정 화면에서 바꿀 수 있다)
INSERT INTO com_archive_map (path, biz_type, note) VALUES
  ('01. 프로젝트별 관리', 'FX', '외자 프로젝트별 자료'),
  ('02. 마케팅', 'FX', '해외 제조사 제품 마케팅'),
  ('03. forecast', 'CM', '내자·외자 공통 수요 예측'),
  ('04. 견적', 'CM', '하위에서 외자/내자로 나뉨'),
  ('04. 견적/001_외자견적서', 'FX', '외자 견적서'),
  ('04. 견적/002_내자견적서', 'DM', '내자 견적서'),
  ('05. 수주_PO', 'CM', '하위에서 외자/내자로 나뉨'),
  ('05. 수주_PO/001_외자 수주', 'FX', '고객사 → DSS 외자 발주서'),
  ('05. 수주_PO/002_내자 수주', 'DM', '내자 수주(수리 및 납품)'),
  ('06. 발주', 'CM', '하위에서 외자/내자로 나뉨'),
  ('06. 발주/001_외자 발주', 'FX', 'DSS → 해외 제조사 발주'),
  ('06. 발주/002_외자 부품 및 기타 발주', 'FX', '외자 부품 발주'),
  ('06. 발주/003_내자 부품 및 기타 발주', 'DM', '국내 부품·가공 외주 발주(KPO)'),
  ('07. 납기', 'CM', '하위에서 외자/내자로 나뉨'),
  ('07. 납기/001_외자 납기', 'FX', '외자 납기'),
  ('07. 납기/002_내자 납기', 'DM', '내자 납기'),
  ('08. 선적(Shipping)', 'FX', '선적서류 — 외자 전용'),
  ('09. 통관(Customs)', 'FX', '통관·원산지증명 — 외자 전용'),
  ('10. 부품_재고', 'DM', '수리용 부품 재고'),
  ('11. 계약 및 정산', 'CM', '하위에서 외자/내자로 나뉨'),
  ('11. 계약 및 정산/01_판매계약', 'CM', '판매계약'),
  ('11. 계약 및 정산/02_수리계약', 'DM', '수리계약'),
  ('11. 계약 및 정산/03_LC_TT_지급', 'FX', '신용장·송금'),
  ('11. 계약 및 정산/04_청구서_인보이스', 'CM', '하위에서 나뉨'),
  ('11. 계약 및 정산/04_청구서_인보이스/6. 교산 청구용 인보이스(활용)', 'FX', '커미션 청구 인보이스'),
  ('11. 계약 및 정산/04_청구서_인보이스/9. 거래명세서', 'DM', '내자 거래명세서'),
  ('11. 계약 및 정산/05_Debit Note_송금내역', 'FX', 'Debit Note·송금'),
  ('11. 계약 및 정산/06_환율_정산기준', 'CM', '환율·정산 기준'),
  ('외자관리', 'FX', '외자 관리 자료');
