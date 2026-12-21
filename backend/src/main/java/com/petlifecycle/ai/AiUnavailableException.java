package com.petlifecycle.ai;

/** AI를 지금 쓸 수 없을 때. 화면에 보일 문구를 담는다. */
public class AiUnavailableException extends RuntimeException {

    /** 무료 등급 한도를 넘은 경우 true. 화면이 '잠시 후 다시'를 안내한다 */
    private final boolean rateLimited;

    public AiUnavailableException(String message, boolean rateLimited, Throwable cause) {
        super(message, cause);
        this.rateLimited = rateLimited;
    }

    public boolean rateLimited() {
        return rateLimited;
    }
}
