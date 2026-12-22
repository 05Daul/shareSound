-- 삭제는 소프트 딜리트다. 행과 파일을 지우지 않고 지운 시각만 적는다(NULL이면 살아 있다). 되살릴 수 있는 데이터를 남기려는 것이다.
-- 계정을 지우면 사용자와 그 사용자의 살아 있는 트랙, 클립에 같은 시각을 적는다. 전에 따로 지운 것은 제 시각을 지킨다.
-- 트랙을 지워도 clips.track_id는 그대로 두고, 응답에서만 비운다(되살리면 연결도 돌아온다).
ALTER TABLE users ADD COLUMN deleted_at TIMESTAMP;
ALTER TABLE tracks ADD COLUMN deleted_at TIMESTAMP;
ALTER TABLE clips ADD COLUMN deleted_at TIMESTAMP;

-- 계정을 지운 뒤 같은 소셜 계정으로 로그인하면 새 계정을 만든다. 옛 연결은 남기되 유일 제약과 부딪히지 않게,
-- 살아 있는 연결은 active = TRUE, 끊긴 연결은 NULL로 둔다. NULL은 서로 다른 값으로 보므로(PostgreSQL, H2)
-- (provider, provider_user_id)마다 살아 있는 연결은 하나뿐이고 끊긴 연결은 몇 개든 남을 수 있다.
ALTER TABLE social_accounts ADD COLUMN active BOOLEAN DEFAULT TRUE;
UPDATE social_accounts SET active = TRUE;
ALTER TABLE social_accounts ADD CONSTRAINT ck_social_active CHECK (active = TRUE);
ALTER TABLE social_accounts DROP CONSTRAINT uq_social_provider_user;
ALTER TABLE social_accounts ADD CONSTRAINT uq_social_provider_user_active UNIQUE (provider, provider_user_id, active);
