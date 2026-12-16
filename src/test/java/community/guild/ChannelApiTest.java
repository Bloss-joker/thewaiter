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
class ChannelApiTest {
    private static final String BASE = "/api/channel";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired JdbcTemplate db;

    private Cookie visit() throws Exception {
        return mvc.perform(get("/api/me")).andExpect(status().isOk())
                .andReturn().getResponse().getCookie("guild_visitor");
    }

    private long publish(Cookie viewer) throws Exception {
        var response = mvc.perform(post(BASE).cookie(viewer).contentType(APPLICATION_JSON)
                        .content("{\"kind\":\"闲聊\",\"body\":\"  听说今天放假 🌙  \"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.mine").value(true))
                .andExpect(jsonPath("$.replies").isEmpty()).andExpect(jsonPath("$.likes").value(0))
                .andExpect(jsonPath("$.body").value("听说今天放假 🌙"))
                .andReturn().getResponse();
        return mapper.readTree(response.getContentAsByteArray()).required("id").asLong();
    }

    private JsonNode reply(Cookie viewer, long id) throws Exception {
        var response = mvc.perform(post(BASE + "/" + id + "/replies").cookie(viewer)
                        .contentType(APPLICATION_JSON).content("{\"body\":\" 来了！ \"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.mine").value(false))
                .andReturn().getResponse();
        JsonNode replies = mapper.readTree(response.getContentAsByteArray()).required("replies");
        JsonNode last = replies.get(replies.size() - 1);
        assertThat(last.required("mine").asBoolean()).isTrue();
        assertThat(last.required("body").asText()).isEqualTo("来了！");
        return last;
    }

    @Test
    void timelineKeepsAuthorshipAndCascadesRemoval() throws Exception {
        Cookie author = visit();
        Cookie visitor = visit();
        long older = publish(author);
        long id = publish(author);
        String thread = BASE + "/" + id;
        long replyId = reply(visitor, id).required("id").asLong();

        mvc.perform(put("/api/me").cookie(visitor).contentType(APPLICATION_JSON)
                .content("{\"nickname\":\"时间旅行者\",\"avatar\":6}")).andExpect(status().isOk());
        mvc.perform(get(BASE).cookie(author)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value((int) id))
                .andExpect(jsonPath("$[1].id").value((int) older))
                .andExpect(jsonPath("$[0].replies[0].author").value("时间旅行者"))
                .andExpect(jsonPath("$[0].replies[0].avatar").value(6))
                .andExpect(jsonPath("$[0].replies[0].mine").value(false));
        mvc.perform(delete(thread).cookie(visitor)).andExpect(status().isForbidden());
        mvc.perform(delete(BASE + "/replies/" + replyId).cookie(author)).andExpect(status().isForbidden());
        mvc.perform(delete(BASE + "/replies/" + replyId).cookie(visitor)).andExpect(status().isNoContent());

        reply(visitor, id);
        mvc.perform(put(thread + "/like").cookie(visitor).contentType(APPLICATION_JSON)
                .content("{\"active\":true}")).andExpect(status().isOk());
        mvc.perform(delete(thread).cookie(author)).andExpect(status().isNoContent());
        assertThat(db.queryForObject("SELECT COUNT(*) FROM guild_channel_replies WHERE post_id=?", Long.class, id)).isZero();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM guild_channel_likes WHERE post_id=?", Long.class, id)).isZero();
        mvc.perform(post(thread + "/replies").cookie(visitor).contentType(APPLICATION_JSON)
                .content("{\"body\":\"还有人吗\"}")).andExpect(status().isNotFound());
    }

    @Test
    void likesAreIdempotentAndViewerSpecific() throws Exception {
        Cookie author = visit();
        Cookie visitor = visit();
        String path = BASE + "/" + publish(author) + "/like";
        for (boolean active : new boolean[]{true, true, false, false}) {
            mvc.perform(put(path).cookie(visitor).contentType(APPLICATION_JSON)
                            .content(mapper.writeValueAsBytes(Map.of("active", active))))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.liked").value(active))
                    .andExpect(jsonPath("$.likes").value(active ? 1 : 0));
            mvc.perform(get(BASE).cookie(author)).andExpect(jsonPath("$[0].liked").value(false))
                    .andExpect(jsonPath("$[0].likes").value(active ? 1 : 0));
        }
    }

    @Test
    void blocksForgedAnnouncementsAndInvalidText() throws Exception {
        Cookie visitor = visit();
        for (String kind : new String[]{"公告", "系统", "未知"}) {
            mvc.perform(post(BASE).cookie(visitor).contentType(APPLICATION_JSON)
                    .content(mapper.writeValueAsBytes(Map.of("kind", kind, "body", "发言"))))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").isString());
        }
        long id = publish(visitor);
        for (String body : new String[]{"  ", "哈".repeat(1501)}) {
            mvc.perform(post(BASE).cookie(visitor).contentType(APPLICATION_JSON)
                    .content(mapper.writeValueAsBytes(Map.of("kind", "求助", "body", body))))
                    .andExpect(status().isBadRequest());
        }
        for (String body : new String[]{"  ", "哈".repeat(601)}) {
            mvc.perform(post(BASE + "/" + id + "/replies").cookie(visitor).contentType(APPLICATION_JSON)
                    .content(mapper.writeValueAsBytes(Map.of("body", body))))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(post(BASE).cookie(visitor).header("Origin", "https://example.com").contentType(APPLICATION_JSON)
                .content("{\"kind\":\"吐槽\",\"body\":\"周报\"}")).andExpect(status().isForbidden());
    }

    @Test
    void seedIsIndependentIdempotentAndOwnedByNoVisitor() throws Exception {
        Cookie visitor = visit();
        long published = publish(visitor);
        long members = db.queryForObject("SELECT COUNT(*) FROM guild_members", Long.class);
        var demo = new ChannelDemoData(db, mapper);
        demo.run(null);
        long before = db.queryForObject("SELECT COUNT(*) FROM guild_channel_replies", Long.class);
        demo.run(null);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM guild_members", Long.class)).isEqualTo(members);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM guild_channel_replies", Long.class)).isEqualTo(before);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM guild_channel_posts WHERE demo_number IS NOT NULL",
                Integer.class)).isEqualTo(16);
        long announcement = db.queryForObject(
                "SELECT id FROM guild_channel_posts WHERE kind='公告' ORDER BY created_ms DESC LIMIT 1", Long.class);
        mvc.perform(get(BASE).cookie(visitor)).andExpect(jsonPath("$[0].id").value((int) published));
        mvc.perform(delete(BASE + "/" + announcement).cookie(visitor)).andExpect(status().isForbidden());
        reply(visitor, announcement);
    }
}
