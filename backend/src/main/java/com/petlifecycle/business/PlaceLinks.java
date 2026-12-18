package com.petlifecycle.business;

import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * 업체 가입 때 고른 공공데이터 업체(places)와의 연결.
 *
 * <p>동물병원은 가입할 때 공공데이터 목록에서 자기 병원을 골라 businesses.place_id에 담는다.
 * 운영자가 가입 심사에서 사업자 정보와 그 병원을 나란히 비교하고, 승인하면 업체 찾기에 "펫생 인증"으로 표시된다.
 * 공공데이터에는 사업자등록번호가 없어서 같은 곳인지는 운영자가 이름·주소·전화번호로 판단한다.
 */
public final class PlaceLinks {

    private PlaceLinks() {}

    /** 고른 공공데이터 업체 요약 */
    public record LinkedPlace(UUID id, String name, String roadAddress, String lotAddress, String phone,
            boolean operating) {}

    /**
     * 가입할 때 고른 병원이 연결할 수 있는 곳인지 확인한다. 영업 중인 동물병원이어야 하고,
     * 심사 중이거나 승인된 다른 업체가 이미 고른 곳이면 안 된다.
     */
    public static void requireLinkable(JdbcTemplate database, UUID placeId) {
        var place = database.query("SELECT category, operating FROM places WHERE id = ?",
                (row, n) -> "hospital".equals(row.getString("category")) && row.getBoolean("operating"), placeId)
                .stream().findFirst().orElse(false);
        if (!place) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        var taken = database.queryForObject("""
                SELECT COUNT(*) FROM businesses
                WHERE place_id = ? AND registration_status IN ('pending_review', 'approved')
                """, Integer.class, placeId);
        if (taken != null && taken > 0) throw new PlaceAlreadyLinked();
    }

    /** 이미 다른 업체가 고른 병원 */
    public static class PlaceAlreadyLinked extends RuntimeException {}

    /**
     * 운영자가 비교할 때 참고하는 일치 여부. 판단은 운영자가 한다.
     *
     * @param name 띄어쓰기를 빼고 한쪽 이름이 다른 쪽에 들어 있는지
     * @param address 공공데이터의 도로명+건물번호(예: 학동로413)나 동+지번이 가입 주소에 들어 있는지
     * @param phone 숫자만 비교해 같은지. 공공데이터에 전화번호가 없으면 null
     */
    public record Match(boolean name, boolean address, Boolean phone) {}

    private static final Pattern ROAD = Pattern.compile("(\\S+(?:로|길))\\s*(\\d+(?:-\\d+)?)");
    private static final Pattern LOT = Pattern.compile("(\\S+(?:동|리|가))\\s*(?:산\\s*)?(\\d+(?:-\\d+)?)");

    static Match match(String businessName, String businessAddress, String businessPhone, LinkedPlace place) {
        var name = compact(businessName);
        var placeName = compact(place.name());
        var nameMatch = !name.isEmpty() && !placeName.isEmpty()
                && (name.contains(placeName) || placeName.contains(name));
        var address = compact(businessAddress);
        var addressMatch = contains(address, ROAD, place.roadAddress()) || contains(address, LOT, place.lotAddress());
        var digits = businessPhone == null ? "" : businessPhone.replaceAll("\\D", "");
        var placeDigits = place.phone() == null ? "" : place.phone().replaceAll("\\D", "");
        return new Match(nameMatch, addressMatch, placeDigits.isEmpty() ? null : placeDigits.equals(digits));
    }

    private static boolean contains(String compactAddress, Pattern pattern, String placeAddress) {
        if (placeAddress == null || compactAddress.isEmpty()) return false;
        var found = pattern.matcher(placeAddress);
        return found.find() && compactAddress.contains(found.group(1) + found.group(2));
    }

    private static String compact(String value) {
        return value == null ? "" : value.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
    }
}
