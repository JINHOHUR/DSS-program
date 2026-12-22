-- =====================================================================
-- DSS 내자·외자 업무 모듈 — V9 (postgresql)
--  내자 1단계(납기 · 수리 진행)에 수리 현황을 더한다.
--  점검대기 → 점검중 → 수리대기 → 수리중 → 수리완료
--  이미 1단계(납기·수리)나 2단계(납품)가 끝난 안건은 '수리완료' 로 둔다.
-- =====================================================================

ALTER TABLE biz_deal ADD COLUMN repair_status VARCHAR(10) DEFAULT '점검대기';
UPDATE biz_deal SET repair_status = '점검대기' WHERE repair_status IS NULL;
UPDATE biz_deal SET repair_status = '수리완료'
 WHERE biz_type = 'DM'
   AND id IN (SELECT deal_id FROM biz_stage_log WHERE stage_no IN (1, 2) AND done_date IS NOT NULL);
