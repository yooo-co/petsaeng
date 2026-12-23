package com.petlifecycle.reservation;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * 예약 한 건.
 *
 * @param placeId 업체 찾기의 업체(병원). 없으면 null
 * @param source petsaeng(보호자가 펫생으로 요청) 또는 업체가 직접 추가한 경로(phone, naver, kakao, walk_in, other)
 * @param status requested, confirmed, declined, canceled
 * @param startsAt 한국 시간. 병원은 방문 시각, 호텔은 체크인
 * @param endsAt 호텔 체크아웃 등. 없으면 null
 * @param canceledBy guardian 또는 business. 취소되지 않았으면 null
 * @param changedBy 마지막으로 시각을 바꾼 쪽(guardian, business). 바꾼 적 없으면 null
 * @param previousStartsAt 마지막으로 바꾸기 전 시작 시각
 * @param petSpecies 반려동물 종(dog, cat, rabbit, small, ferret, bird, reptile, other)
 * @param petSpeciesNote 종이 other일 때 적은 이름(예: 고슴도치)
 */
record Reservation(UUID id, String businessNumber, String businessName, UUID placeId, String category,
        String source, String status, LocalDateTime startsAt, LocalDateTime endsAt, String serviceName,
        String customerName, String customerPhone, UUID petId, String petName, String requestNote,
        String businessNote, String canceledBy, String changedBy, LocalDateTime previousStartsAt,
        LocalDateTime previousEndsAt, OffsetDateTime createdAt, String petSpecies, String petSpeciesNote,
        String businessPhone) {}
