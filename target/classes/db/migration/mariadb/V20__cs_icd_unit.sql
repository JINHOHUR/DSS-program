-- =====================================================================
-- DSS 내자·외자 업무 모듈 — V20 (mariadb)
--  CS 재고 · ICD 피팅 — 제품(ICD M/B PCW 접속 part) 반출 관리.
--  원본 「RF SYSTEM Cable 및 부품.xlsx」 의 'ICD 피팅' 시트 윗부분을 옮긴다.
--   · 노란색 줄 = 고객사 발주 완료 → status '발주'
--   · 흰색 줄   = 아직 견적이 나가지 않음 → status '견적대기'
--   · 견적대기가 5건이 되면 견적을 발송한다 (화면에서 세어 알려 준다)
-- =====================================================================

CREATE TABLE cs_icd_unit (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  seq           INT,                                   -- 원본 NO.
  site          VARCHAR(60),                           -- Site 명
  model         VARCHAR(100),
  lot_no        VARCHAR(40),                           -- L/N
  serial_no     VARCHAR(40),                           -- S/N
  out_date      DATE,                                  -- 반출일
  quote_date    DATE,                                  -- 견적서 발행일
  delivery_date DATE,                                  -- 납품일
  status        VARCHAR(10) NOT NULL DEFAULT '견적대기', -- 발주 · 견적대기
  note          VARCHAR(300),
  created_at    TIMESTAMP,
  created_by    VARCHAR(50),
  updated_at    TIMESTAMP,
  updated_by    VARCHAR(50),
  deleted_at    TIMESTAMP
);
CREATE INDEX ix_cs_icd_status ON cs_icd_unit (status);

INSERT INTO cs_icd_unit (seq, site, model, lot_no, serial_no, out_date, quote_date, delivery_date, status, note, created_at, created_by) VALUES (1, 'LGD Paju', 'CMK300M-IC2', 'WT8722', '2203068', '2024-11-13', '2024-12-18', '2025-04-01', '발주', NULL, CURRENT_TIMESTAMP, 'system');
INSERT INTO cs_icd_unit (seq, site, model, lot_no, serial_no, out_date, quote_date, delivery_date, status, note, created_at, created_by) VALUES (2, 'LGD Paju', 'CMK300M-IC2', 'WU8046', '1612018', '2024-12-12', '2025-01-17', '2025-04-01', '발주', NULL, CURRENT_TIMESTAMP, 'system');
INSERT INTO cs_icd_unit (seq, site, model, lot_no, serial_no, out_date, quote_date, delivery_date, status, note, created_at, created_by) VALUES (3, 'LGD Paju', 'CMK300M-IC2', 'WV0051', '2207088', '2025-06-05', '2025-06-01', '2025-09-26', '발주', NULL, CURRENT_TIMESTAMP, 'system');
INSERT INTO cs_icd_unit (seq, site, model, lot_no, serial_no, out_date, quote_date, delivery_date, status, note, created_at, created_by) VALUES (4, 'LGD Paju', 'CMK300M-IC2', 'WT9524', '2206074', '2025-08-29', '2025-09-04', '2026-04-06', '발주', NULL, CURRENT_TIMESTAMP, 'system');
INSERT INTO cs_icd_unit (seq, site, model, lot_no, serial_no, out_date, quote_date, delivery_date, status, note, created_at, created_by) VALUES (5, 'LGD Paju', 'CMK300M-IC2', 'WV0050', '2207087', '2025-09-25', '2025-10-21', '2026-06-25', '발주', NULL, CURRENT_TIMESTAMP, 'system');
INSERT INTO cs_icd_unit (seq, site, model, lot_no, serial_no, out_date, quote_date, delivery_date, status, note, created_at, created_by) VALUES (6, 'LGD Paju', 'CMK300M-IC2', 'WT9249', '2205072', '2025-11-06', '2025-11-18', '2026-01-16', '발주', NULL, CURRENT_TIMESTAMP, 'system');
INSERT INTO cs_icd_unit (seq, site, model, lot_no, serial_no, out_date, quote_date, delivery_date, status, note, created_at, created_by) VALUES (7, 'LGD Paju', 'CMK300M-IC2', 'WT9842', '2207083', '2026-03-05', '2026-03-26', '2026-04-22', '발주', NULL, CURRENT_TIMESTAMP, 'system');
INSERT INTO cs_icd_unit (seq, site, model, lot_no, serial_no, out_date, quote_date, delivery_date, status, note, created_at, created_by) VALUES (8, 'LGD Paju', 'CMK300M-IC2', 'WT9531', '2206078', '2026-03-05', '2026-03-26', '2026-04-22', '발주', NULL, CURRENT_TIMESTAMP, 'system');
INSERT INTO cs_icd_unit (seq, site, model, lot_no, serial_no, out_date, quote_date, delivery_date, status, note, created_at, created_by) VALUES (9, 'LGD Paju', 'CMK300M-IC2', 'WT9731', '2206082', '2026-03-05', '2026-03-26', '2026-04-22', '발주', NULL, CURRENT_TIMESTAMP, 'system');
INSERT INTO cs_icd_unit (seq, site, model, lot_no, serial_no, out_date, quote_date, delivery_date, status, note, created_at, created_by) VALUES (10, 'LGD Paju', 'CMK300M-IC2', 'WV1120', '2211092', '2026-03-18', '2026-04-08', '2026-09-17', '발주', NULL, CURRENT_TIMESTAMP, 'system');
INSERT INTO cs_icd_unit (seq, site, model, lot_no, serial_no, out_date, quote_date, delivery_date, status, note, created_at, created_by) VALUES (11, 'LGD Paju', 'CMK300M-IC2', 'WT9844', '2207085', '2026-06-11', '2026-06-30', '2026-08-27', '견적대기', NULL, CURRENT_TIMESTAMP, 'system');
INSERT INTO cs_icd_unit (seq, site, model, lot_no, serial_no, out_date, quote_date, delivery_date, status, note, created_at, created_by) VALUES (12, 'LGD Paju', 'MBK300M-IC2C', 'WT9245', '2205158', '2026-07-03', '2026-07-23', NULL, '견적대기', '고객사 요청 건', CURRENT_TIMESTAMP, 'system');
INSERT INTO cs_icd_unit (seq, site, model, lot_no, serial_no, out_date, quote_date, delivery_date, status, note, created_at, created_by) VALUES (13, 'LGD Paju', 'Fitting 1ea', NULL, NULL, NULL, NULL, NULL, '견적대기', '고객사 분실로 인한 요청 건 / 7-9 납품완료', CURRENT_TIMESTAMP, 'system');
INSERT INTO cs_icd_unit (seq, site, model, lot_no, serial_no, out_date, quote_date, delivery_date, status, note, created_at, created_by) VALUES (14, 'LGD Paju', 'CMK300M-IC2', 'WT8718', '2203067', '2026-03-27', '2026-04-14', '2026-09-17', '견적대기', NULL, CURRENT_TIMESTAMP, 'system');
