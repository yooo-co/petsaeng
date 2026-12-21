package com.petlifecycle.place;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.petlifecycle.security.MemberPrincipal;

/**
 * 업체 홈: 승인된 업체가 자기 병원이 업체 찾기에 어떻게 보이는지 보고, 운영 정보를 직접 고친다.
 * 가입 때 연결된(또는 승인 때 펫생이 만든) 병원만 고칠 수 있다.
 */
@RestController
@RequestMapping("/api/me/businesses/{businessNumber}/place")
class BusinessPlaceController {

    private final JdbcTemplate database;
    private final PlaceInfoRepository infos;

    BusinessPlaceController(JdbcTemplate database, PlaceInfoRepository infos) {
        this.database = database;
        this.infos = infos;
    }

    /** 업체 찾기에 나오는 모습 그대로(운영 정보 포함) */
    @GetMapping
    PlaceController.Place place(@PathVariable("businessNumber") String businessNumber, @AuthenticationPrincipal MemberPrincipal member) {
        var placeId = ownPlace(businessNumber, member);
        var place = database.query("SELECT " + PlaceController.COLUMNS + " FROM places p WHERE p.id = ?",
                PlaceController.PLACE, placeId).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return place.withInfo(infos.find(placeId));
    }

    /** 업체가 직접 고친 정보라 확인일은 오늘로 둔다. */
    @PutMapping("/info")
    PlaceController.Place saveInfo(@PathVariable("businessNumber") String businessNumber, @RequestBody PlaceInfoInput input,
            @AuthenticationPrincipal MemberPrincipal member) {
        if (input == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        var placeId = ownPlace(businessNumber, member);
        var today = infos.today();
        // 업체가 직접 넣는 정보는 그 자체가 확인이라 확인일은 오늘로 둔다. 나머지(공휴일 운영 포함)는 그대로 받는다.
        var checked = new PlaceInfoInput(input.open24Hours(), input.nightCare(), input.emergency(), input.note(),
                input.hours(), today, input.holidayMode(), input.holidayOpens(), input.holidayCloses()).validated(today);
        infos.saveByBusiness(placeId, checked, member.id());
        return place(businessNumber, member);
    }

    /** 내가 신청해 승인받은 업체의 병원. 아니면 404(남의 업체가 있는지도 알려 주지 않는다). */
    private UUID ownPlace(String businessNumber, MemberPrincipal member) {
        return database.query("""
                SELECT place_id FROM businesses
                WHERE business_number = ? AND applicant_id = ? AND registration_status = 'approved' AND place_id IS NOT NULL
                """, (row, n) -> row.getObject("place_id", UUID.class), businessNumber, member.id())
                .stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }
}
