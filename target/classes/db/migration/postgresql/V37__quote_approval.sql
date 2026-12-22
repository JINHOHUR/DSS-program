-- =====================================================================
-- DSS 내자·외자 업무 모듈 — V37 (postgresql)
--  케이블 견적서 결재 — 국내 발주서와 같은 방식.
--   · biz_quote  : 결재한 사람 · 결재한 때
--   · biz_approver: 「견적서 결재」 권한 (기본값 'Y' — 등록된 관리자가 한 명도 없으면 모두 허용)
-- =====================================================================

ALTER TABLE biz_quote ADD COLUMN approved_at TIMESTAMP;
ALTER TABLE biz_quote ADD COLUMN approved_by VARCHAR(50);

ALTER TABLE biz_approver ADD COLUMN quote_ok VARCHAR(1) NOT NULL DEFAULT 'Y';
