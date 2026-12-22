-- =====================================================================
-- DSS 내자·외자 업무 모듈 — V25 (mariadb)
--  인수품 대여 관리 — NAS 「인수품 목록 및 회수 현황_YYYY.xls」 의 칸을 그대로 옮긴다.
--  회수예정일(due_date)은 알림 계산에 쓰고, 엑셀의 자유 문구(due_text)는 원문대로 남긴다.
--  미회수 건은 회수예정일이 다가오면(설정: loan_lead 일) 모든 화면의 메뉴에 건수가 뜬다.
-- =====================================================================

CREATE TABLE biz_loan (
  id           BIGINT AUTO_INCREMENT PRIMARY KEY,
  receipt_no   VARCHAR(30),                          -- 인수번호 앞칸 (엑셀 A: DSS)
  loan_no      VARCHAR(30),                          -- 인수번호 뒷칸 (엑셀 B: 대여기 · 번호)
  loan_date    DATE,                                 -- 대여일 (C)
  customer     VARCHAR(100),                         -- 고객처 (D)
  product      VARCHAR(100),                         -- 제품 (E)
  model        VARCHAR(200),                         -- 型式 (F)
  lot_no       VARCHAR(50),                          -- L/N (G)
  serial_no    VARCHAR(50),                          -- S/N (H)
  due_text     VARCHAR(300),                         -- 회수예정일 원문 (I)
  due_date     DATE,                                 -- 회수예정일 (알림 기준)
  owner        VARCHAR(50),                          -- 담당자 (J)
  returned     CHAR(1) NOT NULL DEFAULT 'N',         -- 회수완료 (K: O/X)
  return_date  DATE,                                 -- 회수한 날
  note         VARCHAR(500),                         -- 비고 (L)
  created_at   TIMESTAMP,
  created_by   VARCHAR(50),
  updated_at   TIMESTAMP,
  updated_by   VARCHAR(50),
  deleted_at   TIMESTAMP
);
CREATE INDEX ix_biz_loan_due ON biz_loan (due_date);
CREATE INDEX ix_biz_loan_cust ON biz_loan (customer);
