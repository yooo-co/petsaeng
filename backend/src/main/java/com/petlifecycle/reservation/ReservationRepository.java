package com.petlifecycle.reservation;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import org.springframework.web.server.ResponseStatusException;

/** reservations를 읽고 쓴다. 상태 변경은 "지금 상태가 이것일 때만" 바꿔서 두 사람이 동시에 눌러도 한 번만 반영된다. */
@Repository
class ReservationRepository {

    static final ZoneId KOREA = ZoneId.of("Asia/Seoul");

    static final String SELECT = """
            SELECT r.id, r.business_number, b.name AS business_name, b.place_id, r.category, r.source, r.status,
                   r.starts_at, r.ends_at, r.service_name, r.customer_name,
                   COALESCE(guardian.phone_number, r.customer_phone) AS customer_phone, r.pet_id, r.pet_name,
                   r.request_note, r.business_note, r.canceled_by, r.changed_by,
                   r.previous_starts_at, r.previous_ends_at, r.created_at,
                   COALESCE(r.pet_species, linked_pet.species, 'dog') AS pet_species, r.pet_species_note,
                   -- 업체 찾기에 공개된 번호를 먼저 쓰고, 없으면 업체가 등록한 번호를 쓴다.
                   COALESCE((SELECT NULLIF(place.phone, '') FROM places place WHERE place.id = b.place_id),
                       b.contact_phone) AS business_phone, r.shared_items,
                   (SELECT COUNT(*) FROM pet_notebook_entries written
                    WHERE written.reservation_id = r.id AND written.written_by IS NOT NULL) AS visit_records,
                   -- 예약한 보호자가 지금도 그 반려동물을 관리하는지(보호자가 바뀌었으면 방문 기록을 보낼 수 없다)
                   (linked_pet.owner_id = r.guardian_id OR EXISTS (SELECT 1 FROM pet_family_members managing
                       WHERE managing.pet_id = r.pet_id AND managing.member_id = r.guardian_id
                         AND managing.can_manage_pet)) AS guardian_manages
            FROM reservations r JOIN businesses b ON b.business_number = r.business_number
            -- 종을 남기기 전에 들어온 예약은 수첩의 종을, 그것도 없으면 강아지로 본다(그때는 강아지만 받았다).
            LEFT JOIN pets linked_pet ON linked_pet.id = r.pet_id
            -- 펫생 예약은 보호자가 번호를 바꿔도 업체가 지금 번호로 연락하게 회원 번호를 쓴다.
            LEFT JOIN members guardian ON guardian.id = r.guardian_id
            """;

    static final RowMapper<Reservation> ROW = (row, n) -> {
        var petId = row.getObject("pet_id", UUID.class);
        // 수첩에서 지운 반려동물은 보여 줄 정보도 없다.
        var shared = petId == null ? List.<String>of() : PetSharing.parse(row.getString("shared_items"));
        var startsAt = row.getObject("starts_at", LocalDateTime.class);
        var endsAt = row.getObject("ends_at", LocalDateTime.class);
        return new Reservation(row.getObject("id", UUID.class),
                row.getString("business_number"), row.getString("business_name"), row.getObject("place_id", UUID.class),
                row.getString("category"), row.getString("source"), row.getString("status"),
                startsAt, endsAt,
                row.getString("service_name"), row.getString("customer_name"), row.getString("customer_phone"),
                petId, row.getString("pet_name"), row.getString("request_note"),
                row.getString("business_note"), row.getString("canceled_by"), row.getString("changed_by"),
                row.getObject("previous_starts_at", LocalDateTime.class),
                row.getObject("previous_ends_at", LocalDateTime.class),
                row.getObject("created_at", OffsetDateTime.class), row.getString("pet_species"),
                row.getString("pet_species_note"), row.getString("business_phone"),
                shared, PetSharing.level(shared, row.getString("status"), startsAt, endsAt, now()),
                shared.isEmpty() ? null : PetSharing.until(startsAt, endsAt),
                row.getBoolean("guardian_manages") && VisitRecordController.open(row.getString("source"), row.getString("status"), startsAt, petId, now()),
                row.getInt("visit_records"));
    };

    private final JdbcTemplate database;

    ReservationRepository(JdbcTemplate database) {
        this.database = database;
    }

    static LocalDateTime now() {
        return LocalDateTime.now(KOREA);
    }

    record NewReservation(String businessNumber, String category, String source, String status, LocalDateTime startsAt,
            LocalDateTime endsAt, String serviceName, UUID guardianId, UUID petId, String customerName,
            String customerPhone, String petName, String requestNote, PetSpecies.Choice species, String sharedItems) {}

    Reservation insert(NewReservation reservation) {
        var id = UUID.randomUUID();
        var now = Timestamp.from(Instant.now());
        database.update("""
                INSERT INTO reservations (id, business_number, category, source, status, starts_at, ends_at, service_name,
                    guardian_id, pet_id, customer_name, customer_phone, pet_name, request_note, pet_species, pet_species_note,
                    created_at, updated_at, shared_items, shared_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, id, reservation.businessNumber(), reservation.category(), reservation.source(), reservation.status(),
                reservation.startsAt(), reservation.endsAt(), reservation.serviceName(), reservation.guardianId(),
                reservation.petId(), reservation.customerName(), reservation.customerPhone(), reservation.petName(),
                reservation.requestNote(), reservation.species().code(), reservation.species().note(), now, now,
                reservation.sharedItems(), reservation.sharedItems() == null ? null : now);
        return find(id);
    }

    Reservation find(UUID id) {
        return database.query(SELECT + " WHERE r.id = ?", ROW, id).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    /** 내가 신청해 승인받은 업체의 예약. 아니면 404 */
    Reservation ofBusiness(String businessNumber, UUID id, UUID memberId) {
        return query("r.id = ? AND r.business_number = ? AND b.applicant_id = ? AND b.registration_status = 'approved'",
                id, businessNumber, memberId).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    /** 예약한 보호자가 그 반려동물을 지금도 관리하는지(주인이거나 관리 권한이 있는 가족) */
    boolean guardianManagesPet(UUID id) {
        var count = database.queryForObject("""
                SELECT COUNT(*) FROM reservations r JOIN pets p ON p.id = r.pet_id
                LEFT JOIN pet_family_members f ON f.pet_id = p.id AND f.member_id = r.guardian_id
                WHERE r.id = ? AND (p.owner_id = r.guardian_id OR f.can_manage_pet)
                """, Integer.class, id);
        return count != null && count > 0;
    }

    List<Reservation> query(String where, Object... args) {
        return database.query(SELECT + " WHERE " + where, ROW, args);
    }

    /**
     * from 상태일 때만 to로 바꾼다. 이미 다른 상태가 됐으면(다른 사람이 먼저 처리) 409.
     *
     * @param businessNote 업체가 남기는 말. null이면 그대로 둔다
     * @param reschedule 확정하면서 시각을 바꿀 때 새 시작·끝 시각. 바꾸지 않으면 null
     */
    void transition(UUID id, String businessNumber, List<String> from, String to, String businessNote,
            String canceledBy, LocalDateTime[] reschedule) {
        var set = new StringBuilder("status = ?, business_note = COALESCE(?, business_note), canceled_by = ?, updated_at = ?");
        var args = new ArrayList<Object>(List.of(to));
        args.add(businessNote);
        args.add(canceledBy);
        args.add(Timestamp.from(Instant.now()));
        if (reschedule != null) {
            // 바꾸기 전 시각을 남긴다(SET의 오른쪽은 바꾸기 전 값을 읽는다).
            set.append(", previous_starts_at = starts_at, previous_ends_at = ends_at, changed_by = 'business'"
                    + ", starts_at = ?, ends_at = ?");
            args.add(reschedule[0]);
            args.add(reschedule[1]);
        }
        args.add(id);
        args.add(businessNumber);
        args.addAll(from);
        var placeholders = String.join(", ", from.stream().map(status -> "?").toList());
        var changed = database.update("UPDATE reservations SET " + set
                + " WHERE id = ? AND business_number = ? AND status IN (" + placeholders + ")", args.toArray());
        if (changed == 0) {
            var exists = database.queryForObject(
                    "SELECT COUNT(*) FROM reservations WHERE id = ? AND business_number = ?", Integer.class,
                    id, businessNumber);
            throw exists != null && exists > 0
                    ? new ResponseStatusException(HttpStatus.CONFLICT, "이미 처리된 예약이에요. 새로고침해 주세요.")
                    : new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }

    /** 예약 소식을 받을 회원: 예약한 보호자와, 그 반려동물을 함께 돌보는 주인·가족 */
    List<UUID> watchers(UUID reservationId) {
        return database.query("""
                SELECT guardian_id AS member_id FROM reservations WHERE id = ? AND guardian_id IS NOT NULL
                UNION
                SELECT p.owner_id FROM reservations r JOIN pets p ON p.id = r.pet_id WHERE r.id = ?
                UNION
                SELECT f.member_id FROM reservations r JOIN pet_family_members f ON f.pet_id = r.pet_id WHERE r.id = ?
                """, (row, index) -> row.getObject("member_id", UUID.class), reservationId, reservationId, reservationId);
    }
}
