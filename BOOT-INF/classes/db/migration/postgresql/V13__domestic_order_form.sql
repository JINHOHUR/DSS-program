-- =====================================================================
-- DSS 내자·외자 업무 모듈 — V13 (postgresql)
--  국내 발주: 첨부 PDF 대신 회사 발주서 양식(.xls)을 프로그램이 채워 만든다.
--  양식에 들어가는 칸(품명 요약 · 공급자 연락처 · 배송방법 · 결재조건 · 특이사항 · 상세 사양 · 품목 규격)을 더하고
--  만든 발주서를 자료방에 저장한 경로(po_path)를 남긴다. 첨부 파일 표(biz_order_file)는 없앤다.
-- =====================================================================

ALTER TABLE biz_order ADD COLUMN title VARCHAR(200);
ALTER TABLE biz_order ADD COLUMN vendor_tel VARCHAR(50);
ALTER TABLE biz_order ADD COLUMN vendor_fax VARCHAR(50);
ALTER TABLE biz_order ADD COLUMN ship_method VARCHAR(100);
ALTER TABLE biz_order ADD COLUMN pay_terms VARCHAR(100);
ALTER TABLE biz_order ADD COLUMN special_note VARCHAR(300);
ALTER TABLE biz_order ADD COLUMN spec_note VARCHAR(1000);
ALTER TABLE biz_order ADD COLUMN po_path VARCHAR(500);
ALTER TABLE biz_order_item ADD COLUMN spec VARCHAR(200);

DROP TABLE biz_order_file;