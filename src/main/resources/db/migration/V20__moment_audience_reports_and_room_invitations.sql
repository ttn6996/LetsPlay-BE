-- V20: Moment audience modes (PUBLIC/ALL_FRIENDS/SELECTED_FRIENDS/ONLY_ME), photo reports, and direct room invitations

ALTER TABLE moment_placements ADD COLUMN IF NOT EXISTS audience_mode VARCHAR(32);

CREATE INDEX IF NOT EXISTS idx_moment_placements_kind_audience
    ON moment_placements(kind, audience_mode, status, created_at DESC);

CREATE TABLE IF NOT EXISTS placement_reports (
    id VARCHAR(36) PRIMARY KEY,
    placement_id VARCHAR(36) NOT NULL REFERENCES moment_placements(id) ON DELETE CASCADE,
    reporter_account_id VARCHAR(36) NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
    reason VARCHAR(64) NOT NULL,
    detail VARCHAR(1000),
    status VARCHAR(32) NOT NULL DEFAULT 'OPEN',
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_placement_report UNIQUE (placement_id, reporter_account_id)
);

CREATE INDEX IF NOT EXISTS idx_placement_reports_placement ON placement_reports(placement_id);

CREATE TABLE IF NOT EXISTS room_invitations (
    id VARCHAR(36) PRIMARY KEY,
    room_id VARCHAR(36) NOT NULL REFERENCES rooms(id) ON DELETE CASCADE,
    inviter_account_id VARCHAR(36) NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
    invitee_account_id VARCHAR(36) NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
    status VARCHAR(32) NOT NULL DEFAULT 'PENDING',
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    responded_at TIMESTAMPTZ
);

CREATE INDEX IF NOT EXISTS idx_room_invitations_invitee ON room_invitations(invitee_account_id, status, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_room_invitations_room ON room_invitations(room_id, invitee_account_id);
