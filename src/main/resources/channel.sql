-- Seed authors are snapshots. They never create login identities or affect the job-board bootstrap.
CREATE TABLE IF NOT EXISTS guild_channel_posts (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    member_id BIGINT,
    kind ENUM('公告', '系统', '吐槽', '闲聊', '脑洞', '求助') NOT NULL,
    body VARCHAR(1500) NOT NULL,
    created_ms BIGINT NOT NULL,
    demo_number SMALLINT UNSIGNED UNIQUE,
    demo_author VARCHAR(20),
    demo_avatar TINYINT,
    demo_likes INT UNSIGNED NOT NULL DEFAULT 0,
    CHECK ((member_id IS NULL AND demo_number IS NOT NULL AND demo_author IS NOT NULL AND demo_avatar IS NOT NULL)
        OR (member_id IS NOT NULL AND demo_number IS NULL AND kind NOT IN ('公告','系统'))),
    INDEX channel_timeline (created_ms, id),
    FOREIGN KEY (member_id) REFERENCES guild_members(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS guild_channel_replies (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    post_id BIGINT NOT NULL,
    member_id BIGINT,
    body VARCHAR(600) NOT NULL,
    created_ms BIGINT NOT NULL,
    demo_author VARCHAR(20),
    demo_avatar TINYINT,
    CHECK (member_id IS NOT NULL OR (demo_author IS NOT NULL AND demo_avatar IS NOT NULL)),
    INDEX channel_thread (post_id, created_ms, id),
    FOREIGN KEY (post_id) REFERENCES guild_channel_posts(id) ON DELETE CASCADE,
    FOREIGN KEY (member_id) REFERENCES guild_members(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS guild_channel_likes (
    post_id BIGINT NOT NULL,
    member_id BIGINT NOT NULL,
    PRIMARY KEY (post_id, member_id),
    FOREIGN KEY (post_id) REFERENCES guild_channel_posts(id) ON DELETE CASCADE,
    FOREIGN KEY (member_id) REFERENCES guild_members(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
