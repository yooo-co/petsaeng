package com.petlifecycle.ai;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Google Gemini API(generateContent) 구현. 답은 JSON 스키마로 받아(answer, found, sourceIds) 그대로 읽는다.
 *
 * <p>키는 {@code GEMINI_API_KEY}(.env.nts.properties 등), 모델은 {@code GEMINI_MODEL}(기본 gemini-3.5-flash).
 * 무료 등급은 사용량 한도가 있고 입력 내용이 Google 서비스 개선에 쓰일 수 있으므로, 데모에는 가상 기록만 쓴다.
 */
@Component
class GeminiClient implements AiClient {

    static final String DEFAULT_MODEL = "gemini-3.5-flash";

    /** 모델이 돌려줄 답의 모양 */
    private static final Map<String, Object> ANSWER_SCHEMA = Map.of(
            "type", "OBJECT",
            "properties", Map.of(
                    "answer", Map.of("type", "STRING"),
                    "found", Map.of("type", "BOOLEAN"),
                    "sourceIds", Map.of("type", "ARRAY", "items", Map.of("type", "STRING"))),
            "required", List.of("answer", "found", "sourceIds"));

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(GeminiClient.class);

    private final String key;
    private final String model;
    private final RestClient client;
    private final JsonMapper json;

    @Autowired
    GeminiClient(@Value("${GEMINI_API_KEY:}") String key, @Value("${GEMINI_MODEL:" + DEFAULT_MODEL + "}") String model,
            JsonMapper json) {
        this(key, model, createClient(), json);
    }

    GeminiClient(String key, String model, RestClient client, JsonMapper json) {
        this.key = key == null ? "" : key.strip();
        this.model = model == null || model.isBlank() ? DEFAULT_MODEL : model.strip();
        this.client = client;
        this.json = json;
    }

    @Override
    public Answer answer(String instructions, String context) {
        if (key.isBlank()) {
            throw new AiUnavailableException("AI 기능이 아직 설정되지 않았어요.", false, null);
        }
        var request = Map.of(
                "systemInstruction", Map.of("parts", List.of(Map.of("text", instructions))),
                "contents", List.of(Map.of("role", "user", "parts", List.of(Map.of("text", context)))),
                "generationConfig", Map.of(
                        "temperature", 0.1,
                        "responseMimeType", "application/json",
                        "responseSchema", ANSWER_SCHEMA));
        JsonNode response;
        try {
            response = client.post()
                    .uri("/v1beta/models/{model}:generateContent", model)
                    .header("x-goog-api-key", key)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .body(JsonNode.class);
        } catch (RestClientResponseException error) {
            // 왜 실패했는지 남긴다(Google 오류 응답에는 키가 들어 있지 않다).
            var body = error.getResponseBodyAsString();
            log.warn("Gemini {} 응답 {}: {}", model, error.getStatusCode().value(),
                    body.length() > 500 ? body.substring(0, 500) : body);
            throw failure(error.getStatusCode(), error);
        } catch (RestClientException error) {
            log.warn("Gemini {}에 연결하지 못했어요: {}", model, error.getMessage());
            throw new AiUnavailableException("AI가 지금 답하지 못했어요. 잠시 후 다시 물어봐 주세요.", false, error);
        }
        return read(response);
    }

    /** 응답의 첫 후보 글을 JSON으로 읽는다. 모양이 다르면 답하지 못한 것으로 본다. */
    Answer read(JsonNode response) {
        var text = response == null ? ""
                : response.path("candidates").path(0).path("content").path("parts").path(0).path("text").asText("");
        try {
            var node = json.readTree(text);
            var answer = node.path("answer").asText("").strip();
            if (answer.isEmpty()) throw new AiUnavailableException("AI가 답을 만들지 못했어요. 다시 물어봐 주세요.", false, null);
            var ids = new ArrayList<String>();
            node.path("sourceIds").forEach(id -> ids.add(id.asText("")));
            return new Answer(answer, node.path("found").asBoolean(false), ids);
        } catch (JacksonException error) {
            throw new AiUnavailableException("AI가 답을 만들지 못했어요. 다시 물어봐 주세요.", false, error);
        }
    }

    private static AiUnavailableException failure(HttpStatusCode status, Exception cause) {
        if (status.value() == 429) {
            return new AiUnavailableException("지금 질문이 많아 잠시 쉬고 있어요. 1분쯤 뒤에 다시 물어봐 주세요.", true, cause);
        }
        return new AiUnavailableException("AI가 지금 답하지 못했어요. 잠시 후 다시 물어봐 주세요.", false, cause);
    }

    private static RestClient createClient() {
        var factory = new JdkClientHttpRequestFactory();
        factory.setReadTimeout(Duration.ofSeconds(30));
        return RestClient.builder().baseUrl("https://generativelanguage.googleapis.com").requestFactory(factory).build();
    }
}
