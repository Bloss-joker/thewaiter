CREATE TABLE IF NOT EXISTS guild_interview_questions (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    chat_id BIGINT NOT NULL,
    question VARCHAR(240) NOT NULL,
    answer VARCHAR(500),
    INDEX interview_questions (chat_id, id),
    FOREIGN KEY (chat_id) REFERENCES guild_chats(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS guild_interview_decisions (
    chat_id BIGINT NOT NULL PRIMARY KEY,
    accepted BOOLEAN NOT NULL,
    body VARCHAR(500) NOT NULL,
    FOREIGN KEY (chat_id) REFERENCES guild_chats(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Mark real notification IDs so text typed by a member cannot impersonate a system event.
CREATE TABLE IF NOT EXISTS guild_interview_notices (
    message_id BIGINT NOT NULL PRIMARY KEY,
    FOREIGN KEY (message_id) REFERENCES guild_messages(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
