package com.petlifecycle.business;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.petlifecycle.security.MemberPrincipal;
import com.petlifecycle.security.TestOperators;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * 업체 신청 조회·취소와 운영자 심사 결과. 로그인·운영자 권한 검사 자체는 SecurityFlowTest에서 다룬다.
 */
@SpringBootTest
@Transactional
class BusinessApplicationsTest {

    @Autowired
    JdbcTemplate database;

    @Autowired
    BusinessApplicationController applications;

    @Autowired
    BusinessReviewController review;

    @Test
    void onlyShowsApplicationsOwnedByTheSignedInMember() {
        var first = addApplication("applicant-one@example.test", "1", "0000000011", "First clinic");
        addApplication("applicant-two@example.test", "2", "0000000012", "Second clinic");

        assertEquals(List.of(new BusinessApplicationController.BusinessApplicationStatus(
                "0000000011", "First clinic", "pending_review", null)), applications.applications(first));
    }

    @Test
    void operatorDecisionIsShownToTheApplicantAndIsFinal() {
        var applicant = addApplication("review-applicant@example.test", "3", "0000000013", "Applicant clinic");
        var applicant2 = addApplication("review-operator@example.test", "4", "0000000014", "Operator clinic");
        var operator = TestOperators.any(database);

        var rejection = new BusinessReviewController.Decision("rejected", "Please verify the business address.");
        assertEquals("pending_review", review.detail("0000000013").status());
        review.decide("0000000013", rejection, operator);
        assertEquals(List.of(new BusinessApplicationController.BusinessApplicationStatus(
                "0000000013", "Applicant clinic", "rejected", rejection.reason())), applications.applications(applicant));
        assertEquals(operator.id(), database.queryForObject(
                "SELECT reviewed_by_operator FROM businesses WHERE business_number = ?", UUID.class, "0000000013"));

        var approval = new BusinessReviewController.Decision("approved", null);
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
                () -> review.decide("0000000013", approval, operator)).getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> review.decide("0000000014", new BusinessReviewController.Decision("rejected", " "), operator))
                .getStatusCode());
        review.decide("0000000014", approval, operator);
        assertEquals(List.of(new BusinessApplicationController.BusinessApplicationStatus(
                "0000000014", "Operator clinic", "approved", null)), applications.applications(applicant2));
    }

    @Test
    void onlyApplicantCanCancelPendingApplication() {
        var owner = addApplication("cancel-owner@example.test", "7", "0000000017", "Pending clinic");
        var other = addApplication("cancel-other@example.test", "8", "0000000018", "Approved clinic");
        database.update("UPDATE businesses SET registration_status = 'approved' WHERE business_number = ?",
                "0000000018");

        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> applications.cancel("0000000017", other)).getStatusCode());
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
                () -> applications.cancel("0000000018", other)).getStatusCode());

        applications.cancel("0000000017", owner);
        applications.cancel("0000000017", owner);
        assertEquals(List.of(new BusinessApplicationController.BusinessApplicationStatus(
                "0000000017", "Pending clinic", "canceled", null)), applications.applications(owner));
    }

    private MemberPrincipal addApplication(String email, String ci, String number, String name) {
        var id = UUID.randomUUID();
        database.update("""
                INSERT INTO members (id, email, password_hash, ci_hash, full_name, birth_date, phone_number)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, id, email, "unused", ci.repeat(64), "Example", LocalDate.of(1990, 1, 1), "01000000000");
        database.update("""
                INSERT INTO businesses (business_number, applicant_id, name, representative_name,
                                        opening_date, contact_phone, address, categories)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, number, id, name, "Example", LocalDate.of(2020, 1, 1), "0200000000", "Example Street", "hospital");
        return MemberPrincipal.of(id);
    }
}
