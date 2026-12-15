package com.petlifecycle.place;

import java.text.Collator;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 주소 앞부분에서 시·도와 시·군·구를 뽑는다. 지역 선택 메뉴와 지역별 검색에 쓴다.
 *
 * <p>인허가 데이터에는 옛 이름(강원도, 전라북도)과 새 이름(강원특별자치도, 전북특별자치도)이 섞여 있어서
 * 지금 이름으로 맞춘다. "수원시 장안구"처럼 구가 있는 시는 구까지 묶어 한 지역으로 본다.
 * 표에 없는 새 광역 단체(예: 2026년의 전남광주통합특별시)도 이름 끝(…특별시, …도)으로 알아본다.
 */
final class Regions {

    record Region(String region1, String region2) {}

    private static final Map<String, String> PROVINCES = Map.ofEntries(
            Map.entry("서울", "서울특별시"), Map.entry("서울시", "서울특별시"), Map.entry("서울특별시", "서울특별시"),
            Map.entry("부산", "부산광역시"), Map.entry("부산광역시", "부산광역시"),
            Map.entry("대구", "대구광역시"), Map.entry("대구광역시", "대구광역시"),
            Map.entry("인천", "인천광역시"), Map.entry("인천광역시", "인천광역시"),
            Map.entry("광주", "광주광역시"), Map.entry("광주광역시", "광주광역시"),
            Map.entry("대전", "대전광역시"), Map.entry("대전광역시", "대전광역시"),
            Map.entry("울산", "울산광역시"), Map.entry("울산광역시", "울산광역시"),
            Map.entry("세종", "세종특별자치시"), Map.entry("세종시", "세종특별자치시"),
            Map.entry("세종특별자치시", "세종특별자치시"),
            Map.entry("경기", "경기도"), Map.entry("경기도", "경기도"),
            Map.entry("강원", "강원특별자치도"), Map.entry("강원도", "강원특별자치도"),
            Map.entry("강원특별자치도", "강원특별자치도"),
            Map.entry("충북", "충청북도"), Map.entry("충청북도", "충청북도"),
            Map.entry("충남", "충청남도"), Map.entry("충청남도", "충청남도"),
            Map.entry("전북", "전북특별자치도"), Map.entry("전라북도", "전북특별자치도"),
            Map.entry("전북특별자치도", "전북특별자치도"),
            Map.entry("전남", "전라남도"), Map.entry("전라남도", "전라남도"),
            Map.entry("경북", "경상북도"), Map.entry("경상북도", "경상북도"),
            Map.entry("경남", "경상남도"), Map.entry("경상남도", "경상남도"),
            Map.entry("제주", "제주특별자치도"), Map.entry("제주도", "제주특별자치도"),
            Map.entry("제주특별자치도", "제주특별자치도"));

    /** 행정구역 코드 순서. 지역 메뉴를 이 순서로 보여 주고, 표에 없는 곳은 가나다순으로 뒤에 붙인다. */
    private static final List<String> PROVINCE_ORDER = List.of("서울특별시", "부산광역시", "대구광역시", "인천광역시",
            "광주광역시", "대전광역시", "울산광역시", "세종특별자치시", "경기도", "강원특별자치도", "충청북도", "충청남도",
            "전북특별자치도", "전남광주통합특별시", "전라남도", "경상북도", "경상남도", "제주특별자치도");

    private static final Collator KOREAN = Collator.getInstance(Locale.KOREAN);

    static final Comparator<String> PROVINCES_IN_ORDER = Comparator
            .comparingInt((String name) -> {
                var index = PROVINCE_ORDER.indexOf(name);
                return index < 0 ? PROVINCE_ORDER.size() : index;
            })
            .thenComparing(KOREAN::compare);

    static final Comparator<String> BY_NAME = KOREAN::compare;

    private Regions() {}

    /** 도로명주소를 먼저 보고, 없으면 지번주소를 본다. 알아볼 수 없으면 null. */
    static Region of(String roadAddress, String lotAddress) {
        var region = parse(roadAddress);
        return region != null ? region : parse(lotAddress);
    }

    static Region parse(String address) {
        if (address == null || address.isBlank()) return null;
        var parts = address.strip().split("\\s+");
        var province = province(parts[0]);
        if (province == null) return null;
        if (province.equals("세종특별자치시")) return new Region(province, null);
        if (parts.length < 2 || !isDistrict(parts[1])) return new Region(province, null);
        var district = parts[1];
        if (district.endsWith("시") && parts.length > 2 && parts[2].endsWith("구") && isDistrict(parts[2])) {
            district = district + " " + parts[2];
        }
        return new Region(province, district);
    }

    private static String province(String part) {
        var known = PROVINCES.get(part);
        if (known != null) return known;
        var looksLikeProvince = part.length() >= 4 && (part.endsWith("특별시") || part.endsWith("광역시")
                || part.endsWith("특별자치시") || part.endsWith("특별자치도") || part.endsWith("도"));
        return looksLikeProvince ? part : null;
    }

    private static boolean isDistrict(String part) {
        return part.length() >= 2 && (part.endsWith("시") || part.endsWith("군") || part.endsWith("구"));
    }
}
