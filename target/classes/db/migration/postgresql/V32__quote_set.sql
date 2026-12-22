-- =====================================================================
-- DSS 내자·외자 업무 모듈 — V32 (postgresql)
--  견적서 양식 두 가지 — 일반 견적(NORMAL) · 세트 견적(SET).
--  세트 견적은 「* RF System 부속케이블 30kW(Source)+20kW(Bias) 3세트」 머리줄 아래
--  Source · Bias 블록을 두고, 블록마다 목표 금액을 넣으면 케이블 단가표 비율로 단가를 나눠 적는다.
-- =====================================================================

ALTER TABLE biz_quote ADD COLUMN form_type VARCHAR(10) NOT NULL DEFAULT 'NORMAL';  -- NORMAL · SET
ALTER TABLE biz_quote ADD COLUMN set_title VARCHAR(300);                           -- 전체 머리줄 문구
ALTER TABLE biz_quote ADD COLUMN set_count DECIMAL(10,2);                          -- 세트 수 (3세트)

-- 세트 머리줄에 적어 두는 '그 블록의 목표 금액' (1세트 기준)
ALTER TABLE biz_quote_item ADD COLUMN target_amount DECIMAL(18,2);
