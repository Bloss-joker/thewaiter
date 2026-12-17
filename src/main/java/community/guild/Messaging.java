package community.guild;

import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.StringJoiner;
import java.util.UUID;

import static org.springframework.http.HttpStatus.BAD_REQUEST;

final class Messaging {
    private Messaging() {}

    record Resume(String intro, String understanding, String ideas, String wish) {
        static final Resume EMPTY = new Resume("", "", "", "");

        Resume checked() {
            return new Resume(field(intro, 1000, "自我介绍"), field(understanding, 1000, "板块理解"),
                    field(ideas, 2000, "脑洞"), field(wish, 200, "求职愿望"));
        }

        private static String field(String value, int max, String label) {
            String text = value == null ? "" : value.strip();
            if (text.length() > max) throw invalid(label + "不能超过 " + max + " 字");
            return text;
        }

        String snapshot() {
            StringJoiner out = new StringJoiner("\n\n");
            if (!intro.isBlank()) out.add("【自我介绍】\n" + intro);
            if (!understanding.isBlank()) out.add("【我眼中的公会】\n" + understanding);
            if (!ideas.isBlank()) out.add("【我脑补过的世界】\n" + ideas);
            if (!wish.isBlank()) out.add("【理想岗位】\n" + wish);
            if (out.length() == 0) throw invalid("请先填写伪简历");
            return out.toString();
        }
    }

    record Open(long jobId) {}
    record Read(long lastId) {}
    record Send(String body, boolean resume, Resume expected) {
        String text() {
            if (body == null || body.isBlank() || body.strip().length() > 2000)
                throw invalid("消息需填写 1 至 2000 个字符");
            return body.strip();
        }
    }

    enum OfferStatus { PENDING, JOINED, DECLINED }

    record Offer(long id, OfferStatus status, String title, String world, String location,
                 String amount, String currency, String period, Instant offeredAt, Instant joinedAt) {}

    record Decision(long offerId, Boolean accept) {}
    record Employee(long chatId, String nickname, int avatar, Instant joinedAt) {}

    record Chat(long id, long jobId, String title, String world, int icon, boolean deleted,
                String peer, int avatar, boolean recruiter, boolean demo,
                String preview, Instant updatedAt, long unread, Offer offer) {}

    record Message(long id, boolean mine, String body, Instant createdAt, boolean resume) {}

    record Call(String callId, String type, String payload) {
        private static final Set<String> TYPES = Set.of("offer", "answer", "decline", "hangup", "busy");

        Call checked() {
            try {
                if (callId == null || !UUID.fromString(callId).toString().equalsIgnoreCase(callId))
                    throw invalid("无效的通话编号");
            } catch (IllegalArgumentException e) {
                throw invalid("无效的通话编号");
            }
            if (type == null || !TYPES.contains(type)) throw invalid("未知的通话状态");
            String data = payload == null ? "" : payload;
            boolean needsSdp = type.equals("offer") || type.equals("answer");
            if (data.getBytes(StandardCharsets.UTF_8).length > 32768 || needsSdp == data.isBlank())
                throw invalid("请检查语音通话数据");
            return new Call(callId, type, data);
        }
    }

    record Signal(long chatId, String callId, String type, String payload, String peer, int avatar) {}
    record Inbox(long unread, List<Signal> signals) {}

    static ResponseStatusException invalid(String message) {
        return new ResponseStatusException(BAD_REQUEST, message);
    }
}
