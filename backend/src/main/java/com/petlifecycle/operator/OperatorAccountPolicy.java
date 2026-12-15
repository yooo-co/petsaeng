package com.petlifecycle.operator;

import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import com.petlifecycle.security.OperatorPermission;
import com.petlifecycle.security.OperatorPrincipal;

/**
 * 누가 어떤 운영자 계정을 관리할 수 있는지.
 *
 * <ul>
 *   <li>최고 관리자는 아무도 관리할 수 없다. 최고 관리자 본인만 자기 정보를 고친다.</li>
 *   <li>최고 관리자는 다른 모든 운영자를 관리한다.</li>
 *   <li>운영자 관리 권한이 있는 운영자는 일반 운영자를 관리한다. 같은 관리 권한을 가진 사람(자기 포함)은
 *       이름·인사 정보만 고칠 수 있고 권한·사용 여부·비밀번호·삭제는 못 한다.</li>
 *   <li>권한은 자기가 가진 것만 줄 수 있고, 운영자 관리 권한은 최고 관리자만 준다.</li>
 * </ul>
 */
final class OperatorAccountPolicy {

    private OperatorAccountPolicy() {}

    /** 관리 대상 계정의 지금 상태 */
    record Target(UUID id, boolean superAdmin, Set<OperatorPermission> permissions) {

        boolean operatorAdmin() {
            return superAdmin || permissions.contains(OperatorPermission.OPERATOR_ADMIN);
        }
    }

    /**
     * 화면이 버튼을 보여 줄지 정하는 데 쓰는 허용 범위. 실제 검사도 같은 규칙으로 한다.
     *
     * @param editProfile 이름·부서·직급·직책·연락처
     * @param changeAccess 권한·사용 여부
     */
    record Access(boolean editProfile, boolean changeAccess, boolean resetPassword, boolean delete) {}

    static Access access(OperatorPrincipal actor, Target target) {
        var self = actor.id().equals(target.id());
        if (target.superAdmin()) {
            var mine = self && actor.superAdmin();
            return new Access(mine, false, false, false);
        }
        var manage = !self && (actor.superAdmin() || !target.operatorAdmin());
        return new Access(true, manage, manage, manage);
    }

    /** 이 사람이 다른 운영자에게 줄 수 있는 권한 */
    static EnumSet<OperatorPermission> grantable(OperatorPrincipal actor) {
        if (actor.superAdmin()) return EnumSet.allOf(OperatorPermission.class);
        var own = EnumSet.noneOf(OperatorPermission.class);
        own.addAll(actor.permissions());
        own.remove(OperatorPermission.OPERATOR_ADMIN);
        return own;
    }

    /**
     * 권한을 before에서 after로 바꿔도 되는지. 바뀌는 권한은 모두 줄 수 있는 것이어야 한다.
     * 내가 못 주는 권한을 대상이 이미 가지고 있으면 그대로 두는 건 괜찮다.
     */
    static void checkPermissionChange(OperatorPrincipal actor, Set<OperatorPermission> before,
            Set<OperatorPermission> after) {
        var changed = EnumSet.noneOf(OperatorPermission.class);
        for (var permission : OperatorPermission.values()) {
            if (before.contains(permission) != after.contains(permission)) changed.add(permission);
        }
        changed.removeAll(grantable(actor));
        if (!changed.isEmpty()) {
            var names = String.join(", ", changed.stream().map(OperatorPermission::label).toList());
            throw forbidden(changed.contains(OperatorPermission.OPERATOR_ADMIN)
                    ? "운영자 관리 권한은 최고 관리자만 주거나 뺄 수 있어요."
                    : "내가 가진 권한만 주거나 뺄 수 있어요: " + names);
        }
    }

    static ResponseStatusException forbidden(String reason) {
        return new ResponseStatusException(HttpStatus.FORBIDDEN, reason);
    }
}
