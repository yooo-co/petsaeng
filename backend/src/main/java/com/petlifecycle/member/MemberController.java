package com.petlifecycle.member;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.petlifecycle.security.MemberPrincipal;

@RestController
class MemberController {

    private final JdbcTemplate database;

    MemberController(JdbcTemplate database) {
        this.database = database;
    }

    @GetMapping("/api/me")
    MemberProfile profile(@AuthenticationPrincipal MemberPrincipal member) {
        return database.query("""
                SELECT m.full_name, EXISTS (
                    SELECT 1 FROM businesses b WHERE b.applicant_id = m.id
                ) AS has_business_application, EXISTS (
                    SELECT 1 FROM businesses b WHERE b.applicant_id = m.id AND b.registration_status = 'approved'
                ) AS has_approved_business
                FROM members m WHERE m.id = ?
                """, (row, index) -> new MemberProfile(
                        row.getString("full_name"), row.getBoolean("has_business_application"),
                        row.getBoolean("has_approved_business")), member.id())
                .stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }

    record MemberProfile(String name, boolean hasBusinessApplication, boolean hasApprovedBusiness) {}
}
