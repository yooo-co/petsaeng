package com.petlifecycle.ai;

import java.util.List;

/**
 * 생성형 AI 호출. 회사(Gemini, GPT, Claude 등)마다 구현을 하나씩 두고, 나머지 코드는 이 인터페이스만 쓴다.
 * 지금은 {@link GeminiClient}가 구현한다.
 */
public interface AiClient {

    /**
     * 주어진 자료(sources)만 보고 질문에 답한다.
     *
     * @param instructions 답하는 규칙(시스템 지시)
     * @param context 자료 목록과 질문을 담은 본문
     * @return 답과 근거로 쓴 자료 id. 모델이 무엇을 돌려주든 근거 id는 호출한 쪽이 다시 확인해야 한다
     * @throws AiUnavailableException 설정이 없거나, 한도를 넘었거나, 모델이 답하지 못했을 때
     */
    Answer answer(String instructions, String context);

    /**
     * @param found 자료에서 답을 찾았는지. 못 찾았으면 answer는 그렇다는 안내다
     */
    record Answer(String answer, boolean found, List<String> sourceIds) {}
}
