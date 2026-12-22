-- =====================================================================
-- DSS 내자·외자 업무 모듈 — V38 (postgresql)
--  사용자 관리 — 등록한 사람마다
--   · active_ok : 시스템 접근 ('N' = 정지 — 모든 권한이 멈춘다)
--   · admin_ok  : 역할 '관리자' (권한 화면에서 다른 사람 권한을 바꿀 수 있다)
--  관리자로 지정된 사람이 한 명도 없으면 지금까지처럼 모두가 권한 화면을 쓸 수 있다.
-- =====================================================================

ALTER TABLE biz_approver ADD COLUMN active_ok VARCHAR(1) NOT NULL DEFAULT 'Y';
ALTER TABLE biz_approver ADD COLUMN admin_ok VARCHAR(1) NOT NULL DEFAULT 'N';
