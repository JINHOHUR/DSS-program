-- =====================================================================
-- DSS 내자·외자 업무 모듈 — V22 (mariadb)
--  결재 권한 — 발주서 결재 · 출하증 확인을 할 수 있는 관리자를 둔다.
--  biz_approver 에 한 명도 없으면 지금까지처럼 모두가 결재할 수 있다 (쓰던 방식을 막지 않는다).
--  관리자를 한 명이라도 넣으면 그때부터 등록된 사람만 결재할 수 있다.
-- =====================================================================

CREATE TABLE biz_approver (
  id          BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id     VARCHAR(50) NOT NULL,                  -- 포털 로그인 ID
  name        VARCHAR(50),                           -- 이름
  role_name   VARCHAR(30),                           -- 직책 (차장 · 부장 · 대표이사 …)
  ship_ok     CHAR(1) NOT NULL DEFAULT 'Y',          -- 출하증 확인 권한
  order_ok    CHAR(1) NOT NULL DEFAULT 'Y',          -- 발주서 결재 권한
  note        VARCHAR(200),
  created_at  TIMESTAMP,
  created_by  VARCHAR(50),
  updated_at  TIMESTAMP,
  updated_by  VARCHAR(50)
);
CREATE INDEX ix_biz_approver_user ON biz_approver (user_id);

-- 국내 발주서 결재 (누가 · 언제)
ALTER TABLE biz_order ADD COLUMN approved_at TIMESTAMP;
ALTER TABLE biz_order ADD COLUMN approved_by VARCHAR(50);