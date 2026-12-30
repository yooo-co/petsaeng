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
 * <p>키는 {@code GEMINI_API_KEY}(.env.nts.properties 등), 모델은 {@code GEMINI_MODEL}(기본 gemini-3.5-flash-lite).
 * 무료 등급은 사용량 한도가 있고 입력 내용이 Google 서비스 개선에 쓰일 수 있으므로, 질문 창과 개인정보처리방침에 알린다.
 */
@Component
class GeminiClient implements AiClient {

    /** 먼저 묻는 가벼운 모델. 기록에서 날짜와 내용을 찾아 옮기는 일이라 이 모델로 충분하고, 큰 모델은 12초를 넘기곤 한다. */
    static final String DEFAULT_MODEL = "gemini-3.5-flash-lite";
    /** 기본 모델이 붐비거나 늦을 때 넘어갈 큰 모델 */
    static final String FALLBACK_MODEL = "gemini-3.5-flash";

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
    private final String fallbackModel;
    private final RestClient client;
    private final JsonMapper json;

    @Autowired
    GeminiClient(@Value("${GEMINI_API_KEY:}") String key, @Value("${GEMINI_MODEL:" + DEFAULT_MODEL + "}") String model,
            @Value("${GEMINI_FALLBACK_MODEL:" + FALLBACK_MODEL + "}") String fallbackModel, JsonMapper json) {
        this(key, model, fallbackModel, createClient(), json);
    }

    GeminiClient(String key, String model, String fallbackModel, RestClient client, JsonMapper json) {
        this.key = key == null ? "" : key.strip();
        this.model = model == null || model.isBlank() ? DEFAULT_MODEL : model.strip();
        this.fallbackModel = fallbackModel == null ? "" : fallbackModel.strip();
        this.client = client;
        this.json = json;
    }

    @Override
    public Answer answer(String instructions, String context) {
        if (key.isBlank()) {
            throw new AiUnavailableException("AI 기능이 아직 설정되지 않았어요.", false, null);
        }
        Map<String, Object> request = Map.of(
                "systemInstruction", Map.of("parts", List.of(Map.of("text", instructions))),
                "contents", List.of(Map.of("role", "user", "parts", List.of(Map.of("text", context)))),
                "generationConfig", Map.of(
                        "temperature", 0.1,
                        "responseMimeType", "application/json",
                        "responseSchema", ANSWER_SCHEMA));
        // Google 쪽이 붐비거나 답이 늦으면 바로 다른 모델에 묻고, 그것도 안 되면 처음 모델에 한 번 더 묻는다.
        var attempts = new ArrayList<String>(List.of(model, model));
        if (!fallbackModel.isBlank() && !fallbackModel.equals(model)) attempts.add(1, fallbackModel);
        AiUnavailableException last = null;
        for (var index = 0; index < attempts.size(); index++) {
            if (index > 0) pause(index == 1 ? 300 : 700);
            try {
                return read(call(attempts.get(index), request));
            } catch (RestClientResponseException error) {
                // 왜 실패했는지 남긴다(Google 오류 응답에는 키가 들어 있지 않다).
                var body = error.getResponseBodyAsString();
                log.warn("Gemini {} 응답 {}: {}", attempts.get(index), error.getStatusCode().value(),
                        body.length() > 500 ? body.substring(0, 500) : body);
                last = failure(error.getStatusCode(), error);
                if (!busy(error.getStatusCode().value())) throw last;
            } catch (RestClientException error) {
                log.warn("Gemini {}에 연결하지 못했어요: {}", attempts.get(index), error.getMessage());
                last = new AiUnavailableException("AI가 지금 답하지 못했어요. 잠시 후 다시 물어봐 주세요.", false, error);
            }
        }
        throw last;
    }

    private JsonNode call(String model, Map<String, Object> request) {
        return client.post()
                .uri("/v1beta/models/{model}:generateContent", model)
                .header("x-goog-api-key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve()
                .body(JsonNode.class);
    }

    /** 잠깐 뒤 다시 물으면 될 수 있는 실패(서버가 붐빔·일시 오류). 키·요청이 잘못된 4xx는 다시 묻지 않는다. */
    static boolean busy(int status) {
        return status == 500 || status == 502 || status == 503 || status == 504;
    }

    private static void pause(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    /** 응답의 첫 후보 글을 JSON으로 읽는다. 모양이 다르면 답하지 못한 것으로 본다. */
    Answer read(JsonNode response) {
        var text = response == null ? ""
                : response.path("candidates").path(0).path("content").path("parts").path(0).path("text").asString("");
        try {
            var node = json.readTree(text);
            var answer = node.path("answer").asString("").strip();
            if (answer.isEmpty()) throw new AiUnavailableException("AI가 답을 만들지 못했어요. 다시 물어봐 주세요.", false, null);
            var ids = new ArrayList<String>();
            node.path("sourceIds").forEach(id -> ids.add(id.asString("")));
            return new Answer(answer, node.path("found").asBoolean(false), ids);
        } catch (JacksonException error) {
            throw new AiUnavailableException("AI가 답을 만들지 못했어요. 다시 물어봐 주세요.", false, error);
        }
    }

    private static AiUnavailableException failure(HttpStatusCode status, Exception cause) {
        if (status.value() == 429) {
            return new AiUnavailableException("지금 질문이 많아 잠시 쉬고 있어요. 1분쯤 뒤에 다시 물어봐 주세요.", true, cause);
        }
        if (busy(status.value())) {
            return new AiUnavailableException("AI 서버가 지금 붐벼요. 잠시 후 다시 물어봐 주세요.", false, cause);
        }
        return new AiUnavailableException("AI가 지금 답하지 못했어요. 잠시 후 다시 물어봐 주세요.", false, cause);
    }

    private static RestClient createClient() {
        var factory = new JdkClientHttpRequestFactory();
        // 질문한 사람이 화면 앞에서 기다린다. 늦는 모델은 이만큼만 기다리고 다음 모델로 넘어간다.
        factory.setReadTimeout(Duration.ofSeconds(12));
        return RestClient.builder().baseUrl("https://generativelanguage.googleapis.com").requestFactory(factory).build();
    }
}
