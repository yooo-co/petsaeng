package com.petlifecycle.pet;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import com.petlifecycle.security.MemberPrincipal;

/**
 * 반려동물별 권한 검사. 소유자이거나 관리 권한을 받은 가족만 수정할 수 있다.
 * 권한이 없으면 존재 여부를 드러내지 않도록 404를 돌려준다.
 */
@Component
class PetAccess {

    private final JdbcTemplate database;

    PetAccess(JdbcTemplate database) {
        this.database = database;
    }

    /** 읽기 권한: 소유자이거나 공유받은 가족(읽기·관리 권한 모두). 아니면 404 */
    void requireViewer(UUID petId, MemberPrincipal member) {
        if (database.query("""
                SELECT p.id FROM pets p
                LEFT JOIN pet_family_members f ON f.pet_id = p.id AND f.member_id = ?
                WHERE p.id = ? AND (p.owner_id = ? OR f.member_id IS NOT NULL)
                """, (row, index) -> row.getObject("id", UUID.class), member.id(), petId, member.id()).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }

    /**
     * @param lockPet 수정 요청이면 true. 같은 반려동물에 대한 동시 수정을 막도록 행을 잠근다.
     */
    void requireManager(UUID petId, MemberPrincipal member, boolean lockPet) {
        if (lockPet && database.query("SELECT id FROM pets WHERE id = ? FOR UPDATE",
                (row, index) -> row.getObject("id", UUID.class), petId).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        if (database.query("""
                SELECT p.id FROM pets p
                LEFT JOIN pet_family_members f ON f.pet_id = p.id AND f.member_id = ?
                WHERE p.id = ? AND (p.owner_id = ? OR f.can_manage_pet)
                """, (row, index) -> row.getObject("id", UUID.class), member.id(), petId, member.id()).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }
}
