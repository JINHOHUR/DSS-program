-- =====================================================================
-- DSS 내자·외자 업무 모듈 — V31 (mariadb)
--  내자(케이블) 견적서 작성 — NAS 「4. DSS 내자견적서 (활용)」 의 회사 양식 그대로 만든다.
--  발행번호는 「DSS 2026-001」, 개정은 「DSS 2026-001R1」.
--  품목은 세트 머리줄(*Sourse 등)과 그 아래 품목 줄로 나뉜다 (kind: SET / ITEM).
-- =====================================================================

CREATE TABLE biz_quote (
  id           BIGINT AUTO_INCREMENT PRIMARY KEY,
  quote_no     VARCHAR(40) NOT NULL,                 -- 발행번호 (DSS 2026-001 · DSS 2026-001R1)
  issue_date   DATE,                                 -- 발행일자
  customer     VARCHAR(150),                         -- 공급처
  title        VARCHAR(300),                         -- 품명 (견적서 제목)
  valid_term   VARCHAR(100),                         -- 유효기간
  due_term     VARCHAR(100),                         -- 납기
  pay_terms    VARCHAR(100),                         -- 결재조건
  special_note VARCHAR(300),                         -- 특이사항
  status       VARCHAR(10) NOT NULL DEFAULT '작성중', -- 작성중 · 발송 · 수주 · 보류 · 취소
  sent_date    DATE,                                 -- 보낸 날
  cable_id     BIGINT,                               -- 케이블 진행(biz_cable) 연결
  file_path    VARCHAR(500),                         -- 저장한 견적서(.xls) 경로
  note         VARCHAR(500),
  created_at   TIMESTAMP,
  created_by   VARCHAR(50),
  updated_at   TIMESTAMP,
  updated_by   VARCHAR(50),
  deleted_at   TIMESTAMP
);
CREATE INDEX ix_biz_quote_no ON biz_quote (quote_no);
CREATE INDEX ix_biz_quote_cust ON biz_quote (customer);

CREATE TABLE biz_quote_item (
  id          BIGINT AUTO_INCREMENT PRIMARY KEY,
  quote_id    BIGINT NOT NULL,
  seq         INT NOT NULL DEFAULT 0,
  kind        VARCHAR(10) NOT NULL DEFAULT 'ITEM',   -- SET(세트 머리) · ITEM(품목) · NOTE(설명 줄)
  no_text     VARCHAR(20),                           -- 번호 칸 (1. · 1) · 가 …)
  name        VARCHAR(300),                          -- 품명
  spec        VARCHAR(300),                          -- 규격 (도면번호(길이))
  len_m       DECIMAL(10,2),                         -- 길이(m) — 단가표에서 단가를 찾은 값
  qty_num     DECIMAL(12,2),
  qty_unit    VARCHAR(20),
  unit_price  DECIMAL(18,2),
  amount      DECIMAL(18,2),
  price_text  VARCHAR(100)                           -- 단가 대신 적는 글 (예: 귀사요청에 따라 제외)
);
CREATE INDEX ix_biz_quote_item ON biz_quote_item (quote_id, seq);
