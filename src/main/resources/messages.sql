CREATE TABLE IF NOT EXISTS guild_resumes (
    member_id BIGINT NOT NULL PRIMARY KEY,
    intro VARCHAR(1000) NOT NULL,
    understanding VARCHAR(1000) NOT NULL,
    ideas VARCHAR(2000) NOT NULL,
    wish VARCHAR(200) NOT NULL,
    FOREIGN KEY (member_id) REFERENCES guild_members(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Job metadata is a snapshot. Removing a job must not delete its participants' mail.
CREATE TABLE IF NOT EXISTS guild_chats (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    job_id BIGINT NOT NULL,
    applicant_id BIGINT NOT NULL,
    recruiter_id BIGINT NOT NULL,
    title VARCHAR(60) NOT NULL,
    world VARCHAR(48) NOT NULL,
    icon TINYINT NOT NULL,
    updated_ms BIGINT NOT NULL,
    last_message_id BIGINT,
    UNIQUE KEY one_application (applicant_id, job_id),
    INDEX recruiter_chats (recruiter_id, updated_ms),
    FOREIGN KEY (applicant_id) REFERENCES guild_members(id),
    FOREIGN KEY (recruiter_id) REFERENCES guild_members(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS guild_messages (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    chat_id BIGINT NOT NULL,
    sender_id BIGINT NOT NULL,
    recipient_id BIGINT NOT NULL,
    body TEXT NOT NULL,
    is_resume BOOLEAN NOT NULL,
    is_read BOOLEAN NOT NULL DEFAULT FALSE,
    created_ms BIGINT NOT NULL,
    INDEX message_thread (chat_id, id),
    INDEX inbox_unread (recipient_id, is_read, chat_id, id),
    FOREIGN KEY (chat_id) REFERENCES guild_chats(id),
    FOREIGN KEY (sender_id) REFERENCES guild_members(id),
    FOREIGN KEY (recipient_id) REFERENCES guild_members(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- One chat per applicant and job. A joined offer is the employee record.
CREATE TABLE IF NOT EXISTS guild_offers (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    chat_id BIGINT NOT NULL UNIQUE,
    status ENUM('PENDING','JOINED','DECLINED') NOT NULL DEFAULT 'PENDING',
    title VARCHAR(60) NOT NULL,
    world VARCHAR(48) NOT NULL,
    location VARCHAR(80) NOT NULL,
    amount VARCHAR(24) NOT NULL,
    currency VARCHAR(24) NOT NULL,
    period VARCHAR(16) NOT NULL,
    offered_ms BIGINT NOT NULL,
    joined_ms BIGINT,
    CHECK ((status = 'JOINED') = (joined_ms IS NOT NULL)),
    FOREIGN KEY (chat_id) REFERENCES guild_chats(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
