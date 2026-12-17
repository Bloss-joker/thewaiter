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

import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@EnabledIfEnvironmentVariable(named = "GUILD_TEST_URL", matches = "jdbc:mysql://[^/]+/[A-Za-z0-9_]+_test([?].*)?")
@SpringBootTest(properties = {"spring.datasource.url=${GUILD_TEST_URL}", "guild.seed=false"})
@AutoConfigureMockMvc
@Transactional
class EmploymentApiTest extends ApiTestSupport {
    private static final String JOB = """
            {"title":"月光投递员","world":"星际邮局","category":"原创","location":"月球",
             "amount":"十枚","currency":"星币","period":"天","description":"送达今晚的月光。","icon":3}
            """;

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;

    private Cookie recruiter;
    private Cookie applicant;
    private String job;
    private String chat;
    private long chatId;

    @BeforeEach
    void startConversation() throws Exception {
        recruiter = member(mvc);
        applicant = member(mvc);
        long jobId = response(mvc.perform(post("/api/jobs").cookie(recruiter)
                .contentType(APPLICATION_JSON).content(JOB))).required("id").asLong();
        job = "/api/jobs/" + jobId;
        chatId = response(mvc.perform(post("/api/chats").cookie(applicant)
                .contentType(APPLICATION_JSON).content("{\"jobId\":" + jobId + "}"))).required("id").asLong();
        chat = "/api/chats/" + chatId;
        mvc.perform(post(chat + "/messages").cookie(applicant).contentType(APPLICATION_JSON)
                .content("{\"body\":\"我想应聘这份工作。\"}")).andExpect(status().isCreated());
    }

    private JsonNode response(ResultActions result) throws Exception {
        return mapper.readTree(result.andExpect(status().is2xxSuccessful())
                .andReturn().getResponse().getContentAsByteArray());
    }

    private ResultActions invite(Cookie actor) throws Exception {
        return mvc.perform(post(chat + "/offer").cookie(actor).contentType(APPLICATION_JSON).content("{}"));
    }

    private ResultActions decide(Cookie actor, long offerId, boolean accept) throws Exception {
        return mvc.perform(put(chat + "/offer").cookie(actor).contentType(APPLICATION_JSON)
                .content("{\"offerId\":" + offerId + ",\"accept\":" + accept + "}"));
    }

    @Test
    void joiningOnceAddsOneEmployeeAndNotifiesBothSidesWithoutDuplicates() throws Exception {
        mvc.perform(put("/api/me").cookie(applicant).contentType(APPLICATION_JSON)
                .content("{\"nickname\":\"月兔\",\"avatar\":5}")).andExpect(status().isOk());
        long offerId = response(invite(recruiter).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.title").value("月光投递员"))
                .andExpect(jsonPath("$.world").value("星际邮局"))
                .andExpect(jsonPath("$.location").value("月球"))
                .andExpect(jsonPath("$.amount").value("十枚"))
                .andExpect(jsonPath("$.currency").value("星币"))
                .andExpect(jsonPath("$.period").value("天"))
                .andExpect(jsonPath("$.offeredAt").isNotEmpty())).required("id").asLong();
        invite(recruiter).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(offerId));
        mvc.perform(get("/api/chats").cookie(applicant))
                .andExpect(jsonPath("$[0].offer.id").value(offerId))
                .andExpect(jsonPath("$[0].unread").value(1));
        mvc.perform(get(job + "/employees").cookie(recruiter))
                .andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());

        String joinedAt = response(decide(applicant, offerId, true).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("JOINED"))
                .andExpect(jsonPath("$.joinedAt").isNotEmpty())).required("joinedAt").asText();
        decide(applicant, offerId, true).andExpect(status().isOk())
                .andExpect(jsonPath("$.joinedAt").value(joinedAt));
        decide(applicant, offerId, false).andExpect(status().isConflict());
        mvc.perform(get("/api/chats").cookie(recruiter))
                .andExpect(jsonPath("$[0].offer.status").value("JOINED"))
                .andExpect(jsonPath("$[0].unread").value(2));
        mvc.perform(get(chat + "/messages").cookie(applicant))
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[1].mine").value(false))
                .andExpect(jsonPath("$[2].mine").value(true));
        mvc.perform(get(job + "/employees").cookie(recruiter)).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].chatId").value(chatId))
                .andExpect(jsonPath("$[0].nickname").value("月兔"))
                .andExpect(jsonPath("$[0].avatar").value(5))
                .andExpect(jsonPath("$[0].joinedAt").value(joinedAt))
                .andExpect(jsonPath("$[0].email").doesNotExist())
                .andExpect(jsonPath("$[0].resume").doesNotExist());
    }

    @Test
    void decliningIsFinalAndNeverAddsAnEmployee() throws Exception {
        long id = response(invite(recruiter)).required("id").asLong();
        decide(applicant, id, false).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DECLINED"));
        decide(applicant, id, false).andExpect(status().isOk());
        decide(applicant, id, true).andExpect(status().isConflict());
        invite(recruiter).andExpect(status().isConflict());
        mvc.perform(get(chat + "/messages").cookie(recruiter)).andExpect(jsonPath("$.length()").value(3));
        mvc.perform(get(job + "/employees").cookie(recruiter))
                .andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void onlyTheRecruiterMayInviteAndOnlyTheApplicantMayAccept() throws Exception {
        Cookie other = member(mvc);
        mvc.perform(post(chat + "/offer").contentType(APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get(job + "/employees")).andExpect(status().isUnauthorized());
        invite(other).andExpect(status().isNotFound());
        invite(applicant).andExpect(status().isForbidden());
        long id = response(invite(recruiter)).required("id").asLong();
        decide(other, id, true).andExpect(status().isNotFound());
        decide(recruiter, id, true).andExpect(status().isForbidden());
        mvc.perform(get(job + "/employees").cookie(applicant)).andExpect(status().isForbidden());
        mvc.perform(get(job + "/employees").cookie(other)).andExpect(status().isForbidden());
        mvc.perform(get(job + "/employees").cookie(recruiter)).andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void deletingAJobClosesPendingInvitationsButKeepsMessages() throws Exception {
        long id = response(invite(recruiter)).required("id").asLong();
        mvc.perform(delete(job).cookie(recruiter)).andExpect(status().isNoContent());
        decide(applicant, id, true).andExpect(status().isConflict());
        mvc.perform(get(job + "/employees").cookie(recruiter)).andExpect(status().isNotFound());
        mvc.perform(get(chat + "/messages").cookie(applicant))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2));
    }
}
