package com.petlifecycle.reservation;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import jakarta.annotation.PreDestroy;

/**
 * 예약 소식을 열린 화면에 바로 알린다(SSE, Server-Sent Events).
 * 업체 화면에는 보호자가 예약을 요청·변경·취소한 것을, 보호자 화면에는 업체가 확정·거절·변경·취소한 것을
 * 서버가 먼저 보낸다. 연결은 채널(업체 하나, 회원 한 명)마다 묶는다.
 *
 * <p>연결은 이 서버의 메모리에만 있다. 서버를 여러 대로 늘리면 Redis pub/sub 같은 것으로 서버끼리 전달해야 한다.
 * 화면은 놓친 소식에 대비해 몇 분마다 한 번 다시 불러온다.
 */
@Component
public class ReservationEvents {

    /** 연결 하나가 이만큼 지나면 닫힌다. 브라우저(EventSource)가 알아서 다시 연결한다. */
    static final long TIMEOUT_MILLIS = TimeUnit.MINUTES.toMillis(30);

    /** 채널(business:사업자번호, member:회원id)별 열린 연결 */
    private final Map<String, List<SseEmitter>> byChannel = new ConcurrentHashMap<>();
    // 프록시가 조용한 연결을 끊지 않게, 그리고 끊긴 연결을 치우려고 주기적으로 빈 주석을 보낸다.
    private final ScheduledExecutorService heartbeat = Executors.newSingleThreadScheduledExecutor(runnable -> {
        var thread = new Thread(runnable, "reservation-events-heartbeat");
        thread.setDaemon(true);
        return thread;
    });

    public ReservationEvents() {
        heartbeat.scheduleAtFixedRate(this::ping, 25, 25, TimeUnit.SECONDS);
    }

    /** 업체 화면 하나의 연결 */
    SseEmitter subscribe(String businessNumber) {
        return open(businessChannel(businessNumber));
    }

    /** 보호자 화면 하나의 연결 */
    SseEmitter subscribeMember(UUID memberId) {
        return open(memberChannel(memberId));
    }

    private SseEmitter open(String channel) {
        var emitter = new SseEmitter(TIMEOUT_MILLIS);
        var emitters = byChannel.computeIfAbsent(channel, key -> new CopyOnWriteArrayList<>());
        emitters.add(emitter);
        Runnable remove = () -> emitters.remove(emitter);
        emitter.onCompletion(remove);
        emitter.onTimeout(remove);
        emitter.onError(error -> remove.run());
        // 연결되자마자 하나 보내 두면 브라우저가 연결이 열린 것을 바로 안다.
        send(channel, emitter, SseEmitter.event().name("ready").data("connected"));
        return emitter;
    }

    /**
     * 예약 소식을 그 업체의 열린 화면에 보낸다. 트랜잭션 안이면 커밋된 뒤에 보낸다(화면이 다시 불러올 때 바뀐 값이 보이게).
     *
     * @param type requested(새 요청), rescheduled(보호자가 시각 변경), canceled(보호자 취소), updated(업체가 처리)
     */
    public void publish(String businessNumber, String type) {
        send(List.of(businessChannel(businessNumber)), type);
    }

    /** 보호자(와 함께 돌보는 가족) 화면에 보낸다. type: confirmed, declined, rescheduled, canceled, updated, recorded(방문 기록) */
    public void publishToMembers(java.util.Collection<UUID> memberIds, String type) {
        send(memberIds.stream().filter(java.util.Objects::nonNull).distinct().map(ReservationEvents::memberChannel)
                .toList(), type);
    }

    private void send(List<String> channels, String type) {
        Runnable send = () -> {
            for (var channel : channels) {
                for (var emitter : byChannel.getOrDefault(channel, List.of())) {
                    send(channel, emitter, SseEmitter.event().name("reservation").data(type));
                }
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    send.run();
                }
            });
        } else {
            send.run();
        }
    }

    /** 지금 열린 연결 수(테스트용) */
    int connections(String businessNumber) {
        return byChannel.getOrDefault(businessChannel(businessNumber), List.of()).size();
    }

    int memberConnections(UUID memberId) {
        return byChannel.getOrDefault(memberChannel(memberId), List.of()).size();
    }

    private static String businessChannel(String businessNumber) {
        return "business:" + businessNumber;
    }

    private static String memberChannel(UUID memberId) {
        return "member:" + memberId;
    }

    private void ping() {
        byChannel.forEach((channel, emitters) -> emitters.forEach(
                emitter -> send(channel, emitter, SseEmitter.event().comment("ping"))));
    }

    private void send(String channel, SseEmitter emitter, SseEmitter.SseEventBuilder event) {
        try {
            emitter.send(event);
        } catch (IOException | IllegalStateException closed) {
            // 브라우저가 떠난 연결. 치운다.
            byChannel.getOrDefault(channel, List.of()).remove(emitter);
            emitter.completeWithError(closed);
        }
    }

    @PreDestroy
    void close() {
        heartbeat.shutdownNow();
        byChannel.values().forEach(emitters -> emitters.forEach(SseEmitter::complete));
    }
}
