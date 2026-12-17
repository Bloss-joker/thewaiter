CREATE TABLE IF NOT EXISTS guild_companies (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    owner_id BIGINT NOT NULL UNIQUE,
    name VARCHAR(32) NOT NULL,
    icon TINYINT NOT NULL CHECK (icon BETWEEN 0 AND 11),
    description VARCHAR(500) NOT NULL,
    culture VARCHAR(120) NOT NULL,
    assets VARCHAR(8) NOT NULL DEFAULT '',
    created_ms BIGINT NOT NULL,
    FOREIGN KEY (owner_id) REFERENCES guild_members(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS guild_company_jobs (
    job_id BIGINT NOT NULL PRIMARY KEY,
    company_id BIGINT NOT NULL,
    UNIQUE KEY company_job (company_id, job_id),
    FOREIGN KEY (company_id) REFERENCES guild_companies(id) ON DELETE CASCADE,
    FOREIGN KEY (job_id) REFERENCES guild_jobs(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Consent is scoped to a particular job link. A later re-link cannot restore old consent.
CREATE TABLE IF NOT EXISTS guild_company_members (
    company_id BIGINT NOT NULL,
    job_id BIGINT NOT NULL,
    member_id BIGINT NOT NULL,
    PRIMARY KEY (company_id, job_id, member_id),
    INDEX company_member (company_id, member_id),
    FOREIGN KEY (company_id, job_id) REFERENCES guild_company_jobs(company_id, job_id) ON DELETE CASCADE,
    FOREIGN KEY (member_id) REFERENCES guild_members(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS guild_company_notices (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    company_id BIGINT NOT NULL,
    body VARCHAR(600) NOT NULL,
    created_ms BIGINT NOT NULL,
    INDEX company_notices (company_id, id),
    FOREIGN KEY (company_id) REFERENCES guild_companies(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS guild_company_history (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    company_id BIGINT NOT NULL,
    body VARCHAR(180) NOT NULL,
    created_ms BIGINT NOT NULL,
    INDEX company_history (company_id, id),
    FOREIGN KEY (company_id) REFERENCES guild_companies(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS guild_company_messages (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    company_id BIGINT NOT NULL,
    sender_id BIGINT NOT NULL,
    body VARCHAR(500) NOT NULL,
    created_ms BIGINT NOT NULL,
    INDEX company_messages (company_id, id),
    FOREIGN KEY (company_id) REFERENCES guild_companies(id) ON DELETE CASCADE,
    FOREIGN KEY (sender_id) REFERENCES guild_members(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
