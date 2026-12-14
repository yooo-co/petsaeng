package com.petlifecycle.security;

import java.time.LocalDate;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 필터 체인까지 포함한 인증·CSRF·권한 흐름.
 */
@SpringBootTest(properties = "OPERATOR_MEMBER_IDS=" + SecurityFlowTest.OPERATOR_ID)
@Transactional
class SecurityFlowTest {

    static final String OPERATOR_ID = "00000000-0000-0000-0000-0000000000aa";
    private static final String PASSWORD = "example-password";

    @Autowired WebApplicationContext context;
    @Autowired JdbcTemplate database;
    @Autowired PasswordEncoder passwords;

    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        insertMember(UUID.randomUUID(), "guardian@example.test", "1");
        insertMember(UUID.fromString(OPERATOR_ID), "operator@example.test", "2");
    }

    @Test
    void publicEndpointsAreOpenAndOthersNeedLogin() throws Exception {
        mvc.perform(get("/api/health")).andExpect(status().isOk());
        mvc.perform(get("/api/me")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/pet-notebook")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/operator/business-applications")).andExpect(status().isUnauthorized());
    }

    @Test
    void stateChangingRequestsNeedTheCsrfToken() throws Exception {
        var session = new MockHttpSession();
        mvc.perform(post("/api/login").session(session)
                        .contentType(MediaType.APPLICATION_JSON).content(credentials("guardian@example.test")))
                .andExpect(status().isForbidden())
                .andExpect(header().string(SecurityConfig.CSRF_REJECTED_HEADER, "true"));

        var body = mvc.perform(get("/api/csrf").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.headerName").value("X-CSRF-TOKEN"))
                .andReturn().getResponse().getContentAsString();
        String token = JsonPath.read(body, "$.token");
        mvc.perform(post("/api/login").session(session).header("X-CSRF-TOKEN", "wrong-" + token)
                        .contentType(MediaType.APPLICATION_JSON).content(credentials("guardian@example.test")))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/login").session(session).header("X-CSRF-TOKEN", token)
                        .contentType(MediaType.APPLICATION_JSON).content(credentials("guardian@example.test")))
                .andExpect(status().isNoContent());
    }

    @Test
    void loginStartsANewSessionAndLogoutEndsIt() throws Exception {
        var anonymous = new MockHttpSession();
        mvc.perform(post("/api/login").session(anonymous).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"email":"guardian@example.test","password":"wrong-password"}
                                """))
                .andExpect(status().isUnauthorized());

        var session = login(anonymous, " Guardian@Example.test ");
        assertNotEquals(anonymous.getId(), session.getId());
        assertTrue(anonymous.isInvalid());

        mvc.perform(get("/api/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Example"));
        mvc.perform(post("/api/logout").session(session).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(get("/api/me").session(session)).andExpect(status().isUnauthorized());
    }

    @Test
    void onlyOperatorsReachTheReviewApi() throws Exception {
        var guardian = login(new MockHttpSession(), "guardian@example.test");
        var operator = login(new MockHttpSession(), "operator@example.test");

        mvc.perform(get("/api/operator/business-applications").session(guardian))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist(SecurityConfig.CSRF_REJECTED_HEADER));
        mvc.perform(post("/api/operator/business-applications/0000000099/decision").session(guardian).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"approved\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/operator/business-applications").session(operator)).andExpect(status().isOk());
    }

    private MockHttpSession login(MockHttpSession session, String email) throws Exception {
        var result = mvc.perform(post("/api/login").session(session).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(credentials(email)))
                .andExpect(status().isNoContent())
                .andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }

    private static String credentials(String email) {
        return "{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, PASSWORD);
    }

    private void insertMember(UUID id, String email, String ci) {
        database.update("""
                INSERT INTO members (id, email, password_hash, ci_hash, full_name, birth_date, phone_number)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, id, email, passwords.encode(PASSWORD), ci.repeat(64), "Example", LocalDate.of(1990, 1, 1),
                "01000000000");
    }
}
