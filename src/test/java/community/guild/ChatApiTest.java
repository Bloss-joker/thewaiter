package community.guild;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@EnabledIfEnvironmentVariable(named = "GUILD_TEST_URL", matches = "jdbc:mysql://[^/]+/[A-Za-z0-9_]+_test([?].*)?")
@SpringBootTest(properties = {"spring.datasource.url=${GUILD_TEST_URL}", "guild.seed=false"})
@AutoConfigureMockMvc
@Transactional
class ChatApiTest {
    private static final String JOB = """
            {"title":"月台管理员","world":"星辰铁路","category":"原创","location":"月亮",
             "amount":"十束","currency":"星光","period":"天","description":"接送流星。","icon":3,"contact":"小鹿站长"}
            """;
    private static final String OFFER = """
            {"callId":"128f7a5b-3ad5-4ff9-bd12-ee84482115c4","type":"offer","payload":"v=0\\r\\n"}
            """;

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired JdbcTemplate db;
    @Autowired BoardStore board;
    @Autowired CallSignals calls;

    private Cookie visit() throws Exception {
        return mvc.perform(get("/api/me")).andExpect(status().isOk())
                .andReturn().getResponse().getCookie("guild_visitor");
    }

    private JsonNode parse(ResultActions response) throws Exception {
        return mapper.readTree(response.andExpect(status().is2xxSuccessful())
                .andReturn().getResponse().getContentAsByteArray());
    }

    private long postJob(Cookie user) throws Exception {
        return parse(mvc.perform(post("/api/jobs").cookie(user).contentType(APPLICATION_JSON).content(JOB)))
                .required("id").asLong();
    }

    private ResultActions open(Cookie user, long job) throws Exception {
        return mvc.perform(post("/api/chats").cookie(user).contentType(APPLICATION_JSON)
                .content("{\"jobId\":" + job + "}"));
    }

    private ResultActions send(Cookie user, String path, String data) throws Exception {
        return mvc.perform(post(path + "/messages").cookie(user).contentType(APPLICATION_JSON).content(data));
    }

    @Test
    void chatIsPrivateAndOpeningItIsIdempotent() throws Exception {
        Cookie owner = visit(), guest = visit(), third = visit();
        long job = postJob(owner);
        open(owner, job).andExpect(status().isBadRequest());
        long id = parse(open(guest, job)).required("id").asLong();
        open(guest, job).andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.demo").value(false)).andExpect(jsonPath("$.peer").value("小鹿站长"));
        String path = "/api/chats/" + id;
        mvc.perform(get("/api/chats").cookie(guest)).andExpect(jsonPath("$.length()").value(1));
        mvc.perform(get("/api/chats").cookie(owner)).andExpect(jsonPath("$").isEmpty());
        send(guest, path, "{\"body\":\"   \"}").andExpect(status().isBadRequest());
        send(guest, path, "{\"body\":\"你好 🌟\"}").andExpect(status().isCreated());
        mvc.perform(get("/api/chats").cookie(owner)).andExpect(jsonPath("$[0].recruiter").value(true))
                .andExpect(jsonPath("$[0].unread").value(1)).andExpect(jsonPath("$[0].preview").value("你好 🌟"));
        mvc.perform(get("/api/chats").cookie(third)).andExpect(jsonPath("$").isEmpty());
        mvc.perform(get(path + "/messages").cookie(third)).andExpect(status().isNotFound());
        send(third, path, "{\"body\":\"你好\"}").andExpect(status().isNotFound());
        mvc.perform(put(path + "/read").cookie(third).contentType(APPLICATION_JSON)
                .content("{\"lastId\":1}")).andExpect(status().isNotFound());
        mvc.perform(post(path + "/signals").cookie(third).contentType(APPLICATION_JSON)
                .content(OFFER)).andExpect(status().isNotFound());
        assertThat(parse(open(third, job)).required("id").asLong()).isNotEqualTo(id);
    }

    @Test
    void readBoundarySurvivesLaterMessagesAndJobDeletion() throws Exception {
        Cookie owner = visit(), guest = visit();
        long job = postJob(owner);
        String path = "/api/chats/" + parse(open(guest, job)).required("id").asLong();
        long first = parse(send(guest, path, "{\"body\":\"周末双休吗？\"}")).required("id").asLong();
        send(guest, path, "{\"body\":\"可以带猫吗？\"}").andExpect(status().isCreated());
        mvc.perform(get("/api/inbox").cookie(owner)).andExpect(jsonPath("$.unread").value(2));
        mvc.perform(put(path + "/read").cookie(owner).contentType(APPLICATION_JSON)
                .content("{\"lastId\":" + first + "}")).andExpect(status().isNoContent());
        mvc.perform(get("/api/inbox").cookie(owner)).andExpect(jsonPath("$.unread").value(1));
        send(owner, path, "{\"body\":\"都可以！\"}").andExpect(status().isCreated());
        mvc.perform(delete("/api/jobs/" + job).cookie(owner)).andExpect(status().isNoContent());
        mvc.perform(get("/api/chats").cookie(guest)).andExpect(jsonPath("$[0].deleted").value(true))
                .andExpect(jsonPath("$[0].title").value("月台管理员")).andExpect(jsonPath("$[0].unread").value(1));
        mvc.perform(get(path + "/messages").cookie(guest)).andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].mine").value(true)).andExpect(jsonPath("$[2].mine").value(false))
                .andExpect(jsonPath("$[2].body").value("都可以！"));
    }

    @Test
    void resumeStaysPrivateUntilSentAndPreservesThePreview() throws Exception {
        Cookie owner = visit(), guest = visit();
        String path = "/api/chats/" + parse(open(guest, postJob(owner))).required("id").asLong();
        send(guest, path, "{\"resume\":true}").andExpect(status().isBadRequest());
        String data = """
                {"intro":"晚安","understanding":"做梦","ideas":"去月球遛猫","wish":"双休"}
                """;
        mvc.perform(put("/api/resume").cookie(guest).contentType(APPLICATION_JSON).content(data))
                .andExpect(jsonPath("$.ideas").value("去月球遛猫"));
        mvc.perform(get("/api/resume").cookie(owner)).andExpect(jsonPath("$.ideas").value(""));
        String snapshot = "{\"resume\":true,\"body\":\"伪造内容\",\"expected\":" + data + "}";
        send(guest, path, snapshot).andExpect(status().isCreated());
        mvc.perform(put("/api/resume").cookie(guest).contentType(APPLICATION_JSON).content("{}"))
                .andExpect(jsonPath("$.ideas").value(""));
        send(guest, path, snapshot).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("伪简历已更新，请重新预览后发送"));
        var history = parse(mvc.perform(get(path + "/messages").cookie(owner)));
        assertThat(history.size()).isEqualTo(1);
        assertThat(history.get(0).required("body").asText()).contains("去月球遛猫").doesNotContain("伪造内容");
        assertThat(history.get(0).required("resume").asBoolean()).isTrue();
        mvc.perform(put("/api/resume").cookie(guest).contentType(APPLICATION_JSON)
                .content("{\"wish\":\"" + "字".repeat(201) + "\"}")).andExpect(status().isBadRequest());
    }

    @Test
    void signalsAreDeliveredOnceToTheOtherPartyOnly() throws Exception {
        Cookie owner = visit(), guest = visit();
        String path = "/api/chats/" + parse(open(guest, postJob(owner))).required("id").asLong();
        mvc.perform(post(path + "/signals").cookie(owner).contentType(APPLICATION_JSON)
                .content(OFFER.replace("offer", "unknown"))).andExpect(status().isBadRequest());
        mvc.perform(post(path + "/signals").cookie(owner).contentType(APPLICATION_JSON)
                .content(OFFER.replace("v=0", "甲".repeat(12000)))).andExpect(status().isBadRequest());
        mvc.perform(post(path + "/signals").cookie(owner).contentType(APPLICATION_JSON)
                .content(OFFER)).andExpect(status().isNoContent());
        mvc.perform(get("/api/inbox").cookie(owner)).andExpect(jsonPath("$.signals").isEmpty());
        mvc.perform(get("/api/inbox").cookie(guest)).andExpect(jsonPath("$.signals[0].peer").value("小鹿站长"))
                .andExpect(jsonPath("$.signals[0].type").value("offer"));
        mvc.perform(get("/api/inbox").cookie(guest)).andExpect(jsonPath("$.signals").isEmpty());
        mvc.perform(get(path + "/messages").cookie(guest)).andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void invitationAndFirstAutomaticReplyAreBothIdempotent() throws Exception {
        long demo = board.addMember(null, new Board.Profile("管理员", 2));
        long applicant = board.addMember(new byte[32], new Board.Profile("路人", 4));
        var store = new ChatStore(db, calls, true);
        for (String title : new String[]{"霍格沃茨夜巡员", "周一取消委员会干事"}) {
            var job = new Board.Draft(title, "公会", "原创", "车站", "一枚", "金币", "天", "聊天", 3);
            board.insertJob(demo, job, System.currentTimeMillis(), 0);
        }
        var chats = store.chats(applicant);
        assertThat(chats).hasSize(2).allMatch(c -> c.demo() && c.unread() == 1);
        assertThat(store.chats(applicant)).isEqualTo(chats);
        long id = chats.getFirst().id();
        store.send(applicant, id, new Messaging.Send("你好", false, null));
        store.send(applicant, id, new Messaging.Send("再见", false, null));
        var history = store.messages(applicant, id);
        assertThat(history).hasSize(4);
        assertThat(history.get(2).mine()).isFalse();
    }
}
