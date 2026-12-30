package com.petlifecycle.common;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 회원마다 최근 일정 시간 동안 할 수 있는 횟수를 제한한다. 서버 메모리에만 세므로 서버가 다시 켜지면 처음부터 센다. */
public final class RateLimit {

    private final int max;
    private final Duration window;
    private final Map<UUID, Deque<Instant>> used = new ConcurrentHashMap<>();

    public RateLimit(int max, Duration window) {
        this.max = max;
        this.window = window;
    }

    /** 한 번 쓴다. 이미 다 썼으면 세지 않고 false */
    public boolean tryUse(UUID member) {
        var now = Instant.now();
        var times = used.computeIfAbsent(member, key -> new ArrayDeque<>());
        synchronized (times) {
            while (!times.isEmpty() && times.peekFirst().isBefore(now.minus(window))) times.pollFirst();
            if (times.size() >= max) return false;
            times.addLast(now);
            return true;
        }
    }
}
