-- =====================================================================
-- DSS 내자·외자 업무 모듈 — V16 (postgresql)
--  CS 재고 정리
--   1) RF 부속 Cable + 60kW Source/Bias 부속 Cable → 상위 분류 '부속 케이블' 하나로 묶고
--      원래 구분은 세부 분류(sub_category)로 남긴다.
--   2) 세트로 만드는 품목(ICD 피팅)에 '세트당 필요 수량'(per_set)을 둔다 →
--      화면에서 몇 세트를 만들 수 있는지 계산한다. 값은 비고의 "1세트에 n개필요" 에서 옮긴다.
-- =====================================================================

ALTER TABLE cs_item ADD COLUMN sub_category VARCHAR(50);
ALTER TABLE cs_item ADD COLUMN per_set DECIMAL(12,2);

UPDATE cs_item SET sub_category = 'RF',              category = '부속 케이블' WHERE category = 'RF 부속 Cable';
UPDATE cs_item SET sub_category = '60kW Source/Bias', category = '부속 케이블' WHERE category = '60kW Source/Bias 부속 Cable';

UPDATE cs_item SET per_set = 1 WHERE per_set IS NULL AND note LIKE '%1세트에 1개필요%';
UPDATE cs_item SET per_set = 2 WHERE per_set IS NULL AND note LIKE '%1세트에 2개필요%';
UPDATE cs_item SET per_set = 3 WHERE per_set IS NULL AND note LIKE '%1세트에 3개필요%';
UPDATE cs_item SET per_set = 4 WHERE per_set IS NULL AND note LIKE '%1세트에 4개필요%';