package com.petlifecycle.security;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 로컬 개발용 운영자 계정: 아이디로 로그인하고 운영자 화면을 쓸 수 있다. */
@SpringBootTest(properties = {"DEV_OPERATOR_LOGIN=Admin", "DEV_OPERATOR_PASSWORD=local-test-password"})
class DevOperatorAccountTest {

    @Autowired WebApplicationContext context;

    @Test
    void signsInWithTheLoginNameAndActsAsOperator() throws Exception {
        var mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        var session = new MockHttpSession();
        mvc.perform(post("/api/login").session(session).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"admin\",\"password\":\"wrong-password\"}"))
                .andExpect(status().isUnauthorized());
        var result = mvc.perform(post("/api/login").session(session).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"admin\",\"password\":\"local-test-password\"}"))
                .andExpect(status().isNoContent()).andReturn();
        var signedIn = (MockHttpSession) result.getRequest().getSession(false);
        mvc.perform(get("/api/operator/places").param("withInfo", "true").session(signedIn))
                .andExpect(status().isOk());
    }

    @Test
    void isOffWithoutSettings() {
        var account = new DevOperatorAccount(null, null, "", "");
        org.junit.jupiter.api.Assertions.assertFalse(account.enabled());
    }
}
