ALTER TABLE clips ADD COLUMN status VARCHAR(12) NOT NULL DEFAULT 'READY';
ALTER TABLE clips ADD COLUMN attempts INT NOT NULL DEFAULT 0;
ALTER TABLE clips ADD COLUMN processing_started_at TIMESTAMP;
ALTER TABLE clips ADD COLUMN failure_reason VARCHAR(500);
-- 썸네일은 서버가 처리를 끝내야 생기므로 업로드 직후에는 비어 있다.
ALTER TABLE clips ALTER COLUMN thumb_key DROP NOT NULL;
CREATE INDEX idx_clips_status ON clips (status);
