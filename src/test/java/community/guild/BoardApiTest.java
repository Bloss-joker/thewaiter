package community.guild;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Requires a dedicated MySQL schema ending in _test. Spring rolls back each test. */
@EnabledIfEnvironmentVariable(named = "GUILD_TEST_URL", matches = "jdbc:mysql://[^/]+/[A-Za-z0-9_]+_test([?].*)?")
@SpringBootTest(properties = {"spring.datasource.url=${GUILD_TEST_URL}", "guild.seed=false"})
@AutoConfigureMockMvc
@Transactional
class BoardApiTest {
    private static final String JOB = """
            {"title":"看守月亮","world":"光之国","category":"原创","location":"第 🌒 站",
             "amount":"一整袋","currency":"龙鳞","period":"次","description":"  只需值班到日出。  ","icon":5}
            """;

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired JdbcTemplate db;
    @Autowired BoardStore store;

    private Cookie visit() throws Exception {
        return mvc.perform(get("/api/me"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nickname").value("无业游民"))
                .andExpect(cookie().httpOnly("guild_visitor", true))
                .andReturn().getResponse().getCookie("guild_visitor");
    }

    private JsonNode created(ResultActions result) throws Exception {
        return mapper.readTree(result.andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsByteArray());
    }

    private long newJob(Cookie author) throws Exception {
        JsonNode response = created(mvc.perform(post("/api/jobs").cookie(author)
                .contentType(APPLICATION_JSON).content(JOB)));
        assertThat(response.path("mine").asBoolean()).isTrue();
        assertThat(response.path("description").asText()).isEqualTo("只需值班到日出。");
        assertThat(response.path("location").asText()).isEqualTo("第 🌒 站");
        return response.required("id").asLong();
    }

    @Test
    void seedsAnEmptyDatabaseOnlyOnce() throws Exception {
        assumeTrue(db.queryForList("SELECT id FROM guild_members LIMIT 1").isEmpty());
        DemoData demo = new DemoData(store, db, mapper);
        demo.run(null);
        demo.run(null);
        JsonNode rows;
        try (var input = new ClassPathResource("seed.json").getInputStream()) {
            rows = mapper.readTree(input);
        }
        var jobs = store.list(0);
        assertThat(jobs).hasSize(rows.size());
        var first = store.detail(0, jobs.getFirst().id());
        assertThat(first.title()).isEqualTo(rows.get(0).required("title").asText());
        assertThat(first.comments()).hasSize(rows.get(0).required("comments").size());
        assertThat(first.mine()).isFalse();
    }

    @Test
    void authorCanRenameEditAndDeleteButSecondVisitorCannot() throws Exception {
        Cookie author = visit();
        Cookie other = visit();
        String path = "/api/jobs/" + newJob(author);
        mvc.perform(put("/api/me").cookie(author).contentType(APPLICATION_JSON)
                .content("""
                        {"nickname":" 星星售票员 ","avatar":4}
                        """)).andExpect(status().isOk());
        mvc.perform(get(path).cookie(other)).andExpect(jsonPath("$.author").value("星星售票员"))
                .andExpect(jsonPath("$.mine").value(false)).andExpect(jsonPath("$.avatar").value(4));
        mvc.perform(put(path).cookie(other).contentType(APPLICATION_JSON).content(JOB))
                .andExpect(status().isForbidden());
        mvc.perform(delete(path).cookie(other)).andExpect(status().isForbidden());
        mvc.perform(put(path).cookie(author).contentType(APPLICATION_JSON)
                .content(JOB.replace("月亮", "星光"))).andExpect(jsonPath("$.title").value("看守星光"));
        mvc.perform(get("/api/jobs").cookie(author)).andExpect(jsonPath("$[0].title").value("看守星光"));
        mvc.perform(delete(path).cookie(author)).andExpect(status().isNoContent());
        mvc.perform(get(path).cookie(author)).andExpect(status().isNotFound());
    }

    @Test
    void likesAndSavesArePrivateAndIdempotent() throws Exception {
        Cookie author = visit();
        Cookie other = visit();
        long id = newJob(author);
        String path = "/api/jobs/" + id;
        for (String reaction : new String[]{"like", "like", "save", "save"}) {
            mvc.perform(put(path + "/" + reaction).cookie(other)
                    .contentType(APPLICATION_JSON).content("{\"active\":true}"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.likes").value(1));
        }
        mvc.perform(get(path).cookie(author)).andExpect(jsonPath("$.likes").value(1))
                .andExpect(jsonPath("$.liked").value(false)).andExpect(jsonPath("$.saved").value(false));
        mvc.perform(put(path + "/like").cookie(other).contentType(APPLICATION_JSON).content("{\"active\":false}"))
                .andExpect(jsonPath("$.liked").value(false)).andExpect(jsonPath("$.saved").value(true))
                .andExpect(jsonPath("$.likes").value(0));
        mvc.perform(delete(path).cookie(author)).andExpect(status().isNoContent());
        assertThat(db.queryForObject("SELECT COUNT(*) FROM guild_reactions WHERE job_id = ?", Long.class, id))
                .isZero();
    }

    @Test
    void repliesBelongToTheCommenterAndDisappearWithThePost() throws Exception {
        Cookie author = visit();
        Cookie other = visit();
        long id = newJob(author);
        String path = "/api/jobs/" + id;
        String body = "{\"body\":\"可否提前下班？\"}";
        JsonNode reply = created(mvc.perform(post(path + "/comments").cookie(other)
                .contentType(APPLICATION_JSON).content(body)));
        String replyPath = "/api/comments/" + reply.required("id").asLong();
        mvc.perform(get(path).cookie(author)).andExpect(jsonPath("$.commentCount").value(1))
                .andExpect(jsonPath("$.comments[0].mine").value(false));
        mvc.perform(delete(replyPath).cookie(author)).andExpect(status().isForbidden());
        mvc.perform(delete(replyPath).cookie(other)).andExpect(status().isNoContent());
        mvc.perform(get(path).cookie(other)).andExpect(jsonPath("$.comments").isEmpty());
        created(mvc.perform(post(path + "/comments").cookie(other).contentType(APPLICATION_JSON).content(body)));
        mvc.perform(delete(path).cookie(author)).andExpect(status().isNoContent());
        assertThat(db.queryForObject("SELECT COUNT(*) FROM guild_comments WHERE job_id = ?", Long.class, id))
                .isZero();
    }

    @Test
    void rejectsCrossOriginWritesAndInvalidFields() throws Exception {
        Cookie author = visit();
        mvc.perform(post("/api/jobs").cookie(author).header("Origin", "https://example.com")
                .contentType(APPLICATION_JSON).content(JOB)).andExpect(status().isForbidden());
        mvc.perform(post("/api/jobs").cookie(author).header("Origin", "http://localhost")
                .contentType(APPLICATION_JSON).content(JOB)).andExpect(status().isCreated());
        for (String bad : new String[]{JOB.replace("看守月亮", "    "), JOB.replace("原创", "别的"),
                JOB.replace("龙鳞", "💰".repeat(25)), JOB.replace(":5", ":12")}) {
            mvc.perform(post("/api/jobs").cookie(author).contentType(APPLICATION_JSON).content(bad))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").isString());
        }
    }
}
