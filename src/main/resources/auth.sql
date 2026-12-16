-- One member id owns the same content before and after email verification.
CREATE TABLE IF NOT EXISTS guild_accounts (
    member_id BIGINT NOT NULL PRIMARY KEY,
    email VARCHAR(254) CHARACTER SET ascii COLLATE ascii_bin NOT NULL UNIQUE,
    created_ms BIGINT NOT NULL,
    FOREIGN KEY (member_id) REFERENCES guild_members(id) ON DELETE CASCADE
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS guild_sessions (
    token_hash BINARY(32) NOT NULL PRIMARY KEY,
    member_id BIGINT NOT NULL,
    expires_ms BIGINT NOT NULL,
    INDEX session_expiry (expires_ms),
    FOREIGN KEY (member_id) REFERENCES guild_accounts(member_id) ON DELETE CASCADE
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS guild_email_codes (
    email VARCHAR(254) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,
    purpose ENUM('register','login') NOT NULL,
    proof BINARY(32) NOT NULL,
    sent_ms BIGINT NOT NULL,
    attempts TINYINT UNSIGNED NOT NULL DEFAULT 0,
    INDEX code_expiry (sent_ms)
) ENGINE=InnoDB;
