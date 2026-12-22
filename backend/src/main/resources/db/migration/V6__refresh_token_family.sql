-- family: 로그인 한 번(기기 하나)에서 이어진 토큰의 묶음. 도난으로 보이면 이 묶음만 폐기한다.
-- used_at: 새 토큰으로 교체된 시각. 비어 있으면 지금 쓰는 토큰이고, 묶음마다 최대 하나다.
-- revoked는 이제 로그아웃과 도난 판정에만 쓴다. 전에 교체된 토큰은 revoked = true로 남아 있고 그대로 거절된다.
ALTER TABLE refresh_tokens ADD COLUMN family VARCHAR(36);
UPDATE refresh_tokens SET family = 'legacy-' || id;
ALTER TABLE refresh_tokens ALTER COLUMN family SET NOT NULL;
ALTER TABLE refresh_tokens ADD COLUMN used_at TIMESTAMP;
CREATE INDEX idx_refresh_tokens_family ON refresh_tokens (family);
CREATE INDEX idx_refresh_tokens_expires_at ON refresh_tokens (expires_at);
