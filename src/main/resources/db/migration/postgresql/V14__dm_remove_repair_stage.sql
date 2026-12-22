-- =====================================================================
-- DSS 내자·외자 업무 모듈 — V14 (postgresql)
--  내자 단계에서 '납기 · 수리 진행'(1)을 없앤다 → 0 기본정보·수주·발주 · 1 납품·출하
--  납기예정일은 0단계로 옮겼고, 수리 현황 · 수리 메모는 화면에서만 뺐다 (컬럼과 값은 그대로 둔다).
--  기존 1단계 기록은 지우고 2 → 1 로 옮긴다.
-- =====================================================================

DELETE FROM biz_stage_log
 WHERE stage_no = 1 AND deal_id IN (SELECT id FROM biz_deal WHERE biz_type = 'DM');
UPDATE biz_stage_log SET stage_no = 1
 WHERE stage_no = 2 AND deal_id IN (SELECT id FROM biz_deal WHERE biz_type = 'DM');

UPDATE biz_flow_node SET stage_no = -1 WHERE biz_type = 'DM' AND stage_no = 1;
UPDATE biz_flow_node SET stage_no = 1 WHERE biz_type = 'DM' AND stage_no = 2;