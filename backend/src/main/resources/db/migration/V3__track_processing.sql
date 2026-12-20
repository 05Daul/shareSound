ALTER TABLE tracks ADD COLUMN status VARCHAR(12) NOT NULL DEFAULT 'READY';
ALTER TABLE tracks ADD COLUMN attempts INT NOT NULL DEFAULT 0;
ALTER TABLE tracks ADD COLUMN processing_started_at TIMESTAMP;
ALTER TABLE tracks ADD COLUMN failure_reason VARCHAR(500);
CREATE INDEX idx_tracks_status ON tracks (status);
