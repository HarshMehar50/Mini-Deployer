package org.example.minis3deployer.auth;

import com.jayway.jsonpath.JsonPath;
import org.example.minis3deployer.domain.Deployment;
import org.example.minis3deployer.domain.Project;
import org.example.minis3deployer.domain.User;
import org.example.minis3deployer.repository.ApiTokenRepository;
import org.example.minis3deployer.repository.DeploymentRepository;
import org.example.minis3deployer.repository.ProjectRepository;
import org.example.minis3deployer.repository.UserRepository;
import org.example.minis3deployer.storage.S3StorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Real logins and tokens through the whole filter chain. */
@SpringBootTest
@AutoConfigureMockMvc
class AuthFlowTest {

    private static final String PASSWORD = "correct horse";

    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired ProjectRepository projects;
    @Autowired DeploymentRepository deployments;
    @Autowired ApiTokenRepository tokens;
    @Autowired PasswordEncoder passwords;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean S3StorageService storage;

    @BeforeEach
    void clean() {
        tokens.deleteAll();
        deployments.deleteAll();
        projects.deleteAll();
        users.deleteAll();
    }

    @Test
    void apiRequiresLoginButHealthAndSitesDoNot() throws Exception {
        mvc.perform(get("/api/projects")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/system")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/tokens")).andExpect(status().isUnauthorized());
        mvc.perform(delete("/api/projects/" + UUID.randomUUID())).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/health")).andExpect(status().isOk());
        mvc.perform(get("/sites/nope/")).andExpect(status().isNotFound());
    }

    @Test
    void firstAccountAdoptsExistingProjectsThenRegistrationCloses() throws Exception {
        Project old = projects.save(new Project(null, "Old", "old"));
        mvc.perform(get("/api/auth/status")).andExpect(jsonPath("$.firstRun").value(true));

        MockHttpSession session = session(credentials("/api/auth/register", " Alice ", PASSWORD)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.username").value("alice")).andReturn());

        mvc.perform(get("/api/projects").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(old.getId().toString()));
        mvc.perform(get("/api/auth/status"))
                .andExpect(jsonPath("$.firstRun").value(false))
                .andExpect(jsonPath("$.registrationOpen").value(false));
        credentials("/api/auth/register", "mallory", PASSWORD).andExpect(status().isForbidden());
        assertThat(users.count()).isEqualTo(1);
    }

    @Test
    void loginStartsFreshSessionAndLogoutEndsIt() throws Exception {
        user("alice");
        credentials("/api/auth/login", "alice", "wrong").andExpect(status().isUnauthorized());
        credentials("/api/auth/login", "nobody", PASSWORD).andExpect(status().isUnauthorized());

        MockHttpSession planted = new MockHttpSession();
        MockHttpSession session = session(mvc.perform(json(post("/api/auth/login"), login("ALICE", PASSWORD))
                .session(planted)).andExpect(status().isOk()).andReturn());
        assertThat(planted.isInvalid()).isTrue();
        assertThat(session.getId()).isNotEqualTo(planted.getId());
        mvc.perform(get("/api/projects").session(session)).andExpect(status().isOk());

        mvc.perform(post("/api/auth/logout").session(session)).andExpect(status().isNoContent());
        assertThat(session.isInvalid()).isTrue();
    }

    @Test
    void repeatedFailuresAreThrottledEvenWithTheRightPassword() throws Exception {
        user("throttled");
        for (int i = 0; i < LoginThrottle.MAX_FAILURES; i++) {
            credentials("/api/auth/login", "throttled", "wrong").andExpect(status().isUnauthorized());
        }
        credentials("/api/auth/login", "throttled", PASSWORD).andExpect(status().isTooManyRequests());
    }

    @Test
    void usersCannotSeeOrChangeEachOthersProjects() throws Exception {
        User alice = user("alice");
        user("bob");
        Project p = projects.save(new Project(alice.getId(), "Private", "private"));
        Deployment d = deployments.save(new Deployment(p.getId(), "site.zip", null, false));
        MockHttpSession bob = logIn("bob");

        mvc.perform(get("/api/projects").session(bob)).andExpect(jsonPath("$", hasSize(0)));
        String project = "/api/projects/" + p.getId();
        String deployment = "/api/deployments/" + d.getId();
        for (MockHttpServletRequestBuilder request : new MockHttpServletRequestBuilder[]{
                get(project), delete(project), json(patch(project), "{\"name\":\"Mine\"}"),
                get(project + "/deployments"), post(project + "/deployments/" + d.getId() + "/promote"),
                get(deployment), get(deployment + "/logs"), delete(deployment)}) {
            mvc.perform(request.session(bob)).andExpect(status().isNotFound());
        }
        mvc.perform(get(project).session(logIn("alice"))).andExpect(status().isOk());
    }

    @Test
    void apiTokenLifecycle() throws Exception {
        user("alice");
        user("bob");
        MockHttpSession alice = logIn("alice");
        String body = mvc.perform(json(post("/api/tokens"), "{\"name\":\"CI\",\"expiresInDays\":30}").session(alice))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String secret = JsonPath.read(body, "$.secret");
        String id = JsonPath.read(body, "$.token.id");

        // Works for the API, without a session, and as alice.
        MvcResult created = mvc.perform(json(post("/api/projects"), "{\"name\":\"From CI\"}")
                        .header("Authorization", "Bearer " + secret))
                .andExpect(status().isCreated()).andReturn();
        assertThat(created.getRequest().getSession(false)).isNull();
        mvc.perform(get("/api/projects").session(alice)).andExpect(jsonPath("$", hasSize(1)));

        // The secret is neither stored nor listed.
        mvc.perform(get("/api/tokens").session(alice))
                .andExpect(jsonPath("$[0].lastUsedAt").isNotEmpty())
                .andExpect(jsonPath("$[0].secret").doesNotExist());
        assertThat(jdbc.queryForList("select * from api_tokens").toString()).doesNotContain(secret);

        // Tokens cannot manage tokens, and bob cannot revoke alice's.
        mvc.perform(json(post("/api/tokens"), "{\"name\":\"more\"}").header("Authorization", "Bearer " + secret))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/tokens/" + id).session(logIn("bob"))).andExpect(status().isNotFound());

        // Expired, then revoked, then nonsense.
        jdbc.update("update api_tokens set expires_at = dateadd('DAY', -1, current_timestamp)");
        bearer(secret).andExpect(status().isUnauthorized());
        jdbc.update("update api_tokens set expires_at = null");
        bearer(secret).andExpect(status().isOk());
        mvc.perform(delete("/api/tokens/" + id).session(alice)).andExpect(status().isNoContent());
        bearer(secret).andExpect(status().isUnauthorized());
        bearer("ms3_nonsense").andExpect(status().isUnauthorized());
    }

    @Test
    void otherOriginsCannotUseTheSessionCookie() throws Exception {
        user("alice");
        MockHttpSession alice = logIn("alice");
        for (String origin : new String[]{"null", "http://evil.localhost:8085"}) {
            mvc.perform(json(post("/api/projects"), "{\"name\":\"x\"}").session(alice).header("Origin", origin))
                    .andExpect(status().isForbidden());
        }
        assertThat(projects.count()).isZero();
        mvc.perform(json(post("/api/projects"), "{\"name\":\"x\"}").session(alice)
                .header("Origin", "http://localhost:5173")).andExpect(status().isCreated());
    }

    private User user(String name) {
        return users.save(new User(name, passwords.encode(PASSWORD)));
    }

    private MockHttpSession logIn(String name) throws Exception {
        return session(credentials("/api/auth/login", name, PASSWORD).andExpect(status().isOk()).andReturn());
    }

    private ResultActions credentials(String url, String username, String password) throws Exception {
        return mvc.perform(json(post(url), login(username, password)));
    }

    private ResultActions bearer(String secret) throws Exception {
        return mvc.perform(get("/api/projects").header("Authorization", "Bearer " + secret));
    }

    private static MockHttpSession session(MvcResult result) {
        return (MockHttpSession) result.getRequest().getSession(false);
    }

    private static String login(String username, String password) {
        return "{\"username\":\"%s\",\"password\":\"%s\"}".formatted(username, password);
    }

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body) {
        return request.contentType(MediaType.APPLICATION_JSON).content(body);
    }
}
