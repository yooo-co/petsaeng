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

/** 운영자가 넣은 운영 정보가 업체 찾기에 보이고 필터로 걸러진다. 권한 검사는 SecurityFlowTest에서 다룬다. */
@SpringBootTest
@Transactional
class OperatorPlaceControllerTest {

    @Autowired JdbcTemplate database;
    @Autowired OperatorPlaceController operator;
    @Autowired PlaceController places;
    @Autowired PlaceInfoRepository infos;

    @Test
    void savedInfoShowsUpInSearchAndFilters() {
        var operatorMember = member();
        var allDay = place("하루종일 동물의료센터", 37.50);
        var daytime = place("낮에만 동물병원", 37.51);
        place("정보없는 동물병원", 37.52);

        operator.save(allDay, new PlaceInfoInput(true, true, true, "응급 상시", List.of(), infos.today()),
                operatorMember);
        // 모레 하루만 여는 병원: 오늘은 언제 돌려도 닫혀 있다.
        var dayAfterTomorrow = infos.today().getDayOfWeek().plus(2).getValue();
        operator.save(daytime, new PlaceInfoInput(false, false, false, null, List.of(new PlaceInfo.Hours(
                dayAfterTomorrow, LocalTime.of(9, 0), LocalTime.of(18, 0), null, null)), infos.today()),
                operatorMember);

        var detail = operator.detail(allDay);
        assertEquals("operator", detail.info().source());
        assertTrue(detail.info().open24Hours());
        assertEquals(List.of("낮에만 동물병원", "하루종일 동물의료센터"),
                operator.search(null, true).stream().map(OperatorPlaceController.OperatorPlace::name).toList());

        var all = search(PlaceController.InfoFilter.NONE);
        assertEquals(3, all.size());
        assertNull(all.stream().filter(p -> p.name().startsWith("정보없는")).findFirst().orElseThrow().info());

        assertEquals(List.of("하루종일 동물의료센터"),
                names(search(new PlaceController.InfoFilter(null, null, null, true))));
        assertEquals(List.of("하루종일 동물의료센터"),
                names(search(new PlaceController.InfoFilter(true, null, null, null))),
                "모레만 여는 병원은 지금 닫혀 있다");

        operator.delete(allDay);
        assertNull(operator.detail(allDay).info());
        var missing = assertThrows(ResponseStatusException.class, () -> operator.delete(allDay));
        assertEquals(HttpStatus.NOT_FOUND, missing.getStatusCode());
    }

    @Test
    void rejectsInvalidHoursWithAReason() {
        var id = place("검사용 동물병원", 37.53);
        var error = assertThrows(ResponseStatusException.class, () -> operator.save(id,
                new PlaceInfoInput(false, false, false, null, List.of(), infos.today()), member()));
        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
        assertEquals("운영하는 요일을 하나 이상 넣어 주세요.", error.getReason());
    }

    private List<PlaceController.Place> search(PlaceController.InfoFilter filter) {
        return places.search("hospital", 37.4, 126.9, 37.6, 127.1, null, null, null, null, null, null, filter)
                .places();
    }

    private static List<String> names(List<PlaceController.Place> found) {
        return found.stream().map(PlaceController.Place::name).toList();
    }

    private UUID place(String name, double latitude) {
        var id = UUID.randomUUID();
        database.update("""
                INSERT INTO places (id, category, source, source_id, name, latitude, longitude, operating, synced_at)
                VALUES (?, 'hospital', 'test', ?, ?, ?, 127.0, TRUE, CURRENT_TIMESTAMP)
                """, id, id.toString(), name, latitude);
        return id;
    }

    private MemberPrincipal member() {
        var id = UUID.randomUUID();
        database.update("""
                INSERT INTO members (id, email, password_hash, ci_hash, full_name, birth_date, phone_number)
                VALUES (?, ?, 'unused', ?, 'Operator', ?, '01000000000')
                """, id, id + "@example.test", id.toString().replace("-", "").repeat(2),
                LocalDate.of(1990, 1, 1));
        return new MemberPrincipal(id, id + "@example.test", "unused", true);
    }
}
