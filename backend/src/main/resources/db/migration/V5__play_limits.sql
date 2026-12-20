-- 재생 수(트랙)와 조회 수(클립)를 부풀리지 못하게 하는 기록. 한 행이 "누가 이 항목을 언제부터 몇 번 올렸나"다.
-- scope VIEWER: 보는 사람(로그인 사용자 또는 익명 쿠키). 창 안에서 1번만 센다.
-- scope IP: 원래 IP. 창 안에서 최대 10번만 센다.
-- subject는 원문이 아니라 서버 비밀값으로 만든 HMAC이다. 창은 window_start부터 1시간이고, 지난 행은 워커가 지운다.
-- item_id는 트랙이나 클립을 가리키지만 외래 키는 두지 않는다(종류가 둘이고, 지운 항목의 행은 창이 지나면 정리된다).
CREATE TABLE play_limits (
    kind         VARCHAR(8)  NOT NULL,
    item_id      BIGINT      NOT NULL,
    scope        VARCHAR(8)  NOT NULL,
    subject      VARCHAR(64) NOT NULL,
    window_start TIMESTAMP   NOT NULL,
    hits         INT         NOT NULL,
    PRIMARY KEY (kind, item_id, scope, subject)
);
CREATE INDEX idx_play_limits_window_start ON play_limits (window_start);
