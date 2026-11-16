-- V18: Friendships, User Blocks, and Direct Messaging (DM)

-- 1. Support Stage Skipping in Proposals (PC-04)
ALTER TABLE room_proposals ADD COLUMN IF NOT EXISTS skipped BOOLEAN NOT NULL DEFAULT false;

-- 2. Friendships (PC-06, PC-08)
CREATE TABLE friendships (
    id VARCHAR(36) PRIMARY KEY,
    requester_account_id VARCHAR(36) NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
    addressee_account_id VARCHAR(36) NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'ACCEPTED', 'REJECTED')),
    relationship_started_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_friendship UNIQUE (requester_account_id, addressee_account_id)
);
CREATE INDEX idx_friendships_requester ON friendships(requester_account_id);
CREATE INDEX idx_friendships_addressee ON friendships(addressee_account_id);

-- 3. User Blocks (PC-08)
CREATE TABLE user_blocks (
    id VARCHAR(36) PRIMARY KEY,
    blocker_account_id VARCHAR(36) NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
    blocked_account_id VARCHAR(36) NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_user_block UNIQUE (blocker_account_id, blocked_account_id)
);
CREATE INDEX idx_user_blocks_blocker ON user_blocks(blocker_account_id);
CREATE INDEX idx_user_blocks_blocked ON user_blocks(blocked_account_id);

-- 4. Direct Conversations (BA Photo Memories Section 10)
CREATE TABLE conversations (
    id VARCHAR(36) PRIMARY KEY,
    participant1_account_id VARCHAR(36) NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
    participant2_account_id VARCHAR(36) NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
    last_message_text VARCHAR(500),
    last_message_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_conversation_participants UNIQUE (participant1_account_id, participant2_account_id)
);
CREATE INDEX idx_conversations_p1 ON conversations(participant1_account_id, last_message_at DESC);
CREATE INDEX idx_conversations_p2 ON conversations(participant2_account_id, last_message_at DESC);

-- 5. Conversation Messages
CREATE TABLE conversation_messages (
    id VARCHAR(36) PRIMARY KEY,
    conversation_id VARCHAR(36) NOT NULL REFERENCES conversations(id) ON DELETE CASCADE,
    sender_account_id VARCHAR(36) NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
    text VARCHAR(2000) NOT NULL,
    reference_placement_id VARCHAR(36) REFERENCES moment_placements(id) ON DELETE SET NULL,
    sequence BIGINT NOT NULL,
    state VARCHAR(20) NOT NULL DEFAULT 'SENT' CHECK (state IN ('SENT', 'RECALLED')),
    client_mutation_id VARCHAR(64),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_conversation_messages_conv ON conversation_messages(conversation_id, sequence ASC);

-- 6. Conversation Watermarks (Read & Delivered Watermarks)
CREATE TABLE conversation_watermarks (
    conversation_id VARCHAR(36) NOT NULL REFERENCES conversations(id) ON DELETE CASCADE,
    account_id VARCHAR(36) NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
    last_read_sequence BIGINT NOT NULL DEFAULT 0,
    last_delivered_sequence BIGINT NOT NULL DEFAULT 0,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (conversation_id, account_id)
);
