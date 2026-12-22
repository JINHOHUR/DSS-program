-- =====================================================================
-- DSS 내자·외자 업무 모듈 — V27 (mariadb)
--  인수품 대여 — 「회수예정일 원문」 칸을 비고로 합친다.
--  화면에서는 회수예정일(날짜)과 비고만 쓰고, 둘 다 목록에서 바로 고칠 수 있다.
--  due_text 칸은 날짜를 다시 읽을 근거로 DB 에만 남겨 둔다 (화면에는 안 보인다).
--  엑셀에서 날짜로 적혀 있던 칸(예: 46355)은 뜻이 없으므로 합치지 않는다.
-- =====================================================================

UPDATE biz_loan
   SET note = CONCAT(COALESCE(note, ''),
                     CASE WHEN note IS NULL OR note = '' THEN '' ELSE ' / ' END,
                     due_text)
 WHERE due_text IS NOT NULL AND due_text <> ''
   AND POSITION(due_text IN COALESCE(note, '')) = 0
   AND (due_text LIKE '%월%' OR due_text LIKE '%대여%' OR due_text LIKE '%회수%'
        OR due_text LIKE '%/%' OR due_text LIKE '%~%');

-- 엑셀 칸의 줄바꿈은 한 줄로 펴 둔다 (입력칸에서 보기 좋게)
UPDATE biz_loan
   SET note = REPLACE(REPLACE(note, CHAR(13), ' '), CHAR(10), ' ')
 WHERE note IS NOT NULL AND (note LIKE CONCAT('%', CHAR(10), '%') OR note LIKE CONCAT('%', CHAR(13), '%'));
