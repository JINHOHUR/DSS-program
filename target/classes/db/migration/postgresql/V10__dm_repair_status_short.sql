-- =====================================================================
-- DSS 내자·외자 업무 모듈 — V10 (postgresql)
--  수리 현황에서 점검대기 · 점검중을 뺀다 → 수리대기 · 수리중 · 수리완료
--  점검대기 · 점검중이던 안건은 수리대기로 옮긴다.
-- =====================================================================

UPDATE biz_deal SET repair_status = '수리대기' WHERE repair_status IN ('점검대기', '점검중') OR repair_status IS NULL;
ALTER TABLE biz_deal ALTER COLUMN repair_status SET DEFAULT '수리대기';
