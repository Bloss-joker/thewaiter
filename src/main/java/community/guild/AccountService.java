package community.guild;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.security.SecureRandom;
import java.util.HexFormat;

import static org.springframework.http.HttpStatus.CONFLICT;
import static community.guild.VisitorAccess.digest;

@Service
class AccountService {
    static final String SESSION = "guild_session";
    static final int SESSION_SECONDS = 30 * 24 * 60 * 60;
    private final JdbcTemplate db;
    private final JobFeedCache feed;
    private final SecureRandom random = new SecureRandom();

    AccountService(JdbcTemplate db, JobFeedCache feed) {
        this.db = db;
        this.feed = feed;
    }

    Long lookup(String token) {
        if (!token.matches("[0-9a-f]{64}")) return null;
        return db.queryForList("""
                SELECT member_id FROM guild_sessions WHERE token_hash=? AND expires_ms>?
                """, Long.class, digest(HexFormat.of().parseHex(token)), System.currentTimeMillis())
                .stream().findFirst().orElse(null);
    }

    String maskedEmail(long member) {
        String email = db.queryForObject("SELECT email FROM guild_accounts WHERE member_id=?", String.class, member);
        return mask(email);
    }

    static String mask(String email) {
        int at = email.indexOf('@');
        return email.substring(0, Math.min(2, Math.max(1, at - 1))) + "***" + email.substring(at);
    }

    @Transactional
    String register(long guest, String email, String nickname) {
        db.queryForObject("SELECT id FROM guild_members WHERE id=? FOR UPDATE", Long.class, guest);
        // Preserve the same primary key for all existing content. Null hashes identify demo authors.
        db.update("INSERT INTO guild_accounts(member_id,email,created_ms) VALUES(?,?,?)",
                guest, email, System.currentTimeMillis());
        db.update("UPDATE guild_members SET token_hash=?, nickname=COALESCE(?,nickname) WHERE id=?",
                digest(randomToken()), nickname, guest);
        if (nickname != null) feed.invalidateAfterCommit();
        return newSession(guest);
    }

    @Transactional
    String login(String email) {
        long member = db.queryForList("SELECT member_id FROM guild_accounts WHERE email=?", Long.class, email)
                .stream().findFirst().orElseThrow(() ->
                        new ResponseStatusException(CONFLICT, "该邮箱尚未注册，请切换到注册并重新获取验证码"));
        return newSession(member);
    }

    private byte[] randomToken() {
        byte[] token = new byte[32];
        random.nextBytes(token);
        return token;
    }

    private String newSession(long member) {
        byte[] token = randomToken();
        db.update("INSERT INTO guild_sessions(token_hash,member_id,expires_ms) VALUES(?,?,?)",
                digest(token), member, System.currentTimeMillis() + SESSION_SECONDS * 1000L);
        return HexFormat.of().formatHex(token);
    }

    void logout(String token) {
        if (token != null && token.matches("[0-9a-f]{64}"))
            db.update("DELETE FROM guild_sessions WHERE token_hash=?", digest(HexFormat.of().parseHex(token)));
    }
}
