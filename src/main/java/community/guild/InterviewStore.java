package community.guild;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static community.guild.ChatStore.Members;
import static org.springframework.http.HttpStatus.*;

@Service
class InterviewStore {
    record Question(long id, String question, String answer) {}
    record Verdict(boolean accept, String body) {}
    record Interview(boolean applicant, boolean demo, boolean deleted, List<Question> questions, Verdict decision) {}

    private final JdbcTemplate db;
    private final ChatStore chats;

    InterviewStore(JdbcTemplate db, ChatStore chats) {
        this.db = db;
        this.chats = chats;
    }

    @Transactional(readOnly = true)
    Interview read(long viewer, long id) {
        Members members = chats.members(viewer, id, false);
        boolean deleted = db.queryForList("SELECT id FROM guild_jobs WHERE id=?", Long.class, members.jobId()).isEmpty();
        return snapshot(viewer, id, members, deleted);
    }

    private Interview snapshot(long viewer, long id, Members members, boolean deleted) {
        var questions = db.query("""
                SELECT id, question, answer FROM guild_interview_questions WHERE chat_id=? ORDER BY id
                """, (r, i) -> new Question(r.getLong(1), r.getString(2), r.getString(3)), id);
        return new Interview(viewer == members.applicant(), members.demo(), deleted, questions, verdict(id));
    }

    private Verdict verdict(long chat) {
        return db.query("SELECT accepted, body FROM guild_interview_decisions WHERE chat_id=?",
                (r, i) -> new Verdict(r.getBoolean(1), r.getString(2)), chat).stream().findFirst().orElse(null);
    }

    // Serialize all interview changes (and their private notifications) with the existing chat row lock.
    private Members lock(long viewer, long chat, boolean applicant) {
        Members members = chats.members(viewer, chat, true);
        if (applicant != (viewer == members.applicant())) {
            throw new ResponseStatusException(FORBIDDEN, applicant ? "仅求职者可提问或发送结果" : "仅招聘者可回答问题");
        }
        if (db.queryForList("SELECT id FROM guild_jobs WHERE id=? FOR SHARE", Long.class, members.jobId()).isEmpty()) {
            throw new ResponseStatusException(CONFLICT, "岗位已下架，面试记录仅供查看");
        }
        return members;
    }

    @Transactional
    Interview ask(long viewer, long chat, String body) {
        Members members = lock(viewer, chat, true);
        Interview current = snapshot(viewer, chat, members, false);
        if (current.decision() != null) throw new ResponseStatusException(CONFLICT, "面试已结束");
        if (current.questions().stream().anyMatch(q -> q.question().equals(body))) {
            throw new ResponseStatusException(CONFLICT, "已经问过这道题啦");
        }
        if (current.questions().size() >= 6) throw new ResponseStatusException(CONFLICT, "每场面试最多六个问题");
        String answer = members.demo() ? virtualReply(body, members.title()) : null;
        db.update("INSERT INTO guild_interview_questions (chat_id, question, answer) VALUES (?,?,?)",
                chat, body, answer);
        chats.interviewNotice(chat, members, viewer, "提问：" + body);
        if (answer != null) chats.interviewNotice(chat, members, members.recruiter(), "虚拟联系人回答：" + answer);
        return snapshot(viewer, chat, members, false);
    }

    @Transactional
    Interview answer(long viewer, long chat, long qid, String body) {
        Members members = lock(viewer, chat, false);
        Interview current = snapshot(viewer, chat, members, false);
        Question row = current.questions().stream().filter(q -> q.id() == qid).findFirst()
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "找不到这个问题"));
        if (body.equals(row.answer())) return current;
        if (current.decision() != null || row.answer() != null) {
            throw new ResponseStatusException(CONFLICT, "面试已结束或已经作答");
        }
        db.update("UPDATE guild_interview_questions SET answer=? WHERE id=? AND chat_id=?", body, qid, chat);
        chats.interviewNotice(chat, members, viewer, "回应「" + row.question() + "」\n" + body);
        return snapshot(viewer, chat, members, false);
    }

    @Transactional
    Interview decide(long viewer, long chat, Verdict decision) {
        Members members = lock(viewer, chat, true);
        Interview current = snapshot(viewer, chat, members, false);
        if (decision.equals(current.decision())) return current;
        if (current.decision() != null) throw new ResponseStatusException(CONFLICT, "已发送面试结果");
        if (current.questions().isEmpty()) throw new ResponseStatusException(CONFLICT, "请先向老板提个问题");
        db.update("INSERT INTO guild_interview_decisions (chat_id, accepted, body) VALUES (?,?,?)",
                chat, decision.accept(), decision.body());
        chats.interviewNotice(chat, members, viewer,
                (decision.accept() ? "老板录用信" : "老板婉拒信") + "（不影响入职）\n" + decision.body());
        return snapshot(viewer, chat, members, false);
    }

    private static String virtualReply(String question, String title) {
        if (question.contains("周三") || question.contains("周二")) return "批准！把周末拆成上半场和下半场，中间再加个中场休息。";
        if (question.contains("下班") || question.contains("联系")) return "下班后我的手机也会下班。万一你变成一棵树，我们就留张便签给风。";
        if (question.contains("休息") || question.contains("放假")) return "当然可以，想来的时候门一直开着，想走的时候不用打招呼。";
        if (question.contains("意义")) return "给那些暂时没有地方安放的奇思妙想，腾一间朝南的办公室。";
        if (question.contains("聪明")) return "非常欢迎！我已经把办公室里最聪明的那把椅子让出来了。";
        return "在「" + title + "」这里，规矩可以一起改。我先投你一票，剩下一票交给窗台上的猫。";
    }
}
