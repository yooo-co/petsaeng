package com.petlifecycle.security;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;

/**
 * 운영자가 받을 수 있는 권한. 최고 관리자는 전부 가진다.
 * 새 운영 메뉴가 생기면 여기에 더하고 SecurityConfig에서 URL을 이 권한으로 막는다.
 */
public enum OperatorPermission {
    BUSINESS_REVIEW("business_review", "업체 등록 심사"),
    PLACE_INFO("place_info", "업체 운영 정보"),
    /** 다른 운영자 계정을 만들고 고치고 지운다. 이 권한은 최고 관리자만 줄 수 있다. */
    OPERATOR_ADMIN("operator_admin", "운영자 관리");

    private final String code;
    private final String label;

    OperatorPermission(String code, String label) {
        this.code = code;
        this.label = label;
    }

    public String code() {
        return code;
    }

    public String label() {
        return label;
    }

    /** Spring Security 권한 이름. 예: PERM_business_review */
    public String authority() {
        return "PERM_" + code;
    }

    public static Optional<OperatorPermission> of(String code) {
        return Arrays.stream(values()).filter(permission -> permission.code.equals(code)).findFirst();
    }

    /** DB의 "business_review,place_info" 형식. 모르는 값은 무시한다. */
    public static Set<OperatorPermission> parse(String codes) {
        var parsed = new LinkedHashSet<OperatorPermission>();
        if (codes == null) return parsed;
        for (var code : codes.split(",")) of(code.strip()).ifPresent(parsed::add);
        return parsed;
    }

    public static String join(Set<OperatorPermission> permissions) {
        return String.join(",", permissions.stream().sorted().map(OperatorPermission::code).toList());
    }
}
