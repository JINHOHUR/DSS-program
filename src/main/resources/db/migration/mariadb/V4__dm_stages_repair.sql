-- =====================================================================
-- DSS 내자·외자 업무 모듈 — V4 (mariadb)
--  내자 안건 화면에서 [전체 항목] 탭을 없애고 모든 칸을 단계별 진행으로 옮긴다.
--    0 기본정보 · 1 수주·금액 · 2 외주·부품 발주 · 3 납기·수리 진행 · 4 납품·출하
--  · 기존 내자 단계 기록은 0(발주) → 2, 1(납품) → 4 로 옮긴다
--  · 납기예정일 · 수리 메모 칸 추가
--  · 수리 진행 체크(항목별 완료일). 항목은 선택 목록 'biz.수리진행' 에서 고친다
-- =====================================================================

-- 번호가 겹치지 않도록 큰 번호부터 옮긴다
UPDATE biz_stage_log SET stage_no = 4
 WHERE stage_no = 1 AND deal_id IN (SELECT id FROM biz_deal WHERE biz_type = 'DM');
UPDATE biz_stage_log SET stage_no = 2
 WHERE stage_no = 0 AND deal_id IN (SELECT id FROM biz_deal WHERE biz_type = 'DM');
UPDATE biz_flow_node SET stage_no = 4 WHERE biz_type = 'DM' AND stage_no = 1;
UPDATE biz_flow_node SET stage_no = 2 WHERE biz_type = 'DM' AND stage_no = 0;

-- 이미 발주·납품이 끝난 안건은 앞에 새로 생긴 단계도 완료로 둔다 (진척이 뒤로 가지 않도록)
INSERT INTO biz_stage_log (deal_id, stage_no, done_date, memo)
SELECT deal_id, 0, MIN(done_date), '단계 재구성 — 발주/납품 완료 건이라 함께 완료'
  FROM biz_stage_log
 WHERE stage_no IN (2, 4) AND done_date IS NOT NULL
   AND deal_id IN (SELECT id FROM biz_deal WHERE biz_type = 'DM')
 GROUP BY deal_id;
INSERT INTO biz_stage_log (deal_id, stage_no, done_date, memo)
SELECT deal_id, 1, MIN(done_date), '단계 재구성 — 발주/납품 완료 건이라 함께 완료'
  FROM biz_stage_log
 WHERE stage_no IN (2, 4) AND done_date IS NOT NULL
   AND deal_id IN (SELECT id FROM biz_deal WHERE biz_type = 'DM')
 GROUP BY deal_id;
INSERT INTO biz_stage_log (deal_id, stage_no, done_date, memo)
SELECT deal_id, 3, done_date, '단계 재구성 — 납품 완료 건이라 함께 완료'
  FROM biz_stage_log
 WHERE stage_no = 4 AND done_date IS NOT NULL
   AND deal_id IN (SELECT id FROM biz_deal WHERE biz_type = 'DM');

-- 3단계 칸
ALTER TABLE biz_deal ADD COLUMN due_date    DATE;           -- 납기예정일
ALTER TABLE biz_deal ADD COLUMN repair_note VARCHAR(500);   -- 수리 메모

CREATE TABLE biz_repair_check (
  id         BIGINT AUTO_INCREMENT PRIMARY KEY,
  deal_id    BIGINT       NOT NULL,
  item       VARCHAR(100) NOT NULL,                          -- 선택 목록 'biz.수리진행' 값
  done_date  DATE,
  CONSTRAINT uq_biz_repair_check UNIQUE (deal_id, item),
  CONSTRAINT fk_biz_repair_check_deal FOREIGN KEY (deal_id) REFERENCES biz_deal (id)
);

INSERT INTO com_code (category, code_value, sort) VALUES ('biz.수리진행', '입고 · 접수', 0);
INSERT INTO com_code (category, code_value, sort) VALUES ('biz.수리진행', '점검 · 진단', 1);
INSERT INTO com_code (category, code_value, sort) VALUES ('biz.수리진행', '부품 수배', 2);
INSERT INTO com_code (category, code_value, sort) VALUES ('biz.수리진행', '수리 작업', 3);
INSERT INTO com_code (category, code_value, sort) VALUES ('biz.수리진행', '수리 완료 · 시험', 4);
INSERT INTO com_code (category, code_value, sort) VALUES ('biz.수리진행', '출하 준비', 5);
