package community.guild;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

import static community.guild.CompanyApi.Draft;
import static org.springframework.http.HttpStatus.*;

@Service
class CompanyStore {
    record Company(long id, String name, int icon, String description, String culture, String ownerName,
                   boolean mine, boolean eligible, boolean joined, List<Long> jobIds, long memberCount,
                   Instant createdAt, List<Integer> assets) {}
    record Link(long id, String name, int icon) {}
    record Detail(@JsonUnwrapped Company company, List<Notice> notices, List<Member> members, List<Event> history) {}
    record Notice(long id, String body, Instant createdAt) {}
    record Member(String nickname, int avatar, List<String> titles) {}
    record Event(String body, Instant createdAt) {}
    record Message(long id, String nickname, int avatar, String body, boolean mine, Instant createdAt) {}

    // Qualification comes from an accepted offer. Membership additionally requires explicit consent.
    private static final String EMPLOYMENT = """
            FROM guild_company_jobs l
            JOIN guild_chats c ON c.job_id=l.job_id
            JOIN guild_offers o ON o.chat_id=c.id AND o.status='JOINED'
            LEFT JOIN guild_company_members cm ON cm.company_id=l.company_id
                AND cm.job_id=l.job_id AND cm.member_id=c.applicant_id
            """;

    private final JdbcTemplate db;

    CompanyStore(JdbcTemplate db) {
        this.db = db;
    }

    Optional<Link> link(long jobId) {
        return db.query("""
                SELECT b.id, b.name, b.icon FROM guild_company_jobs l
                JOIN guild_companies b ON b.id=l.company_id WHERE l.job_id=?
                """, (r, i) -> new Link(r.getLong(1), r.getString(2), r.getInt(3)), jobId).stream().findFirst();
    }

    @Transactional(readOnly = true)
    List<Company> list(long viewer) {
        return companies(viewer, null);
    }

    private List<Company> companies(long viewer, Long id) {
        Map<Long, List<Long>> jobs = new HashMap<>();
        db.query("SELECT company_id, job_id FROM guild_company_jobs"
                + (id == null ? "" : " WHERE company_id=?") + " ORDER BY job_id", r -> {
            jobs.computeIfAbsent(r.getLong(1), k -> new ArrayList<>()).add(r.getLong(2));
        }, id == null ? new Object[]{} : new Object[]{id});
        return db.query("""
                SELECT b.*, m.nickname, team.eligible, team.opted_in, team.total
                FROM guild_companies b JOIN guild_members m ON m.id=b.owner_id
                LEFT JOIN (
                    SELECT l.company_id, MAX(c.applicant_id=?) AS eligible, MAX(cm.member_id=?) AS opted_in,
                           COUNT(DISTINCT cm.member_id) AS total
                """ + EMPLOYMENT + (id == null ? "" : " WHERE l.company_id=?") + """
                    GROUP BY l.company_id
                ) team ON team.company_id=b.id
                """ + (id == null ? " ORDER BY b.id DESC" : " WHERE b.id=?"), (r, i) -> {
            long company = r.getLong("id");
            String assets = r.getString("assets");
            return new Company(company, r.getString("name"), r.getInt("icon"), r.getString("description"),
                    r.getString("culture"), r.getString("nickname"), r.getLong("owner_id") == viewer,
                    r.getBoolean("eligible"), r.getBoolean("opted_in"), jobs.getOrDefault(company, List.of()),
                    r.getLong("total"), Instant.ofEpochMilli(r.getLong("created_ms")),
                    assets.isEmpty() ? List.of() : Arrays.stream(assets.split(",")).map(Integer::valueOf).toList());
        }, id == null ? new Object[]{viewer, viewer} : new Object[]{viewer, viewer, id, id});
    }

    @Transactional(readOnly = true)
    Detail detail(long viewer, long id) {
        Company company = companies(viewer, id).stream().findFirst().orElseThrow(CompanyStore::missing);
        List<Notice> notices = db.query("""
                SELECT id, body, created_ms FROM guild_company_notices WHERE company_id=? ORDER BY id DESC
                """, (r, i) -> new Notice(r.getLong(1), r.getString(2), Instant.ofEpochMilli(r.getLong(3))), id);
        List<Event> history = db.query("""
                SELECT body, created_ms FROM guild_company_history WHERE company_id=? ORDER BY id DESC
                """, (r, i) -> new Event(r.getString(1), Instant.ofEpochMilli(r.getLong(2))), id);
        return new Detail(company, notices, company.mine() || company.joined() ? members(id) : List.of(), history);
    }

    private List<Member> members(long id) {
        Map<Long, Member> team = new LinkedHashMap<>();
        db.query("SELECT m.id, m.nickname, m.avatar, j.title " + EMPLOYMENT + """
                JOIN guild_members m ON m.id=cm.member_id JOIN guild_jobs j ON j.id=l.job_id
                WHERE l.company_id=? ORDER BY m.id, j.id
                """, r -> {
            long key = r.getLong("id");
            if (!team.containsKey(key)) {
                team.put(key, new Member(r.getString("nickname"), r.getInt("avatar"), new ArrayList<>()));
            }
            team.get(key).titles().add(r.getString("title"));
        }, id);
        return List.copyOf(team.values());
    }

    private static String assets(Draft draft) {
        return draft.assets().stream().map(String::valueOf).collect(Collectors.joining(","));
    }

    @Transactional
    long create(long viewer, Draft draft) {
        requireOwnJobs(viewer, draft.jobIds());
        try {
            db.update("""
                    INSERT INTO guild_companies (owner_id, name, icon, description, culture, assets, created_ms)
                    VALUES (?, ?, ?, ?, ?, ?, ?)
                    """, viewer, draft.name(), draft.icon(), draft.description(), draft.culture(), assets(draft),
                    System.currentTimeMillis());
        } catch (DuplicateKeyException ex) {
            throw new ResponseStatusException(CONFLICT, "你已经创办了公司");
        }
        long id = db.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        event(id, "「" + draft.name() + "」创立了");
        updateLinks(id, draft.jobIds());
        return id;
    }

    @Transactional
    void edit(long viewer, long id, Draft draft) {
        String previous = requireOwner(viewer, id);
        requireOwnJobs(viewer, draft.jobIds());
        db.update("""
                UPDATE guild_companies SET name=?, icon=?, description=?, culture=?, assets=? WHERE id=?
                """, draft.name(), draft.icon(), draft.description(), draft.culture(), assets(draft), id);
        if (!draft.name().equals(previous)) event(id, "「" + previous + "」更名为「" + draft.name() + "」");
        updateLinks(id, draft.jobIds());
    }

    private void requireOwnJobs(long viewer, List<Long> selected) {
        // Check all selected IDs in ascending order before changing anything.
        for (long job : selected) {
            long owner = db.queryForList("SELECT member_id FROM guild_jobs WHERE id=? FOR UPDATE", Long.class, job)
                    .stream().findFirst().orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "岗位不存在或已下架"));
            if (owner != viewer) throw new ResponseStatusException(FORBIDDEN, "只能关联自己发布的岗位");
        }
    }

    // Only remove obsolete links. Replacing all rows would silently revoke every member's consent.
    private void updateLinks(long id, List<Long> selected) {
        Set<Long> current = new HashSet<>(db.queryForList(
                "SELECT job_id FROM guild_company_jobs WHERE company_id=? FOR UPDATE", Long.class, id));
        int added = 0;
        for (long job : selected) {
            if (current.remove(job)) continue;
            try {
                db.update("INSERT INTO guild_company_jobs (company_id, job_id) VALUES (?, ?)", id, job);
            } catch (DuplicateKeyException ex) {
                throw new ResponseStatusException(CONFLICT, "岗位已关联其他公司");
            }
            added++;
        }
        for (long job : current) {
            db.update("DELETE FROM guild_company_jobs WHERE company_id=? AND job_id=?", id, job);
        }
        if (added > 0) event(id, "新关联了 " + added + " 个岗位");
        if (!current.isEmpty()) event(id, "解除了 " + current.size() + " 个岗位的关联");
    }

    private void event(long id, String body) {
        db.update("INSERT INTO guild_company_history (company_id, body, created_ms) VALUES (?, ?, ?)",
                id, body, System.currentTimeMillis());
    }

    @Transactional
    void announce(long viewer, long id, String body) {
        requireOwner(viewer, id);
        db.update("INSERT INTO guild_company_notices (company_id, body, created_ms) VALUES (?, ?, ?)",
                id, body, System.currentTimeMillis());
        event(id, "发布了一条新公告");
    }

    @Transactional
    void removeNotice(long viewer, long id, long noticeId) {
        requireOwner(viewer, id);
        if (db.update("DELETE FROM guild_company_notices WHERE company_id=? AND id=?", id, noticeId) == 0) {
            throw new ResponseStatusException(NOT_FOUND, "公告已不存在");
        }
    }

    @Transactional
    void membership(long viewer, long id, boolean active) {
        lockCompany(id);
        db.update("DELETE FROM guild_company_members WHERE company_id=? AND member_id=?", id, viewer);
        if (!active) return;
        int count = db.update("""
                INSERT INTO guild_company_members (company_id, job_id, member_id)
                SELECT l.company_id, l.job_id, c.applicant_id FROM guild_company_jobs l
                JOIN guild_chats c ON c.job_id=l.job_id JOIN guild_offers o ON o.chat_id=c.id
                WHERE l.company_id=? AND c.applicant_id=? AND o.status='JOINED'
                """, id, viewer);
        if (count == 0) throw new ResponseStatusException(FORBIDDEN, "入职关联岗位后才能加入公司");
    }

    @Transactional(readOnly = true)
    List<Message> messages(long viewer, long id) {
        requireAccess(viewer, id, false);
        List<Message> recent = db.query("""
                SELECT m.id, p.nickname, p.avatar, m.body, m.sender_id, m.created_ms
                FROM guild_company_messages m JOIN guild_members p ON p.id=m.sender_id
                WHERE m.company_id=? ORDER BY m.id DESC LIMIT 80
                """, (r, i) -> new Message(r.getLong("id"), r.getString("nickname"), r.getInt("avatar"),
                r.getString("body"), r.getLong("sender_id") == viewer, Instant.ofEpochMilli(r.getLong("created_ms"))), id);
        return recent.reversed();
    }

    @Transactional
    void send(long viewer, long id, String body) {
        requireAccess(viewer, id, true);
        db.update("INSERT INTO guild_company_messages (company_id, sender_id, body, created_ms) VALUES (?, ?, ?, ?)",
                id, viewer, body, System.currentTimeMillis());
    }

    private void requireAccess(long viewer, long id, boolean write) {
        long owner = db.queryForList("SELECT owner_id FROM guild_companies WHERE id=?" + (write ? " FOR SHARE" : ""),
                Long.class, id).stream().findFirst().orElseThrow(CompanyStore::missing);
        if (owner != viewer && db.queryForList("SELECT l.job_id " + EMPLOYMENT
                + " WHERE l.company_id=? AND cm.member_id=? LIMIT 1" + (write ? " FOR SHARE" : ""),
                Long.class, id, viewer).isEmpty()) {
            throw new ResponseStatusException(FORBIDDEN, "加入公司后才能使用聊天室");
        }
    }

    private record Owner(long id, String name) {}

    private Owner lockCompany(long id) {
        return db.query("SELECT owner_id, name FROM guild_companies WHERE id=? FOR UPDATE",
                (r, i) -> new Owner(r.getLong(1), r.getString(2)), id)
                .stream().findFirst().orElseThrow(CompanyStore::missing);
    }

    private String requireOwner(long viewer, long id) {
        Owner owner = lockCompany(id);
        if (viewer != owner.id()) throw new ResponseStatusException(FORBIDDEN, "仅创办人可以管理公司");
        return owner.name();
    }

    private static ResponseStatusException missing() {
        return new ResponseStatusException(NOT_FOUND, "找不到这家公司");
    }
}
