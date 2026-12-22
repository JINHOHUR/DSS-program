-- =====================================================================
-- DSS 내자·외자 업무 모듈 — V6 (postgresql)
--  내자 안건 화면에서 '상태' 칸과 '수리 진행 현황' 체크를 뺐다.
--  · 내자 상태는 이제 납품(2단계)이 완료되면 자동으로 '완료' 가 된다.
--    이미 납품이 끝났는데 '진행중' 으로 남은 안건을 맞춘다.
--  · biz_repair_check 테이블과 선택 목록 'biz.수리진행' 은 지우지 않고 남겨 둔다 (프로그램에서 쓰지 않음).
-- =====================================================================

UPDATE biz_deal SET status = '완료'
 WHERE biz_type = 'DM' AND status = '진행중'
   AND id IN (SELECT deal_id FROM biz_stage_log WHERE stage_no = 2 AND done_date IS NOT NULL);
