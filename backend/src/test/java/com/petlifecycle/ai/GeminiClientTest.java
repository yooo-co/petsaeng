package com.petlifecycle.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.json.JsonMapper;

class GeminiClientTest {
    private final JsonMapper json = JsonMapper.builder().build();
    private final GeminiClient client = new GeminiClient("test-key", "", "", null, json);

    @Test
    void readsTheStructuredAnswer() {
        var response = json.readTree("""
                {"candidates":[{"content":{"parts":[{"text":
                "{\\"answer\\":\\"11월 3일에 맞았어요.\\",\\"found\\":true,\\"sourceIds\\":[\\"e-1\\",\\"e-2\\"]}"}]}}]}
                """);
        var answer = client.read(response);
        assertEquals("11월 3일에 맞았어요.", answer.answer());
        assertTrue(answer.found());
        assertEquals(List.of("e-1", "e-2"), answer.sourceIds());
    }

    @Test
    void treatsBrokenRepliesAsUnavailable() {
        assertThrows(AiUnavailableException.class, () -> client.read(json.readTree("{\"candidates\":[]}")));
        assertThrows(AiUnavailableException.class, () -> client.read(json.readTree("""
                {"candidates":[{"content":{"parts":[{"text":"not json"}]}}]}
                """)));
    }

    @Test
    void retriesOnlyWhenGoogleIsBusy() {
        assertTrue(GeminiClient.busy(503), "붐빔은 다시 묻는다");
        assertTrue(GeminiClient.busy(500));
        assertFalse(GeminiClient.busy(400), "요청이 잘못되면 다시 묻지 않는다");
        assertFalse(GeminiClient.busy(403), "키가 막혔으면 다시 묻지 않는다");
        assertFalse(GeminiClient.busy(429), "한도 초과는 따로 안내한다");
    }

    @Test
    void refusesWithoutAKey() {
        var unset = new GeminiClient(" ", null, null, null, json);
        assertThrows(AiUnavailableException.class, () -> unset.answer("rules", "context"));
    }
}
