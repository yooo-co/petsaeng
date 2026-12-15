package com.petlifecycle.operator;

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

import com.petlifecycle.security.OperatorPermission;
import com.petlifecycle.security.TestOperators;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 최고 관리자가 운영자를 만들고, 새 운영자는 임시 비밀번호를 바꿔야 메뉴를 쓸 수 있으며,
 * 권한 변경과 계정 끄기는 이미 로그인한 세션에도 바로 반영된다.
 */
@SpringBootTest
@Transactional
class OperatorAccountsTest {

    private static final String ADMIN_PASSWORD = "admin-password-1";
    private static final String TEMPORARY = "temporary-pass-9";
    private static final String CHOSEN = "my-own-secret-7";

    @Autowired WebApplicationContext context;
    @Autowired JdbcTemplate database;
    @Autowired PasswordEncoder passwords;

    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        TestOperators.create(database, passwords, "boss", ADMIN_PASSWORD, true, false);
    }

    @Test
    void superAdminCreatesAnOperatorWhoMustChangeTheTemporaryPassword() throws Exception {
        var admin = login("boss", ADMIN_PASSWORD);
        mvc.perform(get("/api/operator/me").session(admin))
                .andExpect(jsonPath("$.superAdmin").value(true))
                .andExpect(jsonPath("$.permissions.length()").value(3));

        var created = mvc.perform(post("/api/operator/accounts").session(admin).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"loginId":"Kim.Staff","name":"김운영","permissions":["place_info"],
                                 "profile":{"email":" Kim@PetSaeng.test ","phone":"010-1234-5678",
                                            "department":"운영팀","jobGrade":"대리","jobTitle":" "},
                                 "temporaryPassword":"%s"}
                                """.formatted(TEMPORARY)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.loginId").value("kim.staff"))
                .andExpect(jsonPath("$.profile.email").value("kim@petsaeng.test"))
                .andExpect(jsonPath("$.profile.phone").value("01012345678"))
                .andExpect(jsonPath("$.profile.department").value("운영팀"))
                .andExpect(jsonPath("$.profile.jobTitle").isEmpty())
                .andExpect(jsonPath("$.mustChangePassword").value(true))
                .andReturn().getResponse().getContentAsString();
        String staffId = JsonPath.read(created, "$.id");

        mvc.perform(post("/api/operator/accounts").session(admin).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"loginId":"kim.staff","name":"중복","permissions":[],"temporaryPassword":"%s"}
                                """.formatted(TEMPORARY)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("이미 쓰고 있거나 삭제된 계정의 아이디예요."));
        mvc.perform(post("/api/operator/accounts").session(admin).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"loginId":"short","name":"짧은 비번","permissions":[],"temporaryPassword":"0000"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("비밀번호는 10자 이상 128자 이하로 넣어 주세요."));
        mvc.perform(post("/api/operator/accounts").session(admin).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"loginId":"phone.check","name":"번호","permissions":[],
                                 "profile":{"phone":"02-123-4567"},"temporaryPassword":"%s"}
                                """.formatted(TEMPORARY)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("휴대폰 번호를 확인해 주세요."));

        var staff = login("kim.staff", TEMPORARY);
        mvc.perform(get("/api/operator/me").session(staff))
                .andExpect(jsonPath("$.mustChangePassword").value(true))
                .andExpect(jsonPath("$.permissions.length()").value(0));
        mvc.perform(get("/api/operator/places").session(staff)).andExpect(status().isForbidden());

        mvc.perform(post("/api/operator/password").session(staff).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"wrong\",\"newPassword\":\"%s\"}".formatted(CHOSEN)))
                .andExpect(status().isBadRequest());
        var changed = mvc.perform(post("/api/operator/password").session(staff).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"%s\",\"newPassword\":\"%s\"}".formatted(TEMPORARY, CHOSEN)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mustChangePassword").value(false))
                .andReturn();
        staff = (MockHttpSession) changed.getRequest().getSession(false);
        mvc.perform(get("/api/operator/places").session(staff)).andExpect(status().isOk());
        mvc.perform(get("/api/operator/business-applications").session(staff)).andExpect(status().isForbidden());
        mvc.perform(get("/api/operator/accounts").session(staff)).andExpect(status().isForbidden());

        // 권한을 바꾸면 다시 로그인하지 않아도 바로 반영된다.
        mvc.perform(patch("/api/operator/accounts/" + staffId).session(admin).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"김운영\",\"permissions\":[\"business_review\"],\"active\":true}"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/operator/business-applications").session(staff)).andExpect(status().isOk());
        mvc.perform(get("/api/operator/places").session(staff)).andExpect(status().isForbidden());

        // 계정을 끄면 로그인해 있던 세션도 끝난다.
        mvc.perform(patch("/api/operator/accounts/" + staffId).session(admin).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"김운영\",\"permissions\":[\"business_review\"],\"active\":false}"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/operator/me").session(staff)).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/operator/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"loginId\":\"kim.staff\",\"password\":\"%s\"}".formatted(CHOSEN)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void superAdminAccountIsProtected() throws Exception {
        var admin = login("boss", ADMIN_PASSWORD);
        var list = mvc.perform(get("/api/operator/accounts").session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].superAdmin").value(true))
                .andReturn().getResponse().getContentAsString();
        String adminId = JsonPath.read(list, "$[0].id");
        mvc.perform(patch("/api/operator/accounts/" + adminId).session(admin).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"끄기\",\"permissions\":[],\"active\":false}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("최고 관리자 계정은 끌 수 없어요."));
        mvc.perform(patch("/api/operator/accounts/" + adminId).session(admin).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"대표 관리자\",\"profile\":{\"department\":\"경영지원\"},\"permissions\":[],\"active\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("대표 관리자"))
                .andExpect(jsonPath("$.profile.department").value("경영지원"))
                .andExpect(jsonPath("$.permissions.length()").value(0));
        mvc.perform(get("/api/operator/me").session(admin)).andExpect(jsonPath("$.permissions.length()").value(3));
        mvc.perform(post("/api/operator/accounts/" + adminId + "/password-reset").session(admin).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"temporaryPassword\":\"%s\"}".formatted(TEMPORARY)))
                .andExpect(status().isForbidden());
    }

    @Test
    void operatorAdminsManageOnlyRegularOperatorsAndOnlyWithTheirOwnPermissions() throws Exception {
        TestOperators.create(database, passwords, "lead", ADMIN_PASSWORD, false, false,
                OperatorPermission.OPERATOR_ADMIN, OperatorPermission.PLACE_INFO);
        var peer = TestOperators.create(database, passwords, "lead2", ADMIN_PASSWORD, false, false,
                OperatorPermission.OPERATOR_ADMIN);
        var staff = TestOperators.create(database, passwords, "staff", ADMIN_PASSWORD, false, false,
                OperatorPermission.BUSINESS_REVIEW);
        var bossId = database.queryForObject("SELECT id FROM operators WHERE login_id = 'boss'", String.class);
        var lead = login("lead", ADMIN_PASSWORD);

        // 보는 사람 기준 허용 범위
        mvc.perform(get("/api/operator/accounts").session(lead))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.loginId == 'boss')].access.editProfile").value(false))
                .andExpect(jsonPath("$[?(@.loginId == 'lead2')].access.editProfile").value(true))
                .andExpect(jsonPath("$[?(@.loginId == 'lead2')].access.changeAccess").value(false))
                .andExpect(jsonPath("$[?(@.loginId == 'lead')].access.delete").value(false))
                .andExpect(jsonPath("$[?(@.loginId == 'staff')].access.delete").value(true));

        // 만들기: 내가 가진 권한만, 운영자 관리 권한은 못 준다
        mvc.perform(post("/api/operator/accounts").session(lead).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(newAccount("new1", "business_review")))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/operator/accounts").session(lead).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(newAccount("new2", "operator_admin")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("운영자 관리 권한은 최고 관리자만 주거나 뺄 수 있어요."));
        mvc.perform(post("/api/operator/accounts").session(lead).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(newAccount("new3", "place_info")))
                .andExpect(status().isCreated());

        // 최고 관리자는 못 고친다. 같은 관리 권한끼리는 정보만.
        mvc.perform(patch("/api/operator/accounts/" + bossId).session(lead).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(change("이름", "", true)))
                .andExpect(status().isForbidden());
        mvc.perform(patch("/api/operator/accounts/" + peer.id()).session(lead).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(change("바뀐 이름", "\"operator_admin\"", true)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("바뀐 이름"));
        mvc.perform(patch("/api/operator/accounts/" + peer.id()).session(lead).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(change("바뀐 이름", "\"operator_admin\"", false)))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/operator/accounts/" + peer.id() + "/password-reset").session(lead).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"temporaryPassword\":\"%s\"}".formatted(TEMPORARY)))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/operator/accounts/" + peer.id()).session(lead).with(csrf()))
                .andExpect(status().isForbidden());

        // 일반 운영자: 내가 못 주는 권한(업체 등록 심사)은 그대로 두고 내 권한만 더할 수 있다
        mvc.perform(patch("/api/operator/accounts/" + staff.id()).session(lead).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(change("스태프", "\"business_review\",\"place_info\"", true)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.permissions.length()").value(2));
        mvc.perform(patch("/api/operator/accounts/" + staff.id()).session(lead).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(change("스태프", "\"place_info\"", true)))
                .andExpect(status().isForbidden());

        // 삭제하면 목록에서 빠지고 로그인할 수 없다
        var staffSession = login("staff", ADMIN_PASSWORD);
        mvc.perform(delete("/api/operator/accounts/" + staff.id()).session(lead).with(csrf()))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/operator/accounts").session(lead))
                .andExpect(jsonPath("$[?(@.loginId == 'staff')]").isEmpty());
        mvc.perform(get("/api/operator/me").session(staffSession)).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/operator/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"loginId\":\"staff\",\"password\":\"%s\"}".formatted(ADMIN_PASSWORD)))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/operator/accounts").session(lead).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(newAccount("staff", "place_info")))
                .andExpect(status().isConflict());
    }

    private static String newAccount(String loginId, String permission) {
        return """
                {"loginId":"%s","name":"새 운영자","permissions":["%s"],"temporaryPassword":"%s"}
                """.formatted(loginId, permission, TEMPORARY);
    }

    private static String change(String name, String permissions, boolean active) {
        return "{\"name\":\"%s\",\"permissions\":[%s],\"active\":%s}".formatted(name, permissions, active);
    }

    private MockHttpSession login(String loginId, String password) throws Exception {
        var result = mvc.perform(post("/api/operator/login").session(new MockHttpSession()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"loginId\":\"%s\",\"password\":\"%s\"}".formatted(loginId, password)))
                .andExpect(status().isOk())
                .andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }
}
