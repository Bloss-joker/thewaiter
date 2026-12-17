package community.guild;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@EnabledIfEnvironmentVariable(named = "GUILD_TEST_URL", matches = "jdbc:mysql://[^/]+/[A-Za-z0-9_]+_test([?].*)?")
@SpringBootTest(properties = {"spring.datasource.url=${GUILD_TEST_URL}", "guild.seed=false"})
@AutoConfigureMockMvc
@Transactional
class InterviewApiTest extends ApiTestSupport {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;

    Cookie owner, applicant, visitor;
    long jobId;
    String chat, path;

    @BeforeEach
    void prepare() throws Exception {
        owner = member(mvc);
        applicant = member(mvc);
        visitor = member(mvc);
        jobId = data(mvc.perform(post("/api/jobs").cookie(owner).contentType(APPLICATION_JSON).content("""
                {"title":"造梦师","world":"睡梦工厂","category":"原创","location":"月亮",
                 "amount":"1","currency":"个周日","period":"天","description":"造梦","icon":2}
                """))).required("id").asLong();
        chat = open(applicant);
        path = chat + "/interview";
    }

    private String open(Cookie user) throws Exception {
        return "/api/chats/" + data(mvc.perform(post("/api/chats").cookie(user).contentType(APPLICATION_JSON)
                .content("{\"jobId\":" + jobId + "}"))).required("id").asLong();
    }

    private JsonNode data(ResultActions actions) throws Exception {
        return mapper.readTree(actions.andExpect(status().is2xxSuccessful())
                .andReturn().getResponse().getContentAsByteArray());
    }

    private ResultActions ask(Cookie user, String text) throws Exception {
        return mvc.perform(post(path + "/questions").cookie(user).contentType(APPLICATION_JSON)
                .content(mapper.writeValueAsBytes(Map.of("body", text))));
    }

    private ResultActions answer(Cookie user, long id, String text) throws Exception {
        return mvc.perform(put(path + "/questions/" + id).cookie(user).contentType(APPLICATION_JSON)
                .content(mapper.writeValueAsBytes(Map.of("body", text))));
    }

    private ResultActions decide(Cookie user, boolean accept) throws Exception {
        return mvc.perform(post(path + "/decision").cookie(user).contentType(APPLICATION_JSON)
                .content(mapper.writeValueAsBytes(Map.of("body", "祝好！", "accept", accept))));
    }

    @Test
    void questionsArePrivateAndRoleScoped() throws Exception {
        mvc.perform(get(path)).andExpect(status().isUnauthorized());
        mvc.perform(get(path).cookie(visitor)).andExpect(status().isNotFound());
        ask(visitor, "不属于我的会话").andExpect(status().isNotFound());
        ask(owner, "不能替人提问").andExpect(status().isForbidden());
        decide(applicant, true).andExpect(status().isConflict());
        long id = data(ask(applicant, "你们招猫吗？")).at("/questions/0/id").asLong();
        answer(applicant, id, "不行").andExpect(status().isForbidden());
        decide(owner, true).andExpect(status().isForbidden());
        mvc.perform(put(open(visitor) + "/interview/questions/" + id).cookie(owner)
                .contentType(APPLICATION_JSON).content("{\"body\":\"跨会话作答\"}")).andExpect(status().isNotFound());
        mvc.perform(get(path).cookie(owner)).andExpect(jsonPath("$.applicant").value(false))
                .andExpect(jsonPath("$.questions[0].answer").isEmpty());
    }

    @Test
    void deliveryIsIdempotentAndDoesNotIssueAnOffer() throws Exception {
        long id = data(ask(applicant, "周三放假吗？")).at("/questions/0/id").asLong();
        mvc.perform(get("/api/chats").cookie(owner)).andExpect(jsonPath("$[0].unread").value(1));
        answer(owner, id, "放！").andExpect(status().isOk());
        answer(owner, id, "放！").andExpect(status().isOk());
        answer(owner, id, "改口").andExpect(status().isConflict());
        mvc.perform(get("/api/chats").cookie(applicant)).andExpect(jsonPath("$[0].unread").value(1));
        decide(applicant, true).andExpect(status().isOk());
        decide(applicant, true).andExpect(status().isOk());
        decide(applicant, false).andExpect(status().isConflict());
        ask(applicant, "还有呢？").andExpect(status().isConflict());
        mvc.perform(get(path).cookie(owner)).andExpect(jsonPath("$.decision.accept").value(true))
                .andExpect(jsonPath("$.questions[0].answer").value("放！"));
        mvc.perform(get(chat + "/messages").cookie(owner)).andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].mine").value(false)).andExpect(jsonPath("$[1].mine").value(true));
        mvc.perform(get("/api/chats").cookie(owner)).andExpect(jsonPath("$[0].offer").isEmpty());
        mvc.perform(get("/api/jobs/" + jobId + "/employees").cookie(owner)).andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void declineDoesNotCancelExistingOffer() throws Exception {
        mvc.perform(post(chat + "/messages").cookie(applicant).contentType(APPLICATION_JSON)
                .content("{\"body\":\"你好\"}")).andExpect(status().isCreated());
        JsonNode offer = data(mvc.perform(post(chat + "/offer").cookie(owner).contentType(APPLICATION_JSON).content("{}")));
        long id = data(ask(applicant, "周末会打电话吗？")).at("/questions/0/id").asLong();
        decide(applicant, false).andExpect(jsonPath("$.decision.accept").value(false));
        answer(owner, id, "现在才回复").andExpect(status().isConflict());
        mvc.perform(get("/api/chats").cookie(applicant)).andExpect(jsonPath("$[0].offer.status").value("PENDING"))
                .andExpect(jsonPath("$[0].offer.id").value(offer.required("id").asLong()));
    }

    @Test
    void submissionLimitsAndReadOnlyHistoryAfterJobRemoval() throws Exception {
        ask(applicant, "  ").andExpect(status().isBadRequest());
        ask(applicant, "问".repeat(241)).andExpect(status().isBadRequest());
        long id = data(ask(applicant, "第一问")).at("/questions/0/id").asLong();
        ask(applicant, " 第一问 ").andExpect(status().isConflict());
        answer(owner, id, "答".repeat(501)).andExpect(status().isBadRequest());
        mvc.perform(post(path + "/decision").cookie(applicant).contentType(APPLICATION_JSON)
                .content("{\"body\":\"未选择\"}")).andExpect(status().isBadRequest());
        for (int i = 2; i <= 6; i++) ask(applicant, "问题" + i).andExpect(status().isOk());
        ask(applicant, "第七问").andExpect(status().isConflict());
        mvc.perform(delete("/api/jobs/" + jobId).cookie(owner)).andExpect(status().isNoContent());
        mvc.perform(get(path).cookie(applicant)).andExpect(jsonPath("$.deleted").value(true))
                .andExpect(jsonPath("$.questions.length()").value(6));
        answer(owner, id, "你好").andExpect(status().isConflict());
        decide(applicant, false).andExpect(status().isConflict());
    }
}
