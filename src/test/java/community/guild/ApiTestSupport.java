package community.guild;

import jakarta.servlet.http.Cookie;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcBuilderCustomizer;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

@Import(ApiTestSupport.SameOrigin.class)
abstract class ApiTestSupport {
    @TestConfiguration
    static class SameOrigin {
        @Bean
        MockMvcBuilderCustomizer browserHeaders() {
            return builder -> builder.defaultRequest(get("/")
                    .header("Host", "localhost").header("Origin", "http://localhost"));
        }
    }

    @Autowired private AccountService accounts;

    Cookie member(MockMvc mvc) throws Exception {
        long id = (long) mvc.perform(get("/api/me")).andReturn().getRequest().getAttribute("viewer");
        return new Cookie(AccountService.SESSION, accounts.register(id, UUID.randomUUID() + "@example.test", null));
    }
}
