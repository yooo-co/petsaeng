package com.petlifecycle.reservation;

import java.util.List;

/**
 * 반려동물 종. 종을 늘릴 때는 KNOWN과 프론트의 speciesOptions에 한 줄씩 더한다.
 * 지금 보호자는 강아지만 예약을 요청할 수 있다(GUARDIAN). 업체가 직접 넣는 예약은 모든 종을 넣을 수 있다.
 */
final class PetSpecies {

    /** 고를 수 있는 종. other는 어떤 동물인지 직접 적는다 */
    static final List<String> KNOWN = List.of("dog", "cat", "rabbit", "small", "ferret", "bird", "reptile");
    static final String OTHER = "other";

    /** 보호자가 예약을 요청할 수 있는 종. 다른 종을 열 때 여기에 더한다 */
    static final List<String> GUARDIAN = List.of("dog");

    /** 예약에 남길 종. note는 other일 때만 있다 */
    record Choice(String code, String note) {}

    private PetSpecies() {}

    /**
     * 예약에 넣을 종을 확인한다. 꼭 골라야 하고, 기타면 어떤 동물인지 적어야 한다.
     *
     * @param allowed 고를 수 있는 종. null이면 모든 종과 기타
     */
    static Choice check(String code, String note, List<String> allowed) {
        if (code == null || code.isBlank()) throw ReservationKind.invalid("반려동물 종을 골라 주세요.");
        var known = KNOWN.contains(code) || OTHER.equals(code);
        if (!known || (allowed != null && !allowed.contains(code))) {
            throw ReservationKind.invalid("예약할 수 없는 반려동물 종이에요.");
        }
        if (!OTHER.equals(code)) return new Choice(code, null);
        var cleanNote = GuardianReservationController.clean(note, 30);
        if (cleanNote == null) throw ReservationKind.invalid("어떤 동물인지 적어 주세요.");
        return new Choice(code, cleanNote);
    }
}
