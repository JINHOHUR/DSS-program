-- =====================================================================
-- DSS 내자·외자 업무 모듈 — V28 (mariadb)
--  인수품 대여 — 대여기간 연장. 연장할 때마다 「연장 대여일 · 연장 회수예정일」 을 한 줄로 남긴다.
--  연장을 넣으면 인수품의 회수예정일(알림 기준)이 연장 회수예정일로 바뀌고,
--  최초 회수예정일은 orig_due 에 남겨 두어 연장을 지우면 되돌릴 수 있다.
-- =====================================================================

ALTER TABLE biz_loan ADD COLUMN orig_due DATE;      -- 최초(연장 전) 회수예정일

CREATE TABLE biz_loan_ext (
  id          BIGINT AUTO_INCREMENT PRIMARY KEY,
  loan_id     BIGINT NOT NULL,                      -- biz_loan.id
  ext_date    DATE,                                 -- 연장 대여일 (연장이 시작된 날)
  ext_due     DATE,                                 -- 연장 회수예정일
  memo        VARCHAR(300),
  created_at  TIMESTAMP,
  created_by  VARCHAR(50)
);
CREATE INDEX ix_biz_loan_ext_loan ON biz_loan_ext (loan_id);
