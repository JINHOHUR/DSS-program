-- =====================================================================
-- DSS 내자·외자 업무 모듈 — V35 (postgresql)
--  국내 발주서를 「일반 발주」 와 「세트 발주」 두 양식으로 나눈다 (견적서와 같은 방식).
--   · 세트 발주 — 머리줄(*RF System 부속케이블 30kW(Source)+20kW(Bias) 3세트) 아래
--     Source · Bias 블록을 두고, 블록마다 목표 금액을 적으면 단가표 비율로 단가를 나눠 적는다.
-- =====================================================================

ALTER TABLE biz_order ADD COLUMN form_type VARCHAR(10) NOT NULL DEFAULT 'NORMAL';
ALTER TABLE biz_order ADD COLUMN set_title VARCHAR(300);
ALTER TABLE biz_order ADD COLUMN set_count DECIMAL(10,2);

ALTER TABLE biz_order_item ADD COLUMN kind VARCHAR(10) NOT NULL DEFAULT 'ITEM';   -- SET(블록 머리줄) · ITEM · NOTE
ALTER TABLE biz_order_item ADD COLUMN no_text VARCHAR(20);                        -- 1. · 1) 같은 줄 번호
ALTER TABLE biz_order_item ADD COLUMN target_amount DECIMAL(18,2);                -- 블록 목표 금액(1세트 기준)
