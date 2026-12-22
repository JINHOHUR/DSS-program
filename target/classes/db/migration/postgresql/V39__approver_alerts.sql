-- =====================================================================
-- DSS 내자·외자 업무 모듈 — V39 (postgresql)
--  알림 설정 — 사람마다 「어떤 알림을 받을지」.
--   al_loan_ok  : 인수품 회수 (지연 · 임박)
--   al_order_ok : 발주서 결재 대기
--   al_quote_ok : 견적서 결재 대기
--   al_stock_ok : CS 재고 바닥
--   al_fx_ok    : 외자 기한 (견적 마감 · L/C · 선적 …)
--  기본값은 'Y' (지금처럼 모두 받는다). 항목을 아예 끄는 것은 [알림 설정] 에서 전체로 정한다.
-- =====================================================================

ALTER TABLE biz_approver ADD COLUMN al_loan_ok  VARCHAR(1) NOT NULL DEFAULT 'Y';
ALTER TABLE biz_approver ADD COLUMN al_order_ok VARCHAR(1) NOT NULL DEFAULT 'Y';
ALTER TABLE biz_approver ADD COLUMN al_quote_ok VARCHAR(1) NOT NULL DEFAULT 'Y';
ALTER TABLE biz_approver ADD COLUMN al_stock_ok VARCHAR(1) NOT NULL DEFAULT 'Y';
ALTER TABLE biz_approver ADD COLUMN al_fx_ok    VARCHAR(1) NOT NULL DEFAULT 'Y';
