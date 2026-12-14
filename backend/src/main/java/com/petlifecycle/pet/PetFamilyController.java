package com.petlifecycle.pet;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.petlifecycle.common.Sha256;
import com.petlifecycle.security.MemberPrincipal;

/**
 * 가족 공유: 초대 링크 생성·수락, 가족 목록과 관리 권한 변경.
 * 초대 토큰은 해시만 저장하고 7일 뒤 만료된다.
 */
@RestController
@RequestMapping("/api/pet-notebook")
class PetFamilyController {

    private final JdbcTemplate database;
    private final PetAccess access;

    PetFamilyController(JdbcTemplate database, PetAccess access) {
        this.database = database;
        this.access = access;
    }

    @GetMapping("/pets/{petId}/family")
    List<FamilyMember> listFamily(@PathVariable("petId") UUID petId, @AuthenticationPrincipal MemberPrincipal member) {
        access.requireManager(petId, member, false);
        return database.query("""
                SELECT m.id, m.full_name, m.email, f.can_manage_pet
                FROM pet_family_members f JOIN members m ON m.id = f.member_id
                WHERE f.pet_id = ? ORDER BY m.full_name, m.id
                """, (row, index) -> new FamilyMember(row.getObject("id", UUID.class),
                row.getString("full_name"), row.getString("email"), row.getBoolean("can_manage_pet")), petId);
    }

    @PostMapping(value = "/pets/{petId}/family/{familyId}/permission", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    void changePermission(@PathVariable("petId") UUID petId, @PathVariable("familyId") UUID familyId,
            @RequestBody FamilyPermission permission, @AuthenticationPrincipal MemberPrincipal member) {
        access.requireManager(petId, member, true);
        if (database.update("""
                UPDATE pet_family_members SET can_manage_pet = ? WHERE pet_id = ? AND member_id = ?
                """, Boolean.TRUE.equals(permission.canManagePet()), petId, familyId) == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }

    @PostMapping(value = "/pets/{petId}/family-invites", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    Invite createInvite(@PathVariable("petId") UUID petId,
            @RequestBody(required = false) FamilyPermission permission, @AuthenticationPrincipal MemberPrincipal member) {
        access.requireManager(petId, member, true);
        var token = UUID.randomUUID().toString();
        database.update("""
                INSERT INTO pet_family_invites (token_hash, pet_id, expires_at, can_manage_pet)
                VALUES (?, ?, ?, ?)
                """, Sha256.hex(token), petId, OffsetDateTime.now().plusDays(7),
                permission != null && Boolean.TRUE.equals(permission.canManagePet()));
        return new Invite(token);
    }

    @PostMapping(value = "/family-invites/accept", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    void acceptInvite(@RequestBody Invite invite, @AuthenticationPrincipal MemberPrincipal member) {
        var memberId = member.id();
        if (invite.token() == null || !invite.token().matches("[0-9a-f-]{36}")) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        var tokenHash = Sha256.hex(invite.token());
        var target = database.query("""
                SELECT p.id, p.owner_id, i.can_manage_pet
                FROM pet_family_invites i JOIN pets p ON p.id = i.pet_id
                WHERE i.token_hash = ? AND i.expires_at > CURRENT_TIMESTAMP AND i.accepted_by IS NULL
                FOR UPDATE
                """, (row, index) -> new InviteTarget(
                        row.getObject("id", UUID.class), row.getObject("owner_id", UUID.class),
                        row.getBoolean("can_manage_pet")), tokenHash)
                .stream().findFirst().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (target.ownerId().equals(memberId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        if (database.query("""
                SELECT pet_id FROM pet_family_members WHERE pet_id = ? AND member_id = ?
                """, (row, index) -> row.getObject("pet_id", UUID.class), target.petId(), memberId).isEmpty()) {
            database.update("""
                    INSERT INTO pet_family_members (pet_id, member_id, can_manage_pet) VALUES (?, ?, ?)
                    """, target.petId(), memberId, target.canManagePet());
        }
        database.update("UPDATE pet_family_invites SET accepted_by = ? WHERE token_hash = ?", memberId, tokenHash);
    }

    record Invite(String token) {}
    record FamilyPermission(Boolean canManagePet) {}
    record FamilyMember(UUID id, String name, String email, boolean canManagePet) {}
    private record InviteTarget(UUID petId, UUID ownerId, boolean canManagePet) {}
}
