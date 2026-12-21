package com.petlifecycle.reservation;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * 업종별 예약 규칙. 업종을 늘릴 때는 여기에 한 줄 더한다.
 *
 * @param endRequired 끝 시각이 꼭 있어야 하는지(호텔: 체크아웃)
 * @param endAllowed 끝 시각을 받을 수 있는지
 * @param label 화면·오류 문구에 쓰는 시작 시각 이름
 * @param serviceChoices 고를 수 있는 예약 종류(병원: 진료·건강검진·예방접종). 비어 있으면 자유롭게 적는다
 */
record ReservationKind(String category, boolean endRequired, boolean endAllowed, String label,
        java.util.List<String> serviceChoices) {

    static final Map<String, ReservationKind> BY_CATEGORY = Map.of(
            "hospital", new ReservationKind("hospital", false, false, "방문 시각",
                    java.util.List.of("진료", "건강검진", "예방접종")),
            "grooming", new ReservationKind("grooming", false, true, "방문 시각", java.util.List.of()),
            "daycare", new ReservationKind("daycare", false, true, "등원 시각", java.util.List.of()),
            "hotel", new ReservationKind("hotel", true, true, "체크인", java.util.List.of()));

    static final Set<String> SOURCES = Set.of("petsaeng", "phone", "naver", "kakao", "walk_in", "other");

    /** 업체 업종 중 예약을 받는 첫 업종. 없으면(용품점·기타) 400 */
    static ReservationKind of(java.util.List<String> categories) {
        return categories.stream().map(BY_CATEGORY::get).filter(java.util.Objects::nonNull).findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "이 업종은 예약을 받지 않아요."));
    }

    /** 시작·끝 시각이 이 업종 규칙에 맞는지 */
    void checkTimes(LocalDateTime startsAt, LocalDateTime endsAt) {
        if (startsAt == null) throw invalid(label + "을 넣어 주세요.");
        if (endsAt == null && endRequired) throw invalid("끝나는 날을 넣어 주세요.");
        if (endsAt != null && !endAllowed) throw invalid("이 업종은 끝나는 시각을 받지 않아요.");
        if (endsAt != null && !endsAt.isAfter(startsAt)) throw invalid("끝나는 시각이 시작보다 늦어야 해요.");
        if (endsAt != null && endsAt.isAfter(startsAt.plusDays(60))) throw invalid("예약 기간은 60일까지예요.");
    }

    /** 예약 종류(서비스). 고를 수 있는 종류가 정해진 업종이면 그중 하나여야 한다. 없으면 null */
    String service(String value) {
        var cleaned = GuardianReservationController.clean(value, 50);
        if (cleaned != null && !serviceChoices.isEmpty() && !serviceChoices.contains(cleaned)) {
            throw invalid("예약 종류를 골라 주세요.");
        }
        return cleaned;
    }

    static ResponseStatusException invalid(String reason) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, reason);
    }
}
