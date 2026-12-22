-- =====================================================================
-- DSS 내자·외자 업무 모듈 — V18 (postgresql)
--  국내 발주에 '공급사(제작사) 견적서' 를 붙인다.
--  견적서 파일을 올리면 견적번호 · 견적일자 · 금액(VAT 별도)을 읽어 채우고,
--  발주 금액과 견적 금액이 다르면 화면에서 바로 보이게 한다.
-- =====================================================================

ALTER TABLE biz_order ADD COLUMN vq_no VARCHAR(60);            -- 공급사 견적번호
ALTER TABLE biz_order ADD COLUMN vq_date DATE;                 -- 견적일자
ALTER TABLE biz_order ADD COLUMN vq_amount DECIMAL(18,2);      -- 견적 금액 (VAT 별도)
ALTER TABLE biz_order ADD COLUMN vq_file VARCHAR(500);         -- 자료방에 저장한 견적서 파일
ALTER TABLE biz_order ADD COLUMN vq_memo VARCHAR(200);         -- 금액이 다를 때 사유 메모