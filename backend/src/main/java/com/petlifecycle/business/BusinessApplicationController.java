package com.petlifecycle.business;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.petlifecycle.security.MemberPrincipal;

/**
 * 신청자가 보는 자신의 업체 등록 신청.
 */
@RestController
@RequestMapping("/api/me/business-applications")
class BusinessApplicationController {

    private final JdbcTemplate database;

    BusinessApplicationController(JdbcTemplate database) {
        this.database = database;
    }

    @GetMapping
    List<BusinessApplicationStatus> applications(@AuthenticationPrincipal MemberPrincipal member) {
        return database.query("""
                SELECT business_number, name, registration_status, rejection_reason FROM businesses WHERE applicant_id = ?
                ORDER BY name, business_number
                """, (row, index) -> new BusinessApplicationStatus(
                        row.getString("business_number"), row.getString("name"), row.getString("registration_status"),
                        row.getString("rejection_reason")), member.id());
    }

    @PostMapping(value = "/{businessNumber}/cancel", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void cancel(@PathVariable("businessNumber") String businessNumber, @AuthenticationPrincipal MemberPrincipal member) {
        if (database.update("""
                UPDATE businesses SET registration_status = 'canceled'
                WHERE business_number = ? AND applicant_id = ? AND registration_status = 'pending_review'
                """, businessNumber, member.id()) != 0) {
            return;
        }

        var status = database.query("""
                SELECT registration_status FROM businesses WHERE business_number = ? AND applicant_id = ?
                """, (row, index) -> row.getString("registration_status"), businessNumber, member.id())
                .stream().findFirst().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!"canceled".equals(status)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
    }

    record BusinessApplicationStatus(String businessNumber, String name, String status, String rejectionReason) {}
}
