package community.guild;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;

import static community.guild.Messaging.*;
import static org.springframework.http.HttpStatus.CONFLICT;
import static org.springframework.http.HttpStatus.FORBIDDEN;
import static org.springframework.http.HttpStatus.NOT_FOUND;

@Service
class ChatStore {
    private final JdbcTemplate db;
    private final CallSignals calls;
    private final boolean seed;

    ChatStore(JdbcTemplate db, CallSignals calls, @Value("${guild.seed:false}") boolean seed) {
        this.db = db;
        this.calls = calls;
        this.seed = seed;
    }

    Resume resume(long viewer) {
        return db.query("SELECT * FROM guild_resumes WHERE member_id = ?",
                (r, i) -> new Resume(r.getString("intro"), r.getString("understanding"),
                        r.getString("ideas"), r.getString("wish")), viewer)
                .stream().findFirst().orElse(Resume.EMPTY);
    }

    Resume saveResume(long viewer, Resume value) {
        db.update("""
                INSERT INTO guild_resumes (member_id, intro, understanding, ideas, wish)
                VALUES (?, ?, ?, ?, ?) AS incoming
                ON DUPLICATE KEY UPDATE intro=incoming.intro, understanding=incoming.understanding,
                    ideas=incoming.ideas, wish=incoming.wish
                """, viewer, value.intro(), value.understanding(), value.ideas(), value.wish());
        return value;
    }

    private static final String OFFER_FIELDS = """
            o.id AS offer_id, o.status, o.title AS offer_title, o.world AS offer_world,
            o.location, o.amount, o.currency, o.period, o.offered_ms, o.joined_ms
            """;

    private static final String SUMMARY = "SELECT " + OFFER_FIELDS + """
            , c.id, c.job_id, c.recruiter_id, c.updated_ms, j.id IS NULL AS deleted,
                COALESCE(j.title, c.title) AS title, COALESCE(j.world, c.world) AS world,
                COALESCE(j.icon, c.icon) AS icon, r.token_hash IS NULL AS demo,
                COALESCE(NULLIF(p.contact, ''), r.nickname) AS employer, r.avatar AS employer_avatar,
                a.nickname AS applicant, a.avatar AS applicant_avatar,
                CASE WHEN m.is_resume THEN '[伪简历]' ELSE LEFT(COALESCE(m.body, ''), 100) END AS preview,
                (SELECT COUNT(*) FROM guild_messages u
                  WHERE u.chat_id=c.id AND u.recipient_id=? AND u.is_read=FALSE) AS unread
            FROM guild_chats c
            JOIN guild_members r ON r.id=c.recruiter_id
            JOIN guild_members a ON a.id=c.applicant_id
            LEFT JOIN guild_jobs j ON j.id=c.job_id
            LEFT JOIN guild_positions p ON p.job_id=c.job_id
            LEFT JOIN guild_messages m ON m.id=c.last_message_id
            LEFT JOIN guild_offers o ON o.chat_id=c.id
            """;

    private RowMapper<Chat> summary(long viewer) {
        return (r, i) -> {
            boolean recruiter = r.getLong("recruiter_id") == viewer;
            String peer = recruiter ? "applicant" : "employer";
            return new Chat(r.getLong("id"), r.getLong("job_id"), r.getString("title"),
                    r.getString("world"), r.getInt("icon"), r.getBoolean("deleted"),
                    r.getString(peer), r.getInt(peer + "_avatar"), recruiter, r.getBoolean("demo"),
                    r.getString("preview"), Instant.ofEpochMilli(r.getLong("updated_ms")), r.getLong("unread"),
                    offerFromRow(r));
        };
    }

    @Transactional
    List<Chat> chats(long viewer) {
        if (seed) invite(viewer);
        return db.query(SUMMARY + """
                WHERE c.applicant_id=? OR (c.recruiter_id=? AND c.last_message_id IS NOT NULL)
                ORDER BY c.updated_ms DESC, c.id DESC
                """, summary(viewer), viewer, viewer, viewer);
    }

    private record Posting(long id, long owner, String title, String world, int icon) {}
    private static final RowMapper<Posting> POSTING = (r, i) -> new Posting(r.getLong("id"),
            r.getLong("member_id"), r.getString("title"), r.getString("world"), r.getInt("icon"));

    /** Serialize first visits and clicks from two tabs of the same applicant. */
    private void lockApplicant(long viewer) {
        db.queryForObject("SELECT id FROM guild_members WHERE id=? FOR UPDATE", Long.class, viewer);
    }

    @Transactional
    Chat open(long viewer, long jobId) {
        lockApplicant(viewer);
        Posting job = db.query("SELECT * FROM guild_jobs WHERE id=?", POSTING, jobId)
                .stream().findFirst().orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "岗位不存在或已下架"));
        if (job.owner() == viewer) throw invalid("不能与自己发起沟通");
        String byApplication = SUMMARY + " WHERE c.applicant_id=? AND c.job_id=?";
        List<Chat> existing = db.query(byApplication, summary(viewer), viewer, viewer, jobId);
        if (!existing.isEmpty()) return existing.getFirst();
        startChat(viewer, job, System.currentTimeMillis());
        return db.queryForObject(byApplication, summary(viewer), viewer, viewer, jobId);
    }

    private long startChat(long viewer, Posting job, long time) {
        db.update("""
                INSERT INTO guild_chats (applicant_id, recruiter_id, job_id, title, world, icon, updated_ms)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, viewer, job.owner(), job.id(), job.title(), job.world(), job.icon(), time);
        return db.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    private void invite(long viewer) {
        lockApplicant(viewer);
        List<Posting> invitations = db.query("""
                SELECT j.* FROM guild_jobs j JOIN guild_members m ON m.id=j.member_id
                WHERE m.token_hash IS NULL AND j.title IN ('霍格沃茨夜巡员','周一取消委员会干事')
                  AND NOT EXISTS (SELECT 1 FROM guild_chats c WHERE c.job_id=j.id AND c.applicant_id=?)
                ORDER BY j.id
                """, POSTING, viewer);
        for (var job : invitations) {
            boolean castle = job.title().equals("霍格沃茨夜巡员");
            String text = castle ? "你好！今晚城堡的楼梯又换了方向。我们在招夜巡员，想带上提灯来试一圈吗？"
                    : "公会正在征集取消周一的提案，不用写简历。你想把空出来的这一天拿来做什么？";
            long time = System.currentTimeMillis() - (castle ? 3L : 26L) * 60_000;
            append(startChat(viewer, job, time), job.owner(), viewer, text, false, time);
        }
    }

    record Members(long applicant, long recruiter, long jobId, String title, boolean demo) {
        long peer(long viewer) { return applicant == viewer ? recruiter : applicant; }
    }

    // Always scope to the current viewer, including the signaling and read-receipt routes.
    Members members(long viewer, long id, boolean lock) {
        return db.query("""
                SELECT applicant_id, recruiter_id, job_id, title,
                    (SELECT token_hash IS NULL FROM guild_members WHERE id=c.recruiter_id) AS demo
                FROM guild_chats c WHERE id=? AND (applicant_id=? OR recruiter_id=?)
                """ + (lock ? " FOR UPDATE" : ""), (r, i) -> new Members(r.getLong("applicant_id"),
                        r.getLong("recruiter_id"), r.getLong("job_id"), r.getString("title"),
                        r.getBoolean("demo")), id, viewer, viewer)
                .stream().findFirst().orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "找不到这个会话"));
    }

    private static Offer offerFromRow(ResultSet row) throws SQLException {
        if (row.getObject("offer_id") == null) return null;
        Long joined = row.getObject("joined_ms", Long.class);
        return new Offer(row.getLong("offer_id"), OfferStatus.valueOf(row.getString("status")),
                row.getString("offer_title"), row.getString("offer_world"), row.getString("location"),
                row.getString("amount"), row.getString("currency"), row.getString("period"),
                Instant.ofEpochMilli(row.getLong("offered_ms")), joined == null ? null : Instant.ofEpochMilli(joined));
    }

    // All offer writers hold the chat lock, including the virtual contact's first reply.
    private Offer offer(long chat) {
        return db.query("SELECT " + OFFER_FIELDS + " FROM guild_offers o WHERE o.chat_id=? FOR UPDATE",
                (row, i) -> offerFromRow(row), chat).stream().findFirst().orElse(null);
    }

    private boolean createOffer(long chat, Members members, long now) {
        return db.update("""
                INSERT INTO guild_offers (chat_id, title, world, location, amount, currency, period, offered_ms)
                SELECT ?, title, world, location, amount, currency, period, ? FROM guild_jobs
                WHERE id=? AND member_id=?
                """, chat, now, members.jobId(), members.recruiter()) == 1;
    }

    private boolean hasWritten(long chat, long sender) {
        return !db.queryForList("""
                SELECT m.id FROM guild_messages m WHERE m.chat_id=? AND m.sender_id=?
                AND NOT EXISTS (SELECT 1 FROM guild_interview_notices n WHERE n.message_id=m.id) LIMIT 1
                """, Long.class, chat, sender).isEmpty();
    }

    // Called within the interview transaction, holding the same chat lock as normal messages.
    void interviewNotice(long chat, Members members, long sender, String text) {
        Message message = append(chat, sender, members.peer(sender), "【反向面试】" + text,
                false, System.currentTimeMillis());
        db.update("INSERT INTO guild_interview_notices (message_id) VALUES (?)", message.id());
    }

    @Transactional
    Offer inviteToJob(long viewer, long chat) {
        Members members = members(viewer, chat, true);
        if (members.recruiter() != viewer) throw new ResponseStatusException(FORBIDDEN, "仅岗位发布者可以邀请入职");
        if (!hasWritten(chat, members.applicant())) throw new ResponseStatusException(CONFLICT, "请等待求职者发来消息");
        Offer existing = offer(chat);
        if (existing != null) {
            if (existing.status() == OfferStatus.PENDING) return existing;
            throw new ResponseStatusException(CONFLICT, "对方已处理这份邀请");
        }
        long now = System.currentTimeMillis();
        if (!createOffer(chat, members, now)) throw new ResponseStatusException(CONFLICT, "岗位已下架");
        Offer sent = offer(chat);
        append(chat, viewer, members.applicant(), "邀请你入职「" + sent.title() + "」", false, now);
        return sent;
    }

    @Transactional
    Offer decide(long viewer, long chat, Decision decision) {
        Members members = members(viewer, chat, true);
        if (members.applicant() != viewer) throw new ResponseStatusException(FORBIDDEN, "仅收到邀请的求职者可以决定");
        if (decision.accept() == null || decision.offerId() <= 0) throw invalid("请选择要处理的邀请和入职意向");
        Offer current = offer(chat);
        if (current == null || current.id() != decision.offerId())
            throw new ResponseStatusException(CONFLICT, "邀请不存在或已变更，请刷新消息");
        OfferStatus status = decision.accept() ? OfferStatus.JOINED : OfferStatus.DECLINED;
        if (current.status() == status) return current;
        if (current.status() != OfferStatus.PENDING) throw new ResponseStatusException(CONFLICT, "你已处理这份邀请");
        if (db.queryForList("SELECT id FROM guild_jobs WHERE id=? AND member_id=? FOR SHARE",
                Long.class, members.jobId(), members.recruiter()).isEmpty())
            throw new ResponseStatusException(CONFLICT, "岗位已下架，邀请已失效");
        long now = System.currentTimeMillis();
        db.update("UPDATE guild_offers SET status=?, joined_ms=? WHERE id=?",
                status.name(), decision.accept() ? now : null, current.id());
        String action = decision.accept() ? "已确认入职" : "已拒绝入职邀请";
        append(chat, viewer, members.recruiter(), action + "「" + current.title() + "」", false, now);
        return offer(chat);
    }

    @Transactional(readOnly = true)
    List<Employee> employees(long viewer, long job) {
        long owner = db.queryForList("SELECT member_id FROM guild_jobs WHERE id=?", Long.class, job)
                .stream().findFirst().orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "岗位已下架"));
        if (owner != viewer) throw new ResponseStatusException(FORBIDDEN, "仅岗位发布者可以查看员工列表");
        return db.query("""
                SELECT c.id, a.nickname, a.avatar, o.joined_ms
                FROM guild_chats c JOIN guild_offers o ON o.chat_id=c.id
                JOIN guild_members a ON a.id=c.applicant_id
                WHERE c.job_id=? AND c.recruiter_id=? AND o.status='JOINED'
                ORDER BY o.joined_ms DESC, c.id DESC
                """, (row, i) -> new Employee(row.getLong("id"), row.getString("nickname"),
                row.getInt("avatar"), Instant.ofEpochMilli(row.getLong("joined_ms"))), job, viewer);
    }

    List<Message> messages(long viewer, long id) {
        members(viewer, id, false);
        return db.query("SELECT * FROM guild_messages WHERE chat_id=? ORDER BY id",
                (r, i) -> new Message(r.getLong("id"), viewer == r.getLong("sender_id"),
                        r.getString("body"), Instant.ofEpochMilli(r.getLong("created_ms")),
                        r.getBoolean("is_resume")), id);
    }

    @Transactional
    Message send(long viewer, long id, Send request) {
        Members members = members(viewer, id, true);
        String text;
        if (request.resume()) {
            Resume current = resume(viewer);
            if (request.expected() != null && !request.expected().equals(current))
                throw new ResponseStatusException(CONFLICT, "伪简历已更新，请重新预览后发送");
            text = current.snapshot();
        } else {
            text = request.text();
        }
        long to = members.peer(viewer);
        boolean demoApplicant = members.demo() && members.applicant() == viewer;
        boolean firstToDemo = demoApplicant && !hasWritten(id, viewer);
        Message outbound = append(id, viewer, to, text, request.resume(), System.currentTimeMillis());
        if (demoApplicant && offer(id) == null && createOffer(id, members, System.currentTimeMillis())) {
            String response = firstToDemo ? switch (members.title()) {
                case "霍格沃茨夜巡员" -> "那就今晚九点在礼堂门口碰头。记得带猫头鹰，遇到会转弯的楼梯千万别追！";
                case "周一取消委员会干事" -> "收到！你的发言已进入议程。第一次会议定在周二，周一我们先休息。";
                default -> "收到啦！应聘「" + members.title() + "」不用解释空窗期。第一天上班，你想先改掉哪条规定？";
            } : "欢迎回来！";
            append(id, to, viewer, response + "\n已向你发出入职邀请。", false, System.currentTimeMillis());
        }
        return outbound;
    }

    private Message append(long chat, long from, long to, String body, boolean resume, long time) {
        db.update("""
                INSERT INTO guild_messages (chat_id, sender_id, recipient_id, body, is_resume, created_ms)
                VALUES (?, ?, ?, ?, ?, ?)
                """, chat, from, to, body, resume, time);
        long id = db.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        db.update("UPDATE guild_chats SET updated_ms=?, last_message_id=? WHERE id=?", time, id, chat);
        return new Message(id, true, body, Instant.ofEpochMilli(time), resume);
    }

    void read(long viewer, long id, long lastId) {
        members(viewer, id, false);
        if (lastId < 0) throw invalid("无效的已读位置");
        db.update("""
                UPDATE guild_messages SET is_read=TRUE
                WHERE recipient_id=? AND is_read=FALSE AND chat_id=? AND id<=?
                """, viewer, id, lastId);
    }

    Inbox inbox(long viewer) {
        long unread = db.queryForObject("SELECT COUNT(*) FROM guild_messages WHERE recipient_id=? AND is_read=FALSE",
                Long.class, viewer);
        return new Inbox(unread, calls.take(viewer));
    }

    void signal(long viewer, long id, Call call) {
        Members members = members(viewer, id, false);
        if (members.demo()) throw invalid("虚拟联系人暂不支持语音通话");
        long recipient = members.peer(viewer);
        Chat chat = db.queryForObject(SUMMARY + " WHERE c.id=?", summary(recipient), recipient, id);
        calls.offer(recipient, new Signal(id, call.callId(), call.type(), call.payload(), chat.peer(), chat.avatar()));
    }
}
