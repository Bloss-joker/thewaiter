package community.guild;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static community.guild.ChannelApi.*;
import static org.springframework.http.HttpStatus.FORBIDDEN;
import static org.springframework.http.HttpStatus.NOT_FOUND;

@Service
class ChannelStore {
    private static final String POSTS = """
            SELECT p.id, p.kind, p.body, p.created_ms, p.member_id,
                   COALESCE(m.nickname, p.demo_author) AS author,
                   COALESCE(m.avatar, p.demo_avatar) AS avatar,
                   p.demo_likes + (SELECT COUNT(*) FROM guild_channel_likes
                                  WHERE post_id = p.id) AS likes,
                   EXISTS(SELECT 1 FROM guild_channel_likes
                          WHERE post_id = p.id AND member_id = ?) AS liked
            FROM guild_channel_posts p LEFT JOIN guild_members m ON m.id = p.member_id
            """;

    private static final String REPLIES = """
            SELECT r.id, r.post_id, r.body, r.created_ms, r.member_id,
                   COALESCE(m.nickname, r.demo_author) AS author,
                   COALESCE(m.avatar, r.demo_avatar) AS avatar
            FROM guild_channel_replies r LEFT JOIN guild_members m ON m.id = r.member_id
            """;

    private final JdbcTemplate db;

    ChannelStore(JdbcTemplate db) {
        this.db = db;
    }

    @Transactional(readOnly = true)
    List<Post> list(long viewer) {
        return read(viewer, null);
    }

    // Fetch replies in one pass for either the entire timeline or a single updated thread.
    private List<Post> read(long viewer, Long postId) {
        Map<Long, List<Reply>> replies = new HashMap<>();
        String replyFilter = postId == null ? "" : " WHERE r.post_id = ?";
        db.query(REPLIES + replyFilter + " ORDER BY r.post_id, r.created_ms, r.id", rs -> {
            replies.computeIfAbsent(rs.getLong("post_id"), ignored -> new ArrayList<>()).add(new Reply(
                    rs.getLong("id"), rs.getString("author"), rs.getInt("avatar"),
                    rs.getString("body"), Instant.ofEpochMilli(rs.getLong("created_ms")),
                    viewer == rs.getLong("member_id")));
        }, postId == null ? new Object[0] : new Object[]{postId});

        String postFilter = postId == null ? "" : " WHERE p.id = ?";
        return db.query(POSTS + postFilter + " ORDER BY p.created_ms DESC, p.id DESC",
                (rs, index) -> new Post(rs.getLong("id"), rs.getString("kind"), rs.getString("author"),
                        rs.getInt("avatar"), rs.getString("body"), Instant.ofEpochMilli(rs.getLong("created_ms")),
                        rs.getLong("likes"), rs.getBoolean("liked"), viewer == rs.getLong("member_id"),
                        replies.getOrDefault(rs.getLong("id"), List.of())),
                postId == null ? new Object[]{viewer} : new Object[]{viewer, postId});
    }

    @Transactional
    Post publish(long viewer, String kind, String body) {
        db.update("INSERT INTO guild_channel_posts (member_id, kind, body, created_ms) VALUES (?, ?, ?, ?)",
                viewer, kind, body, System.currentTimeMillis());
        return read(viewer, db.queryForObject("SELECT LAST_INSERT_ID()", Long.class)).getFirst();
    }

    @Transactional
    Post reply(long viewer, long postId, String body) {
        lockPost(postId);
        db.update("INSERT INTO guild_channel_replies (post_id, member_id, body, created_ms) VALUES (?, ?, ?, ?)",
                postId, viewer, body, System.currentTimeMillis());
        return read(viewer, postId).getFirst();
    }

    @Transactional
    Post like(long viewer, long postId, boolean active) {
        lockPost(postId);
        if (active) {
            db.update("""
                    INSERT INTO guild_channel_likes (post_id, member_id) VALUES (?, ?)
                    ON DUPLICATE KEY UPDATE member_id = ?
                    """, postId, viewer, viewer);
        } else {
            db.update("DELETE FROM guild_channel_likes WHERE post_id = ? AND member_id = ?", postId, viewer);
        }
        return read(viewer, postId).getFirst();
    }

    @Transactional
    void remove(long viewer, long postId) {
        requireOwner(viewer, lockPost(postId));
        db.update("DELETE FROM guild_channel_posts WHERE id = ?", postId);
    }

    @Transactional
    void removeReply(long viewer, long replyId) {
        long owner = db.queryForList(
                "SELECT COALESCE(member_id, 0) FROM guild_channel_replies WHERE id = ? FOR UPDATE",
                Long.class, replyId).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "这条回复已不存在"));
        requireOwner(viewer, owner);
        db.update("DELETE FROM guild_channel_replies WHERE id = ?", replyId);
    }

    // Official and demo messages have no member ID. Visitor IDs start at 1.
    private long lockPost(long id) {
        return db.queryForList("SELECT COALESCE(member_id, 0) FROM guild_channel_posts WHERE id = ? FOR UPDATE",
                        Long.class, id).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "这条发言已不存在"));
    }

    private static void requireOwner(long viewer, long owner) {
        if (owner == 0 || viewer != owner) {
            throw new ResponseStatusException(FORBIDDEN, "只能删除自己发布的内容");
        }
    }
}
