CREATE TABLE IF NOT EXISTS guild_members (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    token_hash BINARY(32) UNIQUE,
    nickname VARCHAR(20) NOT NULL,
    avatar TINYINT NOT NULL CHECK (avatar BETWEEN 0 AND 7)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS guild_jobs (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    member_id BIGINT NOT NULL,
    title VARCHAR(60) NOT NULL,
    world VARCHAR(48) NOT NULL,
    category VARCHAR(8) NOT NULL,
    location VARCHAR(80) NOT NULL,
    amount VARCHAR(24) NOT NULL,
    currency VARCHAR(24) NOT NULL,
    period VARCHAR(16) NOT NULL,
    description TEXT NOT NULL,
    icon TINYINT NOT NULL CHECK (icon BETWEEN 0 AND 11),
    created_ms BIGINT NOT NULL,
    demo_likes INT UNSIGNED NOT NULL DEFAULT 0,
    INDEX jobs_by_time (created_ms, id),
    FOREIGN KEY (member_id) REFERENCES guild_members(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS guild_comments (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    job_id BIGINT NOT NULL,
    member_id BIGINT NOT NULL,
    body VARCHAR(1000) NOT NULL,
    created_ms BIGINT NOT NULL,
    INDEX comments_by_job (job_id, created_ms, id),
    FOREIGN KEY (job_id) REFERENCES guild_jobs(id) ON DELETE CASCADE,
    FOREIGN KEY (member_id) REFERENCES guild_members(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS guild_reactions (
    job_id BIGINT NOT NULL,
    kind ENUM('like', 'save') NOT NULL,
    member_id BIGINT NOT NULL,
    PRIMARY KEY (job_id, kind, member_id),
    FOREIGN KEY (job_id) REFERENCES guild_jobs(id) ON DELETE CASCADE,
    FOREIGN KEY (member_id) REFERENCES guild_members(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
