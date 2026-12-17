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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@EnabledIfEnvironmentVariable(named = "GUILD_TEST_URL", matches = "jdbc:mysql://[^/]+/[A-Za-z0-9_]+_test([?].*)?")
@SpringBootTest(properties = {"spring.datasource.url=${GUILD_TEST_URL}", "guild.seed=false"})
@AutoConfigureMockMvc
@Transactional
class CompanyApiTest extends ApiTestSupport {
    private static final String COMPANIES = "/api/companies";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;

    private Cookie owner;
    private Cookie employee;
    private long job;
    private String company;

    @BeforeEach
    void openCompany() throws Exception {
        owner = member(mvc);
        employee = member(mvc);
        write(put("/api/me"), employee, Map.of("nickname", "月兔小满", "avatar", 5))
                .andExpect(status().isOk());
        job = publish(owner, "月光投递员");
        company = COMPANIES + "/" + id(write(post(COMPANIES), owner, draft("星际邮局", job)));
    }

    private ResultActions write(MockHttpServletRequestBuilder request, Cookie actor, Object body) throws Exception {
        return mvc.perform(request.cookie(actor).contentType(APPLICATION_JSON).content(mapper.writeValueAsBytes(body)));
    }

    private JsonNode json(ResultActions result) throws Exception {
        return mapper.readTree(result.andExpect(status().is2xxSuccessful())
                .andReturn().getResponse().getContentAsByteArray());
    }

    private long id(ResultActions result) throws Exception {
        return json(result).required("id").asLong();
    }

    private Map<String, Object> draft(String name, long... jobs) {
        return Map.of("name", name, "icon", 3, "description", "在星星之间送信", "culture", "想来就来", "jobIds", jobs);
    }

    private long publish(Cookie actor, String title) throws Exception {
        return id(write(post("/api/jobs"), actor, Map.of("title", title, "world", "月球", "category", "原创",
                "location", "月海", "amount", "两枚", "currency", "星币", "period", "天",
                "description", "送达今晚的月光。", "icon", 3)));
    }

    private void hire(long jobId) throws Exception {
        String chat = "/api/chats/" + id(write(post("/api/chats"), employee, Map.of("jobId", jobId)));
        write(post(chat + "/messages"), employee, Map.of("body", "你好，我想应聘。"))
                .andExpect(status().isCreated());
        long offer = id(write(post(chat + "/offer"), owner, Map.of()));
        write(put(chat + "/offer"), employee, Map.of("offerId", offer, "accept", true))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("JOINED"));
    }

    private ResultActions membership(boolean active) throws Exception {
        return write(put(company + "/membership"), employee, Map.of("active", active));
    }

    private void noRoomAccess() throws Exception {
        mvc.perform(get(company + "/messages").cookie(employee)).andExpect(status().isForbidden());
        write(post(company + "/messages"), employee, Map.of("body", "无法发送")).andExpect(status().isForbidden());
    }

    @Test
    void publicDirectoryDoesNotGrantManagementOrPrivateAccess() throws Exception {
        mvc.perform(get(COMPANIES)).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.name == '星际邮局')]").isNotEmpty());
        mvc.perform(get(company)).andExpect(status().isOk())
                .andExpect(jsonPath("$.mine").value(false)).andExpect(jsonPath("$.joined").value(false))
                .andExpect(jsonPath("$.eligible").value(false)).andExpect(jsonPath("$.history").isNotEmpty());
        mvc.perform(post(COMPANIES).contentType(APPLICATION_JSON).content("{}")).andExpect(status().isUnauthorized());
        mvc.perform(put(company + "/membership").contentType(APPLICATION_JSON).content("{\"active\":true}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get(company + "/messages")).andExpect(status().isUnauthorized());
        write(post(COMPANIES), owner, draft("第二家")).andExpect(status().isConflict());
        write(put(company), employee, draft("越权改名")).andExpect(status().isForbidden());
        write(put(company), owner, draft("  ")).andExpect(status().isBadRequest());
        membership(true).andExpect(status().isForbidden());
        noRoomAccess();
    }

    @Test
    void onlyOwnJobsCanBeLinkedAndInvalidEditsDoNotReplaceExistingLinks() throws Exception {
        long foreign = publish(employee, "星云收藏员");
        write(post(COMPANIES), employee, draft("冒名公司", job)).andExpect(status().isForbidden());
        write(put(company), owner, draft("撤回改名", job, foreign)).andExpect(status().isForbidden());
        var unchanged = json(mvc.perform(get(company).cookie(owner)));
        assertThat(unchanged.required("name").asText()).isEqualTo("星际邮局");
        assertThat(unchanged.required("jobIds").size()).isEqualTo(1);
        assertThat(unchanged.required("jobIds").required(0).asLong()).isEqualTo(job);
        write(put(company), owner, draft("夜间邮局", job)).andExpect(status().isOk());
        mvc.perform(get(company)).andExpect(jsonPath("$.name").value("夜间邮局"))
                .andExpect(jsonPath("$.culture").value("想来就来"));
    }

    @Test
    void employmentAloneDoesNotJoinTheRoomAndLeavingPreservesTheJob() throws Exception {
        hire(job);
        mvc.perform(get(company).cookie(employee)).andExpect(jsonPath("$.eligible").value(true))
                .andExpect(jsonPath("$.joined").value(false)).andExpect(jsonPath("$.members").isEmpty());
        noRoomAccess();
        membership(true).andExpect(status().is2xxSuccessful());
        mvc.perform(get(company).cookie(owner)).andExpect(jsonPath("$.mine").value(true))
                .andExpect(jsonPath("$.memberCount").value(1))
                .andExpect(jsonPath("$.members[0].nickname").value("月兔小满"))
                .andExpect(jsonPath("$.members[0].titles[0]").value("月光投递员"))
                .andExpect(jsonPath("$.members[0].email").doesNotExist())
                .andExpect(jsonPath("$.members[0].resume").doesNotExist());
        String messages = company + "/messages";
        write(post(messages), owner, Map.of("body", "这里可以随时来坐坐。")).andExpect(status().is2xxSuccessful());
        write(post(messages), employee, Map.of("body", "只有同事看得到")).andExpect(status().is2xxSuccessful());
        mvc.perform(get(messages).cookie(employee)).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2)).andExpect(jsonPath("$[0].mine").value(false))
                .andExpect(jsonPath("$[1].mine").value(true)).andExpect(jsonPath("$[1].nickname").value("月兔小满"));
        Cookie outsider = member(mvc);
        mvc.perform(get(messages).cookie(outsider)).andExpect(status().isForbidden());
        for (var request : new MockHttpServletRequestBuilder[]{get(company), get(company).cookie(outsider), get(COMPANIES)}) {
            String publicData = json(mvc.perform(request)).toString();
            assertThat(publicData).doesNotContain("月兔小满", "只有同事看得到");
        }
        membership(false).andExpect(status().is2xxSuccessful());
        noRoomAccess();
        mvc.perform(get(company).cookie(owner)).andExpect(jsonPath("$.members").isEmpty());
        mvc.perform(get("/api/jobs/" + job + "/employees").cookie(owner))
                .andExpect(jsonPath("$[0].nickname").value("月兔小满"));
        membership(true).andExpect(status().is2xxSuccessful());
    }

    @Test
    void removingAndRelinkingAJobCannotSilentlyRestoreConsent() throws Exception {
        hire(job);
        membership(true).andExpect(status().is2xxSuccessful());
        write(put(company), owner, draft("星际邮局")).andExpect(status().is2xxSuccessful());
        noRoomAccess();
        membership(true).andExpect(status().isForbidden());
        write(put(company), owner, draft("星际邮局", job)).andExpect(status().is2xxSuccessful());
        mvc.perform(get(company).cookie(employee)).andExpect(jsonPath("$.eligible").value(true))
                .andExpect(jsonPath("$.joined").value(false));
        noRoomAccess();
        membership(true).andExpect(status().is2xxSuccessful());
        mvc.perform(delete("/api/jobs/" + job).cookie(owner)).andExpect(status().isNoContent());
        noRoomAccess();
        mvc.perform(get(company).cookie(owner)).andExpect(jsonPath("$.jobIds").isEmpty())
                .andExpect(jsonPath("$.members").isEmpty());
    }

    @Test
    void onlyTheFounderCanPublishAndWithdrawCompanyNotices() throws Exception {
        String notices = company + "/notices";
        var announcement = Map.of("body", "周日只收明信片。");
        write(post(notices), employee, announcement).andExpect(status().isForbidden());
        write(post(notices), owner, Map.of("body", " ")).andExpect(status().isBadRequest());
        write(post(notices), owner, announcement).andExpect(status().is2xxSuccessful());
        var detail = json(mvc.perform(get(company)).andExpect(jsonPath("$.notices[0].body").value("周日只收明信片。")));
        long noticeId = detail.required("notices").required(0).required("id").asLong();
        mvc.perform(delete(notices + "/" + noticeId).cookie(employee)).andExpect(status().isForbidden());
        long other = id(write(post(COMPANIES), employee, draft("隔壁邮局")));
        mvc.perform(delete(COMPANIES + "/" + other + "/notices/" + noticeId).cookie(employee))
                .andExpect(status().is4xxClientError());
        mvc.perform(delete(notices + "/" + noticeId).cookie(owner)).andExpect(status().is2xxSuccessful());
        mvc.perform(get(company)).andExpect(jsonPath("$.notices").isEmpty());
    }
}
