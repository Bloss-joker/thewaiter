CREATE TABLE IF NOT EXISTS guild_positions (
    job_id BIGINT NOT NULL PRIMARY KEY,
    contact VARCHAR(30),
    experience VARCHAR(40),
    education VARCHAR(40),
    duties TEXT,
    requirements TEXT,
    bonus TEXT,
    FOREIGN KEY (job_id) REFERENCES guild_jobs(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
