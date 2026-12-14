package com.petlifecycle.identity;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class AnimalRegistryClientTest {
    @Test
    void sendsBothOwnerIdentifiersAndReturnsOfficialAnimalFields() {
        var number = "410000000000003";
        var builder = RestClient.builder().baseUrl("https://apis.data.go.kr");
        var server = MockRestServiceServer.bindTo(builder).build();
        server.expect(queryParam("dog_reg_no", number))
                .andExpect(queryParam("owner_nm", UriUtils.encode("테스트", StandardCharsets.UTF_8)))
                .andExpect(queryParam("owner_birth", "900101"))
                .andRespond(withSuccess(response(number, ""), MediaType.APPLICATION_JSON));
        server.expect(queryParam("dog_reg_no", number))
                .andRespond(withSuccess(response(number, ", \"owner_nm\": \"다른 보호자\""), MediaType.APPLICATION_JSON));
        server.expect(queryParam("dog_reg_no", number))
                .andRespond(withSuccess("""
                        {"response":{"header":{"resultCode":"00"},"body":{}}}
                        """, MediaType.APPLICATION_JSON));
        var registry = new AnimalRegistryClient("test-key", builder.build());
        var ownerBirth = LocalDate.of(1990, 1, 1);
        assertEquals(new AnimalRegistryClient.RegistryAnimal(
                "테스트 동물", LocalDate.of(2016, 5, 24), "male", null, "시츄", false),
                registry.lookup(number, "테스트", ownerBirth));
        assertNull(registry.lookup(number, "테스트", ownerBirth));
        assertNull(registry.lookup(number, "테스트", ownerBirth));
        server.verify();
    }

    private static String response(String number, String ownerField) {
        return """
                {"response":{"header":{"resultCode":"00"},"body":{"item":{"dogRegNo":"%s",
                "dogNm":"테스트 동물","birthDt":"2016-05-24","sexNm":"수컷","kindNm":"시츄","neuterYn":"미중성"%s}}}}
                """.formatted(number, ownerField);
    }
}
