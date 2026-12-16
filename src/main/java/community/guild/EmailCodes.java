package community.guild;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

import static org.springframework.http.HttpStatus.*;

@Service
class EmailCodes {
    static final int LIFETIME = 300, COOLDOWN = 60;
    private static final int MAX_GUESSES = 5;
    private static final Pattern EMAIL = Pattern.compile(
            "[a-z0-9!#$%&'*+/=?^_{}|~.-]{1,64}@[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?"
            + "(?:\\.[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?)*\\.[a-z]{2,63}");

    private final JdbcTemplate db;
    private final TransactionTemplate tx;
    private final CodeMailer mailer;
    private final SecureRandom random = new SecureRandom();
    // The key is deliberately ephemeral. A server restart invalidates outstanding codes.
    private final byte[] key = new byte[32];
    private final Map<String, ArrayDeque<Long>> quotas = new HashMap<>();

    EmailCodes(JdbcTemplate db, TransactionTemplate tx, CodeMailer mailer) {
        this.db = db;
        this.tx = tx;
        this.mailer = mailer;
        random.nextBytes(key);
    }

    static String normalize(String email) {
        String value = email == null ? "" : email.strip().toLowerCase(Locale.ROOT);
        if (value.length() > 254 || !EMAIL.matcher(value).matches()
                || value.startsWith(".") || value.contains("..") || value.contains(".@")) {
            throw new ResponseStatusException(BAD_REQUEST, "请填写有效的邮箱地址");
        }
        return value;
    }

    private byte[] proof(String email, String purpose, String code) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal((email + "\n" + purpose + "\n" + code).getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private synchronized void throttle(String address, long now) {
        ArrayDeque<Long> times = quotas.computeIfAbsent(address, k -> new ArrayDeque<>());
        long cutoff = now - Duration.ofHours(1).toMillis();
        while (!times.isEmpty() && times.getFirst() <= cutoff) times.removeFirst();
        if (times.size() >= 20) throw new ResponseStatusException(TOO_MANY_REQUESTS, "请求过于频繁，请稍后再试");
        times.addLast(now);
    }

    private record Challenge(String purpose, byte[] proof, long sent, int attempts) {}

    private Challenge lock(String email) {
        return db.query("SELECT * FROM guild_email_codes WHERE email = ? FOR UPDATE",
                (r, i) -> new Challenge(r.getString("purpose"), r.getBytes("proof"),
                        r.getLong("sent_ms"), r.getInt("attempts")), email)
                .stream().findFirst().orElse(null);
    }

    void send(String email, String purpose, String address) {
        if (!"register".equals(purpose) && !"login".equals(purpose))
            throw new ResponseStatusException(BAD_REQUEST, "请选择登录或注册");
        if (!mailer.configured())
            throw new ResponseStatusException(SERVICE_UNAVAILABLE, "尚未配置发信邮箱，请先完成邮件设置");
        String code = String.format(Locale.ROOT, "%06d", random.nextInt(1_000_000));
        byte[] hash = proof(email, purpose, code);
        long now = System.currentTimeMillis();
        // Reserve the address atomically without holding a connection during SMTP I/O.
        tx.executeWithoutResult(status -> {
            db.update("""
                    INSERT INTO guild_email_codes(email,purpose,proof,sent_ms) VALUES(?,?,?,0)
                    ON DUPLICATE KEY UPDATE email=email
                    """, email, purpose, hash);
            Challenge old = lock(email);
            long remaining = old.sent() + COOLDOWN * 1000L - now;
            if (remaining > 0) throw new ResponseStatusException(TOO_MANY_REQUESTS,
                    "请在 " + ((remaining + 999) / 1000) + " 秒后再获取验证码");
            throttle(address, now);
            db.update("UPDATE guild_email_codes SET purpose=?, proof=?, sent_ms=?, attempts=0 WHERE email=?",
                    purpose, hash, now, email);
        });
        try {
            mailer.send(email, code, purpose);
        } catch (RuntimeException ex) {
            db.update("DELETE FROM guild_email_codes WHERE email=? AND proof=? AND sent_ms=?", email, hash, now);
            throw ex;
        }
    }

    // Commit both failed-attempt counters and successful consumption before changing accounts.
    void consume(String email, String purpose, String code) {
        if (code == null || !code.matches("[0-9]{6}"))
            throw new ResponseStatusException(BAD_REQUEST, "请输入 6 位数字验证码");
        ResponseStatusException failure = tx.execute(status -> {
            Challenge challenge = lock(email);
            if (challenge == null || challenge.sent() + LIFETIME * 1000L <= System.currentTimeMillis())
                return new ResponseStatusException(BAD_REQUEST, "验证码已过期或已使用，请重新获取");
            if (challenge.attempts() >= MAX_GUESSES)
                return new ResponseStatusException(TOO_MANY_REQUESTS, "错误次数过多，请重新获取验证码");
            if (!challenge.purpose().equals(purpose) ||
                    !MessageDigest.isEqual(proof(email, purpose, code), challenge.proof())) {
                db.update("UPDATE guild_email_codes SET attempts=attempts+1 WHERE email=?", email);
                return new ResponseStatusException(BAD_REQUEST, "验证码不正确，请核对邮箱和操作类型");
            }
            db.update("DELETE FROM guild_email_codes WHERE email=?", email);
            return null;
        });
        if (failure != null) throw failure;
    }

    @Scheduled(fixedDelay = 600_000)
    void expire() {
        long now = System.currentTimeMillis();
        db.update("DELETE FROM guild_email_codes WHERE sent_ms <= ?", now - LIFETIME * 1000L);
        db.update("DELETE FROM guild_sessions WHERE expires_ms <= ?", now);
        synchronized (this) {
            quotas.values().removeIf(times -> times.isEmpty() || times.getLast() < now - 3_600_000L);
        }
    }
}
