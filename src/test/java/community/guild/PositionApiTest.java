package community.guild;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.util.ArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@EnabledIfEnvironmentVariable(named = "GUILD_TEST_URL", matches = "jdbc:mysql://[^/]+/[A-Za-z0-9_]+_test([?].*)?")
@SpringBootTest(properties = {"spring.datasource.url=${GUILD_TEST_URL}", "guild.seed=false"})
@AutoConfigureMockMvc
@Transactional
class PositionApiTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired JdbcTemplate db;
    @Autowired BoardStore store;

    private ObjectNode draft() {
        return mapper.createObjectNode().put("title", "梦境接线员").put("world", "梦工厂")
                .put("category", "原创").put("location", "梦里").put("icon", 2)
                .put("amount", "2").put("currency", "个好梦").put("period", "晚")
                .put("description", "接听梦里的电话。");
    }

    private Cookie visit() throws Exception {
        return mvc.perform(get("/api/me")).andReturn().getResponse().getCookie("guild_visitor");
    }

    @Test
    void detailsAreOptionalEditableAndOwnedByThePublisher() throws Exception {
        Cookie owner = visit();
        Cookie guest = visit();
        ObjectNode full = draft().put("contact", " 织梦人 ").put("experience", "当过接线员")
                .put("education", "小学").put("duties", "接电话\n记笔记")
                .put("requirements", "喜欢睡觉").put("bonus", "爱做梦");
        var result = mvc.perform(post("/api/jobs").cookie(owner).contentType(APPLICATION_JSON)
                        .content(full.toString()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.contact").value("织梦人"))
                .andExpect(jsonPath("$.author").value("无业游民"))
                .andExpect(jsonPath("$.duties").value("接电话\n记笔记"))
                .andExpect(jsonPath("$.education").value("小学"))
                .andExpect(jsonPath("$.experience").value("当过接线员"))
                .andExpect(jsonPath("$.bonus").value("爱做梦"))
                .andExpect(jsonPath("$.requirements").value("喜欢睡觉"))
                .andReturn().getResponse();
        long id = mapper.readTree(result.getContentAsByteArray()).required("id").asLong();
        String path = "/api/jobs/" + id;
        mvc.perform(put(path).cookie(guest).contentType(APPLICATION_JSON)
                .content(draft().put("contact", "冒名").toString())).andExpect(status().isForbidden());
        mvc.perform(put(path).cookie(owner).contentType(APPLICATION_JSON).content(draft().toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.contact").value("织梦人"));
        mvc.perform(put(path).cookie(owner).contentType(APPLICATION_JSON)
                .content(draft().put("bonus", "会画画").put("contact", " ").put("education", "").toString()))
                .andExpect(status().isOk());
        mvc.perform(get(path).cookie(guest)).andExpect(jsonPath("$.contact").value("无业游民"))
                .andExpect(jsonPath("$.education").value("学历不限"))
                .andExpect(jsonPath("$.bonus").value("会画画"))
                .andExpect(jsonPath("$.duties").value("接电话\n记笔记"));
        mvc.perform(delete(path).cookie(owner)).andExpect(status().isNoContent());
        assertThat(db.queryForObject("SELECT COUNT(*) FROM guild_positions WHERE job_id=?", Long.class, id))
                .isZero();
    }

    @Test
    void overlongFieldsAreRejectedBeforeWriting() throws Exception {
        Cookie owner = visit();
        for (ObjectNode bad : new ObjectNode[]{draft().put("contact", "李".repeat(31)),
                draft().put("experience", "年".repeat(41)), draft().put("education", "学".repeat(41)),
                draft().put("duties", "听".repeat(2001)), draft().put("requirements", "想".repeat(2001)),
                draft().put("bonus", "画".repeat(1001))}) {
            mvc.perform(post("/api/jobs").cookie(owner).contentType(APPLICATION_JSON).content(bad.toString()))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").isString());
        }
    }

    @Test
    void upgradeMatchesEverySeedWithoutTouchingVisitorsOrOverwritingDetails() throws Exception {
        var data = new PositionDemoData(db, mapper);
        var sampleIds = new ArrayList<Long>();
        try (var input = new ClassPathResource("seed.json").getInputStream()) {
            for (var row : mapper.readTree(input)) {
                var sample = mapper.treeToValue(row, Board.Draft.class).checked();
                var author = new Board.Profile(row.required("author").asText(), row.required("avatar").asInt());
                long seed = store.addMember(null, author);
                sampleIds.add(store.insertJob(seed, sample, 0, 0));
                if (sampleIds.size() == 1) {
                    long visitor = store.addMember(new SecureRandom().generateSeed(32), author);
                    long other = store.insertJob(visitor, sample, 0, 0);
                    data.backfill();
                    var original = store.detail(visitor, other);
                    assertThat(original.contact()).isEqualTo(author.nickname());
                    assertThat(original.experience()).isEqualTo("经验不限");
                    assertThat(original.duties()).isEmpty();
                }
            }
        }
        data.backfill();
        for (long id : sampleIds) {
            var view = store.detail(0, id);
            assertThat(view.contact()).isNotBlank();
            assertThat(view.duties()).isNotBlank();
            assertThat(view.requirements()).isNotBlank();
            assertThat(view.bonus()).isNotBlank();
        }
        db.update("UPDATE guild_positions SET contact = '已交接' WHERE job_id = ?", sampleIds.getFirst());
        data.backfill();
        assertThat(store.detail(0, sampleIds.getFirst()).contact()).isEqualTo("已交接");
    }
}
