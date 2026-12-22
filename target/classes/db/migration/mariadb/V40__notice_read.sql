-- =====================================================================
-- DSS 내자·외자 업무 모듈 — V40 (mariadb)
--  알림 「확인」 기록 — 정보확인용 알림을 사람이 보고 [확인] 을 누르면 그 사람 종에서 사라진다.
--   kind   : loan · order · quote · fx
--   ref_id : 그 건 (인수품 id · 발주 id · 견적 id · 외자 안건 id + 항목)
--  승인용 알림은 여기에 쌓이지 않는다 (실제로 처리돼야 사라진다).
-- =====================================================================

CREATE TABLE biz_notice_read (
  id       BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  user_id  VARCHAR(50)  NOT NULL,
  kind     VARCHAR(20)  NOT NULL,
  ref_id   VARCHAR(120) NOT NULL,
  read_at  DATETIME
);

CREATE UNIQUE INDEX ux_notice_read ON biz_notice_read (user_id, kind, ref_id);
