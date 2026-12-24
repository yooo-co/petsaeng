package com.petlifecycle.trial;

import java.util.List;
import java.util.UUID;

import com.petlifecycle.security.MemberPrincipal;
import com.petlifecycle.security.OperatorPrincipal;

/**
 * 가입하지 않고 둘러보는 체험 계정. 사람·동물·업체 모두 가상이고 id를 고정해 두어서 어디서나 체험 계정인지 알 수 있다.
 */
public final class TrialAccounts {

    /** 체험할 수 있는 역할. 이름이 그대로 API 값이다. */
    public enum Role { guardian, hospital, operator }

    static final UUID GUARDIAN = id(1);
    static final UUID HOSPITAL = id(2);
    /** 보호자와 반려동물을 함께 돌보는 가족. 로그인할 수 없고 가족 공유 화면에만 나온다. */
    static final UUID FAMILY = id(3);
    /** 가입 심사 화면에 보일 신청자. 로그인할 수 없다. */
    static final UUID APPLICANT = id(4);
    static final UUID OPERATOR = id(5);
    /** 운영자 관리 화면에 보일 가상 동료. 로그인할 수 없다. */
    static final List<UUID> COLLEAGUES = List.of(id(6), id(7), id(8));
    static final List<UUID> MEMBERS = List.of(GUARDIAN, HOSPITAL, FAMILY, APPLICANT);

    static final UUID ADULT_DOG = id(11);
    static final UUID PUPPY = id(12);
    /** 가족(이바다)이 키우다 보호자 체험에게 넘겨주려는 강아지 */
    static final UUID MOVING_DOG = id(13);
    static final List<UUID> PETS = List.of(ADULT_DOG, PUPPY, MOVING_DOG);
    /** 그 강아지를 넘겨받는 링크. 체험 보호자만 쓸 수 있다(PetTransferController). */
    static final String MOVING_TOKEN = id(21).toString();

    static final String CLINIC = "9990000011";
    static final String NIGHT_CLINIC = "9990000012";
    static final String PENDING_CLINIC = "9990000013";
    static final String PENDING_SALON = "9990000014";
    static final String REJECTED_HOTEL = "9990000015";

    /** 체험용 업체의 사업자등록번호. 실제로 쓰이지 않는 번호다. */
    public static final List<String> BUSINESSES =
            List.of(CLINIC, NIGHT_CLINIC, PENDING_CLINIC, PENDING_SALON, REJECTED_HOTEL);

    private TrialAccounts() {}

    /**
     * 이 운영자에게 저 운영자 계정을 보여 줘도 되는지. 체험 운영자에게는 가상 계정만 보이고(실제 운영자의 이름·연락처를 감춘다),
     * 실제 운영자에게는 가상 동료가 보이지 않는다.
     */
    public static boolean showsOperator(UUID viewer, UUID account) {
        if (OPERATOR.equals(viewer)) return OPERATOR.equals(account) || COLLEAGUES.contains(account);
        return !COLLEAGUES.contains(account);
    }

    /** 체험에 쓰는 가상 회원인지(로그인할 수 없는 가족·신청자 포함) */
    public static boolean isMember(UUID member) {
        return MEMBERS.contains(member);
    }

    /** 체험 계정이면 그 역할, 아니면 null */
    public static Role roleOf(Object principal) {
        if (principal instanceof MemberPrincipal member) {
            if (GUARDIAN.equals(member.id())) return Role.guardian;
            if (HOSPITAL.equals(member.id())) return Role.hospital;
        }
        if (principal instanceof OperatorPrincipal operator && OPERATOR.equals(operator.id())) return Role.operator;
        return null;
    }

    private static UUID id(int number) {
        return UUID.fromString("7e57ac00-0000-4000-8000-%012d".formatted(number));
    }
}
