package com.petlifecycle.place;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.petlifecycle.security.MemberPrincipal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 업체가 자기 병원 운영 정보를 직접 고치고, 운영자가 펫생 등록 병원을 공공데이터 병원으로 합친다. */
@SpringBootTest
@Transactional
class BusinessPlaceControllerTest {

    @Autowired JdbcTemplate database;
    @Autowired BusinessPlaceController business;
    @Autowired OperatorPlaceController operator;
    @Autowired PlaceInfoRepository infos;

    @Test
    void ownerEditsTheirHospitalAndItShowsAsBusinessInput() {
        var owner = member("owner@example.test");
        var placeId = PetsaengPlaces.create(database, "0000000301", "새 동물병원", "서울특별시 강남구 학동로 3",
                "02-111-1111", 37.5, 127.0);
        business("0000000301", owner, placeId, "approved");

        var saved = business.saveInfo("0000000301", new PlaceInfoInput(false, true, true, " 야간 응급 가능 ",
                List.of(new PlaceInfo.Hours(1, LocalTime.of(9, 0), LocalTime.of(22, 0), null, null)),
                LocalDate.of(2020, 1, 1)), principal(owner));

        assertTrue(saved.partner());
        assertEquals("business", saved.info().source());
        assertEquals(infos.today(), saved.info().verifiedOn());
        assertEquals("야간 응급 가능", saved.info().note());
        assertEquals(owner, database.queryForObject(
                "SELECT updated_by_member FROM place_details WHERE place_id = ?", UUID.class, placeId));

        var closed = business.saveInfo("0000000301", new PlaceInfoInput(false, false, false, null,
                List.of(new PlaceInfo.Hours(1, LocalTime.of(9, 0), LocalTime.of(18, 0), null, null)),
                LocalDate.of(2020, 1, 1), "closed", null, null), principal(owner));
        assertEquals("closed", closed.info().holidayMode(), "공휴일 휴진을 저장한다");
        var shortDay = business.saveInfo("0000000301", new PlaceInfoInput(false, false, false, null,
                List.of(new PlaceInfo.Hours(1, LocalTime.of(9, 0), LocalTime.of(18, 0), null, null)),
                LocalDate.of(2020, 1, 1), "hours", LocalTime.of(10, 0), LocalTime.of(14, 0)), principal(owner));
        assertEquals("hours", shortDay.info().holidayMode());
        assertEquals(LocalTime.of(14, 0), shortDay.info().holidayCloses());
    }

    @Test
    void othersAndUnapprovedBusinessesCannotEdit() {
        var owner = member("owner2@example.test");
        var stranger = member("stranger@example.test");
        var placeId = PetsaengPlaces.create(database, "0000000302", "남의 동물병원", "서울특별시 강남구 학동로 4",
                null, null, null);
        business("0000000302", owner, placeId, "pending_review");

        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> business.place("0000000302", principal(owner))).getStatusCode());
        database.update("UPDATE businesses SET registration_status = 'approved' WHERE business_number = '0000000302'");
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> business.place("0000000302", principal(stranger))).getStatusCode());
        assertNull(business.place("0000000302", principal(owner)).latitude());
    }

    @Test
    void mergingMovesTheBusinessAndItsNewerInfoToThePublicHospital() {
        var owner = member("owner3@example.test");
        var petsaeng = PetsaengPlaces.create(database, "0000000303", "합칠 동물병원", "서울특별시 강남구 학동로 5",
                null, null, null);
        business("0000000303", owner, petsaeng, "approved");
        business.saveInfo("0000000303", new PlaceInfoInput(true, true, true, null, List.of(), infos.today()),
                principal(owner));
        var publicPlace = publicPlace("합칠 동물병원");

        var merged = operator.merge(petsaeng, new OperatorPlaceController.MergeRequest(publicPlace));

        assertEquals(publicPlace, merged.id());
        assertEquals("합칠 동물병원", merged.partnerName());
        assertEquals("business", merged.info().source());
        assertTrue(merged.info().open24Hours());
        assertEquals(0, database.queryForObject("SELECT COUNT(*) FROM places WHERE id = ?", Integer.class, petsaeng));
        assertEquals(publicPlace, database.queryForObject(
                "SELECT place_id FROM businesses WHERE business_number = '0000000303'", UUID.class));
    }

    @Test
    void cannotMergeIntoAHospitalThatAnotherBusinessHas() {
        var petsaeng = PetsaengPlaces.create(database, "0000000304", "펫생 병원", "서울특별시 강남구 학동로 6",
                null, null, null);
        var taken = publicPlace("이미 가입한 병원");
        business("0000000305", member("other@example.test"), taken, "approved");

        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
                () -> operator.merge(petsaeng, new OperatorPlaceController.MergeRequest(taken))).getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> operator.merge(taken, new OperatorPlaceController.MergeRequest(petsaeng))).getStatusCode());
    }

    @Test
    void operatorListCanShowOnlyPetsaengPlaces() {
        PetsaengPlaces.create(database, "0000000306", "목록 펫생 병원", "서울특별시 강남구 학동로 7", null, null, null);
        publicPlace("목록 공공 병원");
        var page = operator.search("목록", null, null, null, "all", false, "name", true, 0);
        assertEquals(1, page.total());
        assertTrue(page.places().getFirst().petsaeng());
    }

    private static MemberPrincipal principal(UUID member) {
        return new MemberPrincipal(member, "member@example.test", "unused");
    }

    private UUID member(String email) {
        var id = UUID.randomUUID();
        database.update("""
                INSERT INTO members (id, email, password_hash, ci_hash, full_name, birth_date, phone_number)
                VALUES (?, ?, 'unused', ?, '대표', ?, '01000000000')
                """, id, email, id.toString().replace("-", "").repeat(2), LocalDate.of(1980, 1, 1));
        return id;
    }

    private void business(String businessNumber, UUID member, UUID placeId, String status) {
        database.update("""
                INSERT INTO businesses (business_number, applicant_id, name, representative_name, opening_date,
                    contact_phone, address, categories, place_id, registration_status)
                VALUES (?, ?, (SELECT name FROM places WHERE id = ?), '대표', ?, '02-000-0000', '주소', 'hospital', ?, ?)
                """, businessNumber, member, placeId, LocalDate.of(2026, 1, 1), placeId, status);
    }

    private UUID publicPlace(String name) {
        var id = UUID.randomUUID();
        database.update("""
                INSERT INTO places (id, category, source, source_id, name, road_address, latitude, longitude,
                    operating, synced_at)
                VALUES (?, 'hospital', 'test', ?, ?, '서울특별시 강남구 학동로 5', 37.5, 127.0, TRUE, CURRENT_TIMESTAMP)
                """, id, id.toString(), name);
        return id;
    }
}
