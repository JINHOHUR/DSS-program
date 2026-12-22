-- =====================================================================
-- DSS 내자·외자 업무 모듈 — V17 (postgresql)
--  세트 제작 가능 수량 표시를 없앴다 → 비고에 남아 있던 "제작가능 2SET" 같은 문구를 지운다.
--  (세트당 필요 수량 컬럼 per_set 은 화면에서 빼기만 하고 값은 그대로 둔다)
-- =====================================================================

UPDATE cs_item
   SET note = TRIM(REGEXP_REPLACE(note, '\s*제작가능\s*[0-9]+\s*(SET|set|세트)', ''))
 WHERE note IS NOT NULL AND note LIKE '%제작가능%';

UPDATE cs_item SET note = NULL WHERE note IS NOT NULL AND TRIM(note) = '';