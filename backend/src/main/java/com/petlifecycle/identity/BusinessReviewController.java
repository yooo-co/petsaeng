package com.petlifecycle.identity;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/operator/business-applications")
class BusinessReviewController {

    private final JdbcTemplate database;
    private final Set<UUID> operators;

    BusinessReviewController(JdbcTemplate database, @Value("${OPERATOR_MEMBER_IDS:}") String operatorIds) {
        this.database = database;
        this.operators = Arrays.stream(operatorIds.split(","))
                .map(String::strip)
                .filter(id -> !id.isEmpty())
                .map(UUID::fromString)
                .collect(Collectors.toUnmodifiableSet());
    }

    @GetMapping
    List<ApplicationSummary> list(HttpServletRequest request) {
        requireOperator(request);
        return database.query("""
                SELECT business_number, name, categories, registration_status
                FROM businesses
                ORDER BY CASE WHEN registration_status = 'pending_review' THEN 0 ELSE 1 END,
                         name, business_number
                """, (row, index) -> new ApplicationSummary(row.getString("business_number"),
                        row.getString("name"), splitCategories(row.getString("categories")),
                        row.getString("registration_status")));
    }

    @GetMapping("/{businessNumber}")
    ApplicationDetail detail(@PathVariable("businessNumber") String businessNumber, HttpServletRequest request) {
        requireOperator(request);
        return database.query("""
                SELECT b.business_number, b.name, b.categories, b.registration_status, b.representative_name,
                       b.opening_date, b.contact_phone, b.address, b.rejection_reason, m.email
                FROM businesses b JOIN members m ON m.id = b.applicant_id
                WHERE b.business_number = ?
                """, (row, index) -> new ApplicationDetail(row.getString("business_number"),
                        row.getString("name"), splitCategories(row.getString("categories")),
                        row.getString("registration_status"), row.getString("representative_name"),
                        row.getObject("opening_date", LocalDate.class), row.getString("contact_phone"),
                        row.getString("address"), row.getString("email"), row.getString("rejection_reason")),
                businessNumber).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    @PostMapping(value = "/{businessNumber}/decision", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void decide(@PathVariable("businessNumber") String businessNumber, @RequestBody Decision decision, HttpServletRequest request) {
        var operator = requireOperator(request);
        var status = decision.status();
        var reason = decision.reason() == null ? "" : decision.reason().strip();
        if (!"approved".equals(status) && !"rejected".equals(status)
                || "rejected".equals(status) && (reason.isEmpty() || reason.length() > 500)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }

        if (database.update("""
                UPDATE businesses SET registration_status = ?, rejection_reason = ?,
                                      reviewed_by = ?, reviewed_at = CURRENT_TIMESTAMP
                WHERE business_number = ? AND registration_status = 'pending_review'
                """, status, "rejected".equals(status) ? reason : null, operator, businessNumber) == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
    }

    private UUID requireOperator(HttpServletRequest request) {
        var memberId = LoginController.requireMember(request);
        if (!operators.contains(memberId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        return memberId;
    }

    private static List<String> splitCategories(String categories) {
        return List.of(categories.split(","));
    }

    record Decision(String status, String reason) {}
    record ApplicationSummary(String businessNumber, String name, List<String> categories, String status) {}
    record ApplicationDetail(String businessNumber, String name, List<String> categories, String status,
            String representativeName, LocalDate openingDate, String contactPhone, String address,
            String applicantEmail, String rejectionReason) {}
}
