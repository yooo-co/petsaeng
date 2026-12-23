package com.petlifecycle.reservation;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Period;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.web.server.ResponseStatusException;

/**
 * 예약한 업체에 반려동물 정보를 보여 주는 규칙.
 * <ul>
 * <li>보호자가 동의하고 고른 항목만 보여 준다. 고르지 않은 항목은 응답에 담지 않는다.</li>
 * <li>확정 전에는 이름·종·품종·나이만, 확정되면 고른 항목을, 방문하고 7일이 지나면 아무것도 보여 주지 않는다.</li>
 * <li>거절·취소되거나 보호자가 공유를 멈추면 바로 볼 수 없다.</li>
 * <li>공유한 보호자가 그 반려동물을 더는 관리하지 않으면 볼 수 없다.</li>
 * </ul>
 */
@Repository
class PetSharing {

    /**
     * 보여 줄 수 있는 항목. profile(사진·종·품종·성별·생일·중성화), allergy·health·behavior·care_other(특이사항 종류),
     * vaccine(예방접종 기록), medical(진료·투약 기록), daily(미용·기타 기록), registration(등록번호)
     */
    static final List<String> ITEMS = List.of("profile", "allergy", "health", "behavior", "vaccine", "medical", "daily",
            "care_other", "registration");

    static final int DAYS_AFTER_VISIT = 7;
    private static final int MAX_RECORDS = 200;

    private final JdbcTemplate database;

    PetSharing(JdbcTemplate database) {
        this.database = database;
    }

    /** none(볼 수 없음), basic(확정 전: 이름·종·품종·나이), full(고른 항목 모두) */
    static String level(List<String> items, String status, LocalDateTime startsAt, LocalDateTime endsAt, LocalDateTime now) {
        if (items.isEmpty()) return "none";
        if ("requested".equals(status)) return items.contains("profile") && startsAt.isAfter(now) ? "basic" : "none";
        if ("confirmed".equals(status)) return now.toLocalDate().isAfter(until(startsAt, endsAt)) ? "none" : "full";
        return "none";
    }

    /** 볼 수 있는 마지막 날 */
    static LocalDate until(LocalDateTime startsAt, LocalDateTime endsAt) {
        return (endsAt == null ? startsAt : endsAt).toLocalDate().plusDays(DAYS_AFTER_VISIT);
    }

    /** 정보를 새로 보여 줄 수 있는 예약인지: 답을 기다리거나, 확정돼 아직 볼 수 있는 기간인 것 */
    static boolean open(Reservation reservation) {
        var now = ReservationRepository.now();
        return "requested".equals(reservation.status()) && reservation.startsAt().isAfter(now)
                || "confirmed".equals(reservation.status())
                        && !now.toLocalDate().isAfter(until(reservation.startsAt(), reservation.endsAt()));
    }

    static List<String> parse(String stored) {
        return stored == null || stored.isBlank() ? List.of() : Arrays.asList(stored.split(","));
    }

    /** 항목을 정해진 순서로 이어 저장할 글로 바꾼다. 모르는 항목이 있으면 400 */
    static String join(List<String> items) {
        if (!ITEMS.containsAll(items)) throw ReservationKind.invalid("보여 줄 정보를 다시 골라 주세요.");
        return String.join(",", ITEMS.stream().filter(items::contains).toList());
    }

    /**
     * 보호자가 고른 항목을 저장할 글로 바꾼다. 고른 것이 없으면 null.
     * 읽기만 할 수 있는 가족은 주인 대신 정보를 넘길 수 없어서, 관리할 수 있는 반려동물인지 확인한다(아니면 403).
     */
    String check(List<String> items, UUID petId, UUID guardianId) {
        if (items == null || items.isEmpty()) return null;
        var joined = join(items);
        if (petId == null) throw ReservationKind.invalid("보여 줄 정보를 다시 골라 주세요.");
        var manages = database.queryForObject("""
                SELECT COUNT(*) FROM pets p
                LEFT JOIN pet_family_members f ON f.pet_id = p.id AND f.member_id = ?
                WHERE p.id = ? AND (p.owner_id = ? OR f.can_manage_pet)
                """, Integer.class, guardianId, petId, guardianId);
        if (manages == null || manages == 0) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "이 반려동물을 관리할 수 있는 가족만 정보를 보여 줄 수 있어요.");
        }
        return joined;
    }

    record Note(String category, String content) {}

    record Entry(String category, String title, String notes, LocalDate date) {}

    /**
     * 업체에 보이는 반려동물 정보. 보호자가 고르지 않았거나 아직 볼 수 없는 값은 null이나 빈 목록이다.
     *
     * @param level basic 또는 full
     * @param items 보호자가 고른 항목. basic이면 확정된 뒤에 보일 항목이다
     * @param until 볼 수 있는 마지막 날. basic이면 null
     */
    record PetInfo(String level, List<String> items, LocalDate until, String name, String species, String breed,
            Integer ageMonths, LocalDate birthDate, String sex, Boolean neutered, boolean photo, String registrationNumber,
            List<Note> careNotes, List<Entry> records) {}

    /** 이 업체의 예약일 때만 부른다. 볼 수 없는 때면 404 */
    PetInfo read(Reservation reservation) {
        var level = reservation.petInfo();
        var pet = visiblePet(reservation);
        var full = "full".equals(level);
        var items = reservation.sharedItems();
        var profile = items.contains("profile");
        return database.query("""
                SELECT name, species, breed, birth_date, sex, neutered, registration_number, photo_data IS NOT NULL AS has_photo
                FROM pets WHERE id = ?
                """, (row, n) -> {
            var birth = profile ? row.getObject("birth_date", LocalDate.class) : null;
            var today = ReservationRepository.now().toLocalDate();
            return new PetInfo(level, items, full ? reservation.petInfoUntil() : null, row.getString("name"),
                    row.getString("species"), profile ? row.getString("breed") : null,
                    birth == null ? null : (int) Period.between(birth, today).toTotalMonths(),
                    full ? birth : null, full && profile ? row.getString("sex") : null,
                    full && profile ? row.getObject("neutered", Boolean.class) : null,
                    full && profile && row.getBoolean("has_photo"),
                    full && items.contains("registration") ? row.getString("registration_number") : null,
                    full ? notes(pet, items) : List.of(), full ? records(pet, items) : List.of());
        }, pet).stream().findFirst().orElseThrow(PetSharing::hidden);
    }

    record Photo(byte[] data, String contentType) {}

    Photo photo(Reservation reservation) {
        var pet = visiblePet(reservation);
        if (!"full".equals(reservation.petInfo()) || !reservation.sharedItems().contains("profile")) throw hidden();
        return database.query("SELECT photo_data, photo_content_type FROM pets WHERE id = ? AND photo_data IS NOT NULL",
                (row, n) -> new Photo(row.getBytes("photo_data"), row.getString("photo_content_type")), pet)
                .stream().findFirst().orElseThrow(PetSharing::hidden);
    }

    /** 지금 볼 수 있는 반려동물의 id. 공유한 보호자가 여전히 관리하는지도 볼 때마다 확인한다. */
    private UUID visiblePet(Reservation reservation) {
        if ("none".equals(reservation.petInfo()) || reservation.petId() == null) throw hidden();
        return database.query("""
                SELECT p.id FROM reservations r JOIN pets p ON p.id = r.pet_id
                LEFT JOIN pet_family_members f ON f.pet_id = p.id AND f.member_id = r.guardian_id
                WHERE r.id = ? AND (p.owner_id = r.guardian_id OR f.can_manage_pet)
                """, (row, n) -> row.getObject("id", UUID.class), reservation.id())
                .stream().findFirst().orElseThrow(PetSharing::hidden);
    }

    private List<Note> notes(UUID pet, List<String> items) {
        var categories = new ArrayList<String>();
        for (var category : List.of("allergy", "health", "behavior")) if (items.contains(category)) categories.add(category);
        if (items.contains("care_other")) categories.add("other");
        if (categories.isEmpty()) return List.of();
        return database.query("SELECT category, content FROM pet_care_notes WHERE pet_id = ? AND category IN ("
                + marks(categories) + ") ORDER BY CASE category WHEN 'allergy' THEN 1 WHEN 'health' THEN 2"
                + " WHEN 'behavior' THEN 3 ELSE 4 END, created_at, id",
                (row, n) -> new Note(row.getString("category"), row.getString("content")), args(pet, categories));
    }

    /** 지난 기록만. 앞으로의 일정은 보여 주지 않는다. */
    private List<Entry> records(UUID pet, List<String> items) {
        var categories = new ArrayList<String>();
        if (items.contains("vaccine")) categories.add("vaccine");
        if (items.contains("medical")) categories.addAll(List.of("medical", "medication"));
        if (items.contains("daily")) categories.addAll(List.of("grooming", "other"));
        if (categories.isEmpty()) return List.of();
        return database.query("SELECT category, title, notes, entry_date FROM pet_notebook_entries"
                + " WHERE pet_id = ? AND kind = 'record' AND category IN (" + marks(categories) + ")"
                + " ORDER BY entry_date DESC, id LIMIT " + MAX_RECORDS,
                (row, n) -> new Entry(row.getString("category"), row.getString("title"), row.getString("notes"),
                        row.getObject("entry_date", LocalDate.class)), args(pet, categories));
    }

    private static String marks(List<String> values) {
        return String.join(", ", values.stream().map(value -> "?").toList());
    }

    private static Object[] args(UUID pet, List<String> categories) {
        var args = new ArrayList<Object>(List.of(pet));
        args.addAll(categories);
        return args.toArray();
    }

    private static ResponseStatusException hidden() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "지금은 볼 수 없는 정보예요.");
    }
}
