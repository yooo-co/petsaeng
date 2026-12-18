package com.petlifecycle.member;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import tools.jackson.databind.json.JsonMapper;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 공공데이터 목록에 없는 동물병원은 사업자등록증 없이 가입할 수 없고, 올린 파일은 jpg·png·pdf여야 한다.
 * 본인확인·사업자 확인보다 먼저 검사하므로 세션 없이도 확인할 수 있다.
 */
@SpringBootTest
class SignupDocumentTest {

    @Autowired WebApplicationContext context;

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Test
    void unlistedHospitalsMustAttachTheirBusinessRegistration() throws Exception {
        var mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        var request = JSON.writeValueAsString(new SignupController.SignupRequest("clinic@example.test",
                "clinic-password", new SignupController.BusinessApplication("1234567890", "새 동물병원", "김대표",
                        LocalDate.of(2026, 12, 1), "02-123-4567", "서울 강남구 테헤란로 1", List.of("hospital"),
                        null)));

        mvc.perform(post("/api/signup").session(new MockHttpSession()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(request))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("business_document_required"));

        var part = new MockMultipartFile("request", "", MediaType.APPLICATION_JSON_VALUE, request.getBytes());
        var notAnImage = new MockMultipartFile("businessRegistration", "등록증.jpg", "image/jpeg",
                "<script>alert(1)</script>".getBytes());
        mvc.perform(multipart("/api/signup").file(part).file(notAnImage).session(new MockHttpSession()).with(csrf()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("business_document_invalid"));
    }

    @Test
    void businessesCanPickOnlyOneType() throws Exception {
        var mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        var request = JSON.writeValueAsString(new SignupController.SignupRequest("shop@example.test",
                "shop-password", new SignupController.BusinessApplication("1234567891", "펫샵", "김대표",
                        LocalDate.of(2020, 1, 1), "02-123-4567", "서울 강남구 테헤란로 2", List.of("grooming", "shop"),
                        null)));
        mvc.perform(post("/api/signup").session(new MockHttpSession()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(request))
                .andExpect(status().isBadRequest());
    }
}
