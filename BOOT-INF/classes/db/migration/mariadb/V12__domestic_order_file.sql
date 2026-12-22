-- =====================================================================
-- DSS 내자·외자 업무 모듈 — V12 (mariadb)
--  국내 발주에 발주서 파일(PDF)을 붙인다. 파일은 자료방
--  「06. 발주/003_내자 부품 및 기타 발주/7. DSS 국내 발주서 (활용)/NN. YYYY 발주서」 에 넣고 경로만 저장한다.
-- =====================================================================

CREATE TABLE biz_order_file (
  id             BIGINT AUTO_INCREMENT PRIMARY KEY,
  order_id       BIGINT       NOT NULL,
  path           VARCHAR(500) NOT NULL,                -- 자료방 루트 기준 상대경로
  uploaded_at    TIMESTAMP,
  uploaded_by    VARCHAR(50),
  CONSTRAINT fk_biz_order_file FOREIGN KEY (order_id) REFERENCES biz_order (id)
);
CREATE INDEX ix_biz_order_file ON biz_order_file (order_id);