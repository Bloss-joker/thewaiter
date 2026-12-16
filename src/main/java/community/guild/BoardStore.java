package community.guild;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;

import static community.guild.Board.*;
import static org.springframework.http.HttpStatus.FORBIDDEN;
import static org.springframework.http.HttpStatus.NOT_FOUND;

@Service
class BoardStore {
    private static final String JOBS = """
            SELECT j.*, m.nickname, m.avatar,
              COALESCE(NULLIF(p.contact, ''), m.nickname) AS contact,
              COALESCE(NULLIF(p.experience, ''), '经验不限') AS experience,
              COALESCE(NULLIF(p.education, ''), '学历不限') AS education,
              COALESCE(p.duties, '') AS duties, COALESCE(p.requirements, '') AS requirements,
              COALESCE(p.bonus, '') AS bonus,
              j.demo_likes + (SELECT COUNT(*) FROM guild_reactions
                WHERE job_id = j.id AND kind = 'like') AS likes,
              (SELECT COUNT(*) FROM guild_comments WHERE job_id = j.id) AS comment_count,
              EXISTS(SELECT 1 FROM guild_reactions
                WHERE job_id = j.id AND kind = 'like' AND member_id = ?) AS liked,
              EXISTS(SELECT 1 FROM guild_reactions
                WHERE job_id = j.id AND kind = 'save' AND member_id = ?) AS saved
            FROM guild_jobs j JOIN guild_members m ON m.id = j.member_id
            LEFT JOIN guild_positions p ON p.job_id = j.id
            """;
    private static final String COMMENTS = """
            SELECT c.*, m.nickname, m.avatar
            FROM guild_comments c JOIN guild_members m ON m.id = c.member_id
            """;

    private final JdbcTemplate db;
    private final JobFeedCache feed;

    BoardStore(JdbcTemplate db, JobFeedCache feed) {
        this.db = db;
        this.feed = feed;
    }

    Long lookup(byte[] digest) {
        return db.queryForList("""
                SELECT id FROM guild_members WHERE token_hash = ?
                AND NOT EXISTS (SELECT 1 FROM guild_accounts WHERE member_id = guild_members.id)
                """, Long.class, digest)
                .stream().findFirst().orElse(null);
    }

    @Transactional
    long addMember(byte[] digest, Profile profile) {
        db.update("INSERT INTO guild_members (token_hash, nickname, avatar) VALUES (?, ?, ?)",
                digest, profile.nickname(), profile.avatar());
        return lastId();
    }

    Profile profile(long viewer) {
        return db.queryForObject("SELECT nickname, avatar FROM guild_members WHERE id = ?",
                (rs, i) -> new Profile(rs.getString("nickname"), rs.getInt("avatar")), viewer);
    }

    Profile setProfile(long viewer, Profile profile) {
        db.update("UPDATE guild_members SET nickname = ?, avatar = ? WHERE id = ?",
                profile.nickname(), profile.avatar(), viewer);
        feed.invalidateAfterCommit();
        return profile;
    }

    List<Job> list(long viewer) {
        return viewer == 0 ? feed.get(() -> loadList(0)) : loadList(viewer);
    }

    private List<Job> loadList(long viewer) {
        return db.query(JOBS + " ORDER BY j.created_ms DESC, j.id DESC",
                jobMapper(viewer, null), viewer, viewer);
    }

    @Transactional(readOnly = true)
    Job detail(long viewer, long id) {
        List<Comment> comments = db.query(COMMENTS + " WHERE c.job_id = ? ORDER BY c.created_ms, c.id",
                commentMapper(viewer), id);
        return db.query(JOBS + " WHERE j.id = ?", jobMapper(viewer, comments), viewer, viewer, id)
                .stream().findFirst().orElseThrow(BoardStore::jobGone);
    }

    @Transactional
    Job create(long viewer, Draft draft) {
        long id = insertJob(viewer, draft, System.currentTimeMillis(), 0);
        feed.invalidateAfterCommit();
        return detail(viewer, id);
    }

    long insertJob(long member, Draft draft, long created, int demoLikes) {
        db.update("""
                INSERT INTO guild_jobs (member_id, title, world, category, location, amount,
                  currency, period, description, icon, created_ms, demo_likes)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, member, draft.title(), draft.world(), draft.category(), draft.location(),
                draft.amount(), draft.currency(), draft.period(), draft.description(), draft.icon(),
                created, demoLikes);
        long id = lastId();
        savePosition(id, draft);
        return id;
    }

    private void savePosition(long id, Draft draft) {
        if (draft.contact() == null && draft.experience() == null && draft.education() == null
                && draft.duties() == null && draft.requirements() == null && draft.bonus() == null) return;
        db.update("""
                INSERT INTO guild_positions (job_id, contact, experience, education, duties, requirements, bonus)
                VALUES (?, ?, ?, ?, ?, ?, ?) AS incoming
                ON DUPLICATE KEY UPDATE
                    contact = COALESCE(incoming.contact, guild_positions.contact),
                    experience = COALESCE(incoming.experience, guild_positions.experience),
                    education = COALESCE(incoming.education, guild_positions.education),
                    duties = COALESCE(incoming.duties, guild_positions.duties),
                    requirements = COALESCE(incoming.requirements, guild_positions.requirements),
                    bonus = COALESCE(incoming.bonus, guild_positions.bonus)
                """, id, draft.contact(), draft.experience(), draft.education(), draft.duties(),
                draft.requirements(), draft.bonus());
    }

    @Transactional
    Job edit(long viewer, long id, Draft draft) {
        requireOwner(viewer, lockJob(id));
        db.update("""
                UPDATE guild_jobs SET title = ?, world = ?, category = ?, location = ?, amount = ?,
                  currency = ?, period = ?, description = ?, icon = ? WHERE id = ?
                """, draft.title(), draft.world(), draft.category(), draft.location(), draft.amount(),
                draft.currency(), draft.period(), draft.description(), draft.icon(), id);
        savePosition(id, draft);
        feed.invalidateAfterCommit();
        return detail(viewer, id);
    }

    @Transactional
    void deleteJob(long viewer, long id) {
        requireOwner(viewer, lockJob(id));
        db.update("DELETE FROM guild_jobs WHERE id = ?", id);
        feed.invalidateAfterCommit();
    }

    @Transactional
    Job react(long viewer, long id, String kind, boolean active) {
        lockJob(id);
        if (active) {
            db.update("""
                    INSERT INTO guild_reactions (job_id, member_id, kind)
                    VALUES (?, ?, ?) ON DUPLICATE KEY UPDATE kind = ?
                    """, id, viewer, kind, kind);
        } else {
            db.update("DELETE FROM guild_reactions WHERE job_id = ? AND member_id = ? AND kind = ?",
                    id, viewer, kind);
        }
        if ("like".equals(kind)) feed.invalidateAfterCommit();
        return detail(viewer, id);
    }

    @Transactional
    Comment comment(long viewer, long id, String body) {
        lockJob(id);
        long created = insertComment(viewer, id, body, System.currentTimeMillis());
        feed.invalidateAfterCommit();
        return db.queryForObject(COMMENTS + " WHERE c.id = ?", commentMapper(viewer), created);
    }

    long insertComment(long member, long job, String body, long created) {
        db.update("INSERT INTO guild_comments (member_id, job_id, body, created_ms) VALUES (?, ?, ?, ?)",
                member, job, body, created);
        return lastId();
    }

    @Transactional
    void deleteComment(long viewer, long id) {
        long owner = db.queryForList("SELECT member_id FROM guild_comments WHERE id = ? FOR UPDATE",
                        Long.class, id).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "这条回复已不存在"));
        requireOwner(viewer, owner);
        db.update("DELETE FROM guild_comments WHERE id = ?", id);
        feed.invalidateAfterCommit();
    }

    // Use the same transaction/connection as the preceding insert, including during seeding.
    private long lastId() {
        return db.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    private long lockJob(long id) {
        return db.queryForList("SELECT member_id FROM guild_jobs WHERE id = ? FOR UPDATE", Long.class, id)
                .stream().findFirst().orElseThrow(BoardStore::jobGone);
    }

    private static ResponseStatusException jobGone() {
        return new ResponseStatusException(NOT_FOUND, "这个岗位已不存在");
    }

    private static void requireOwner(long viewer, long owner) {
        if (viewer != owner) throw new ResponseStatusException(FORBIDDEN, "仅作者可以修改或删除");
    }

    private static RowMapper<Job> jobMapper(long viewer, List<Comment> comments) {
        return (rs, i) -> new Job(rs.getLong("id"), rs.getString("title"), rs.getString("world"),
                rs.getString("category"), rs.getString("location"), rs.getString("amount"),
                rs.getString("currency"), rs.getString("period"), rs.getString("description"),
                rs.getInt("icon"), rs.getString("nickname"), rs.getInt("avatar"),
                Instant.ofEpochMilli(rs.getLong("created_ms")), rs.getLong("likes"),
                rs.getLong("comment_count"), rs.getBoolean("liked"), rs.getBoolean("saved"),
                rs.getLong("member_id") == viewer, comments, rs.getString("contact"),
                rs.getString("experience"), rs.getString("education"), rs.getString("duties"),
                rs.getString("requirements"), rs.getString("bonus"));
    }

    private static RowMapper<Comment> commentMapper(long viewer) {
        return (rs, i) -> new Comment(rs.getLong("id"), rs.getString("body"), rs.getString("nickname"),
                rs.getInt("avatar"), Instant.ofEpochMilli(rs.getLong("created_ms")),
                rs.getLong("member_id") == viewer);
    }
}
