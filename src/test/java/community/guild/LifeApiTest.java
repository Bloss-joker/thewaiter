package community.guild;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@EnabledIfEnvironmentVariable(named = "GUILD_TEST_URL", matches = "jdbc:mysql://[^/]+/[A-Za-z0-9_]+_test([?].*)?")
@SpringBootTest(properties = {"spring.datasource.url=${GUILD_TEST_URL}", "guild.seed=false", "guild.life.ai-key="})
@AutoConfigureMockMvc
@Transactional
class LifeApiTest extends ApiTestSupport {
    @Autowired MockMvc mvc;

    @Test
    void privateGenerationDoesNotChangeResume() throws Exception {
        String endpoint = "/api/life/generate";
        String json = "{\"body\":\"睡了三个小时，下楼拿外卖\",\"variant\":0,\"ai\":true}";
        mvc.perform(get("/api/life/config")).andExpect(status().isUnauthorized());
        mvc.perform(post(endpoint).contentType(APPLICATION_JSON).content(json)).andExpect(status().isUnauthorized());
        Cookie user = member(mvc);
        mvc.perform(get("/api/life/config").cookie(user)).andExpect(status().isOk())
                .andExpect(jsonPath("$.aiAvailable").value(false));
        String before = mvc.perform(get("/api/resume").cookie(user)).andReturn().getResponse().getContentAsString();
        mvc.perform(post(endpoint).cookie(user).contentType(APPLICATION_JSON).content(json))
                .andExpect(status().isOk()).andExpect(jsonPath("$.duration").value("三个小时"))
                .andExpect(jsonPath("$.description").value(containsString("物资")))
                .andExpect(jsonPath("$.description").value(containsString("被窝")))
                .andExpect(jsonPath("$.ai").value(false));
        mvc.perform(get("/api/resume").cookie(user)).andExpect(content().string(before));
        for (String invalid : new String[]{"{}", "{\"body\":\"  \"}", "{\"body\":\"" + "很".repeat(201) + "\"}",
                "{\"body\":\"好\",\"variant\":10}", "{\"body\":\"好\",\"variant\":-1}"}) {
            mvc.perform(post(endpoint).cookie(user).contentType(APPLICATION_JSON).content(invalid))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").isNotEmpty());
        }
    }
}
