package community.guild;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.server.ResponseStatusException;

import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Use real commits: a rejected request must not roll back an OTP attempt or consumption. */
@EnabledIfEnvironmentVariable(named = "GUILD_TEST_URL", matches = "jdbc:mysql://[^/]+/[A-Za-z0-9_]+_test([?].*)?")
@SpringBootTest(properties = {"spring.datasource.url=${GUILD_TEST_URL}", "guild.seed=false"})
@AutoConfigureMockMvc
class AuthApiTest extends ApiTestSupport {
    @Autowired BoardStore board;
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired JdbcTemplate db;
    @MockitoBean CodeMailer mailer;

    private final String email = "guild-" + UUID.randomUUID() + "@example.test";
    private final Set<Long> visitors = new HashSet<>();

    @BeforeEach
    void enableMockMail() {
        when(mailer.configured()).thenReturn(true);
    }

    @AfterEach
    void removeFixtures() {
        db.update("DELETE FROM guild_email_codes WHERE email=?", email);
        for (long id : visitors) {
            db.update("DELETE FROM guild_jobs WHERE member_id=?", id);
            db.update("DELETE FROM guild_resumes WHERE member_id=?", id);
            db.update("DELETE FROM guild_members WHERE id=?", id);
        }
    }

    private ResultActions perform(RequestBuilder request) throws Exception {
        return mvc.perform(request).andDo(result -> {
            // Include replacement visitors allocated after logout or an invalidated cookie.
            Cookie issued = result.getResponse().getCookie("guild_visitor");
            if (issued != null && issued.getMaxAge() > 0) {
                visitors.add((Long) result.getRequest().getAttribute("viewer"));
            }
        });
    }

    private Cookie visit() throws Exception {
        return perform(get("/api/me")).andExpect(status().isOk())
                .andReturn().getResponse().getCookie("guild_visitor");
    }

    private ResultActions requestCode(Cookie visitor, String address, String purpose) throws Exception {
        return perform(post("/api/auth/code").cookie(visitor).contentType(APPLICATION_JSON)
                .content(mapper.writeValueAsBytes(Map.of("email", address, "purpose", purpose))));
    }

    private String delivered(Cookie visitor, String purpose) throws Exception {
        var response = requestCode(visitor, email, purpose).andExpect(status().isOk())
                .andExpect(jsonPath("$.expiresIn").value(300))
                .andExpect(jsonPath("$.retryAfter").value(60))
                .andExpect(jsonPath("$.code").doesNotExist())
                .andReturn().getResponse();
        var captor = ArgumentCaptor.forClass(String.class);
        verify(mailer, atLeastOnce()).send(eq(email), captor.capture(), eq(purpose));
        String code = captor.getValue();
        assertThat(code).matches("[0-9]{6}");
        assertThat(response.getContentAsString()).doesNotContain(code);
        return code;
    }

    private ResultActions submit(Cookie visitor, String purpose, String code) throws Exception {
        return perform(post("/api/auth/" + purpose).cookie(visitor).contentType(APPLICATION_JSON)
                .content(mapper.writeValueAsBytes(Map.of("email", email, "code", code))));
    }

    private Cookie session(Cookie visitor, String purpose) throws Exception {
        var response = submit(visitor, purpose, delivered(visitor, purpose))
                .andExpect(status().isOk()).andExpect(jsonPath("$.authenticated").value(true))
                .andExpect(jsonPath("$.configured").value(true))
                .andExpect(jsonPath("$.email").isString())
                .andExpect(cookie().httpOnly("guild_session", true))
                .andExpect(cookie().path("guild_session", "/api"))
                .andReturn().getResponse();
        assertThat(response.getContentAsString()).doesNotContain(email);
        return response.getCookie("guild_session");
    }

    @Test
    void registrationKeepsVisitorContentAndRevokesOldVisitorToken() throws Exception {
        Cookie visitor = visit();
        perform(get("/api/auth/status").cookie(visitor))
                .andExpect(jsonPath("$.authenticated").value(false))
                .andExpect(jsonPath("$.configured").value(true));
        // Simulate a job and bookmark saved before guest writes were restricted.
        long legacyMember = (long) perform(get("/api/me").cookie(visitor)).andReturn().getRequest().getAttribute("viewer");
        long id = board.create(legacyMember, new Board.Draft("云朵试睡员", "白日梦", "原创", "天空",
                "三个", "好梦", "周", "挑出最软的云。", 3)).id();
        board.react(legacyMember, id, "save", true);
        String path = "/api/jobs/" + id;
        Cookie registered = session(visitor, "register");
        perform(get(path).cookie(registered)).andExpect(jsonPath("$.mine").value(true))
                .andExpect(jsonPath("$.saved").value(true));
        perform(get(path).cookie(visitor)).andExpect(jsonPath("$.mine").value(false))
                .andExpect(jsonPath("$.saved").value(false));
    }

    @Test
    void anotherBrowserRestoresAccountWithoutMergingItsGuestAndLogoutRevokesSession() throws Exception {
        Cookie owner = visit(), other = visit();
        Cookie first = session(owner, "register");
        perform(put("/api/resume").cookie(first).contentType(APPLICATION_JSON)
                .content("{\"intro\":\"云端旅人\"}")).andExpect(status().isOk());
        Cookie second = session(other, "login");
        assertThat(second.getValue()).isNotEqualTo(first.getValue());
        perform(get("/api/resume").cookie(other, second)).andExpect(jsonPath("$.intro").value("云端旅人"));
        perform(post("/api/auth/logout").cookie(second, other).contentType(APPLICATION_JSON).content("{}"))
                .andExpect(status().isNoContent()).andExpect(cookie().maxAge("guild_session", 0));
        perform(get("/api/auth/status").cookie(second, other))
                .andExpect(jsonPath("$.authenticated").value(false));
        perform(get("/api/resume").cookie(second, other)).andExpect(status().isUnauthorized());
    }

    @Test
    void guestsMayBrowseButPersonalOperationsRequireASession() throws Exception {
        Cookie visitor = visit();
        perform(get("/api/jobs").cookie(visitor)).andExpect(status().isOk());
        perform(get("/api/channel").cookie(visitor)).andExpect(status().isOk());
        for (String path : new String[]{"/api/inbox", "/api/chats", "/api/resume", "/api/chats/1/messages"}) {
            perform(get(path).cookie(visitor)).andExpect(status().isUnauthorized());
        }
        for (String path : new String[]{"/api/jobs", "/api/chats", "/api/channel", "/api/jobs/1/comments"}) {
            perform(post(path).cookie(visitor).contentType(APPLICATION_JSON).content("{}")).andExpect(status().isUnauthorized());
        }
        for (String path : new String[]{"/api/jobs/1/save", "/api/jobs/1/like", "/api/me", "/api/resume"}) {
            perform(put(path).cookie(visitor).contentType(APPLICATION_JSON).content("{}")).andExpect(status().isUnauthorized());
        }
    }

    @Test
    void codesArePurposeBoundSingleUseAndExpireAfterFiveMinutes() throws Exception {
        Cookie user = visit(), another = visit();
        String code = delivered(user, "register");
        submit(user, "login", code).andExpect(status().isBadRequest());
        submit(user, "register", code).andExpect(status().isOk());
        submit(another, "register", code).andExpect(status().isBadRequest());
        String expired = delivered(another, "login");
        db.update("UPDATE guild_email_codes SET sent_ms=? WHERE email=?", System.currentTimeMillis() - 301_000, email);
        submit(another, "login", expired).andExpect(status().isBadRequest());
        String valid = delivered(another, "login");
        submit(another, "login", valid).andExpect(status().isOk());
        submit(another, "login", valid).andExpect(status().isBadRequest());
    }

    @Test
    void cooldownAndFailedAttemptLimitPersistAcrossRequests() throws Exception {
        Cookie visitor = visit();
        String code = delivered(visitor, "register");
        requestCode(visitor, email.toUpperCase(Locale.ROOT), "register").andExpect(status().isTooManyRequests());
        verify(mailer, times(1)).send(anyString(), anyString(), anyString());
        String wrong = code.equals("000000") ? "000001" : "000000";
        for (int i = 0; i < 5; i++) {
            submit(visitor, "register", wrong).andExpect(status().isBadRequest());
        }
        submit(visitor, "register", code).andExpect(status().isTooManyRequests());
        perform(get("/api/auth/status").cookie(visitor)).andExpect(jsonPath("$.authenticated").value(false));
    }

    @Test
    void accountConflictsAreDisclosedOnlyAfterProofOfEmailOwnership() throws Exception {
        Cookie user = visit(), other = visit();
        submit(user, "login", delivered(user, "login")).andExpect(status().isConflict());
        session(user, "register");
        submit(other, "register", delivered(other, "register")).andExpect(status().isConflict());
        perform(get("/api/auth/status").cookie(other)).andExpect(jsonPath("$.authenticated").value(false));
    }

    @Test
    void validationAndOriginProtectionRunBeforeEmailDelivery() throws Exception {
        Cookie user = visit();
        requestCode(user, "bad-address", "register").andExpect(status().isBadRequest());
        requestCode(user, email, "invalid").andExpect(status().isBadRequest());
        perform(post("/api/auth/code").cookie(user).header("Origin", "https://other.example.test")
                .contentType(APPLICATION_JSON)
                .content(mapper.writeValueAsBytes(Map.of("email", email, "purpose", "register"))))
                .andExpect(status().isForbidden());
        when(mailer.configured()).thenReturn(false);
        requestCode(user, email, "register").andExpect(status().isServiceUnavailable());
        verify(mailer, never()).send(anyString(), anyString(), anyString());
    }

    @Test
    void failedDeliveryDoesNotBlockImmediateRetry() throws Exception {
        Cookie user = visit();
        doThrow(new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "发送失败")).doNothing()
                .when(mailer).send(eq(email), anyString(), eq("register"));
        requestCode(user, email, "register").andExpect(status().isServiceUnavailable());
        assertThat(db.queryForList("SELECT email FROM guild_email_codes WHERE email=?", email)).isEmpty();
        session(user, "register");
    }
}
