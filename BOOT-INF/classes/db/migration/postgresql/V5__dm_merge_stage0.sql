-- =====================================================================
-- DSS 내자·외자 업무 모듈 — V5 (postgresql)
--  내자 단계를 3개로 줄인다. 기본정보 · 수주·금액 · 외주·부품 발주를 0단계 하나로 합친다.
--    0 기본정보·수주·발주 · 1 납기·수리 진행 · 2 납품·출하
--  합친 0단계의 완료 = 기존 외주·부품 발주(2) 완료 (발주 결재가 확정되면 자동 완료되던 단계).
--  기존 0 기본정보 · 1 수주·금액 기록은 지우고 2 → 0, 3 → 1, 4 → 2 로 옮긴다.
-- =====================================================================

DELETE FROM biz_stage_log
 WHERE stage_no IN (0, 1) AND deal_id IN (SELECT id FROM biz_deal WHERE biz_type = 'DM');
-- 번호가 겹치지 않도록 작은 번호부터 옮긴다
UPDATE biz_stage_log SET stage_no = 0
 WHERE stage_no = 2 AND deal_id IN (SELECT id FROM biz_deal WHERE biz_type = 'DM');
UPDATE biz_stage_log SET stage_no = 1
 WHERE stage_no = 3 AND deal_id IN (SELECT id FROM biz_deal WHERE biz_type = 'DM');
UPDATE biz_stage_log SET stage_no = 2
 WHERE stage_no = 4 AND deal_id IN (SELECT id FROM biz_deal WHERE biz_type = 'DM');

UPDATE biz_flow_node SET stage_no = -1 WHERE biz_type = 'DM' AND stage_no IN (0, 1);
UPDATE biz_flow_node SET stage_no = 0 WHERE biz_type = 'DM' AND stage_no = 2;
UPDATE biz_flow_node SET stage_no = 1 WHERE biz_type = 'DM' AND stage_no = 3;
UPDATE biz_flow_node SET stage_no = 2 WHERE biz_type = 'DM' AND stage_no = 4;
