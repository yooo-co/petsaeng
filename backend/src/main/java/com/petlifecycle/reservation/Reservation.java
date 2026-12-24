package com.petlifecycle.reservation;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.List;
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
 * @param sharedItems 보호자가 업체에 보여 주기로 한 반려동물 정보(PetSharing.ITEMS). 없으면 빈 목록
 * @param petInfo 업체가 지금 볼 수 있는지: none, waiting(확정되면 보임), full
 * @param petInfoUntil 확정되면 볼 수 있는 마지막 날. 공유하지 않으면 null
 * @param canRecord 업체가 지금 방문 기록을 보내거나 고칠 수 있는지
 * @param visitRecords 업체가 이 예약에 보낸 방문 기록 수(보호자가 지운 것은 뺀다)
 */
record Reservation(UUID id, String businessNumber, String businessName, UUID placeId, String category,
        String source, String status, LocalDateTime startsAt, LocalDateTime endsAt, String serviceName,
        String customerName, String customerPhone, UUID petId, String petName, String requestNote,
        String businessNote, String canceledBy, String changedBy, LocalDateTime previousStartsAt,
        LocalDateTime previousEndsAt, OffsetDateTime createdAt, String petSpecies, String petSpeciesNote,
        String businessPhone, List<String> sharedItems, String petInfo, LocalDate petInfoUntil,
        boolean canRecord, int visitRecords) {}
