package com.petlifecycle.business;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.petlifecycle.place.PetsaengPlaces;
import com.petlifecycle.security.OperatorPrincipal;
import com.petlifecycle.trial.TrialAccounts;

/**
 * 운영자 업체 등록 심사. 업체 등록 심사 권한(PERM_business_review) 검사는 SecurityConfig가 맡는다.
 */
@RestController
@RequestMapping("/api/operator/business-applications")
class BusinessReviewController {

    private final JdbcTemplate database;

    BusinessReviewController(JdbcTemplate database) {
        this.database = database;
    }

    @GetMapping
    List<ApplicationSummary> list() {
        var all = database.query("""
                SELECT business_number, name, categories, registration_status
                FROM businesses
                ORDER BY CASE WHEN registration_status = 'pending_review' THEN 0 ELSE 1 END,
                         name, business_number
                """, (row, index) -> new ApplicationSummary(row.getString("business_number"),
                        row.getString("name"), splitCategories(row.getString("categories")),
                        row.getString("registration_status")));
        return all.stream().filter(application -> visible(application.businessNumber())).toList();
    }

    /** 운영자 체험 계정에는 체험용 업체만 보인다(실제 신청자의 이메일·연락처·서류를 볼 수 없게). */
    private static boolean visible(String businessNumber) {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication == null || TrialAccounts.roleOf(authentication.getPrincipal()) == null
                || TrialAccounts.BUSINESSES.contains(businessNumber);
    }

    @GetMapping("/{businessNumber}")
    ApplicationDetail detail(@PathVariable("businessNumber") String businessNumber) {
        if (!visible(businessNumber)) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return database.query("""
                SELECT b.business_number, b.name, b.categories, b.registration_status, b.representative_name,
                       b.opening_date, b.contact_phone, b.address, b.rejection_reason, m.email,
                       p.id AS place_id, p.name AS place_name, p.road_address, p.lot_address, p.phone AS place_phone,
                       p.operating AS place_operating,
                       d.file_name AS document_name, d.content_type AS document_type, d.size_bytes AS document_size,
                       EXISTS (SELECT 1 FROM businesses other WHERE other.place_id = b.place_id
                               AND other.business_number <> b.business_number
                               AND other.registration_status = 'approved') AS place_taken
                FROM businesses b JOIN members m ON m.id = b.applicant_id
                LEFT JOIN places p ON p.id = b.place_id
                LEFT JOIN business_documents d ON d.business_number = b.business_number
                WHERE b.business_number = ?
                """, (row, index) -> {
                    var placeId = row.getObject("place_id", UUID.class);
                    var place = placeId == null ? null : new PlaceLinks.LinkedPlace(placeId, row.getString("place_name"),
                            row.getString("road_address"), row.getString("lot_address"), row.getString("place_phone"),
                            row.getBoolean("place_operating"));
                    var name = row.getString("name");
                    var phone = row.getString("contact_phone");
                    var address = row.getString("address");
                    return new ApplicationDetail(row.getString("business_number"), name,
                            splitCategories(row.getString("categories")), row.getString("registration_status"),
                            row.getString("representative_name"), row.getObject("opening_date", LocalDate.class),
                            phone, address, row.getString("email"), row.getString("rejection_reason"), place,
                            place == null ? null : PlaceLinks.match(name, address, phone, place),
                            place != null && row.getBoolean("place_taken"),
                            row.getString("document_name") == null ? null : new DocumentInfo(
                                    row.getString("document_name"), row.getString("document_type"),
                                    row.getInt("document_size")));
                },
                businessNumber).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    /** 가입 때 올린 사업자등록증을 브라우저에서 바로 연다. 저장하거나 캐시하지 않게 한다. */
    @GetMapping("/{businessNumber}/document")
    ResponseEntity<byte[]> document(@PathVariable("businessNumber") String businessNumber) {
        if (!visible(businessNumber)) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return database.query("SELECT content_type, data FROM business_documents WHERE business_number = ?",
                        (row, n) -> ResponseEntity.ok()
                                .contentType(MediaType.parseMediaType(row.getString("content_type")))
                                .cacheControl(CacheControl.noStore())
                                .header(HttpHeaders.CONTENT_DISPOSITION, "inline")
                                .header("X-Content-Type-Options", "nosniff")
                                .body(row.getBytes("data")), businessNumber)
                .stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    @PostMapping(value = "/{businessNumber}/decision", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    void decide(@PathVariable("businessNumber") String businessNumber, @RequestBody Decision decision,
            @AuthenticationPrincipal OperatorPrincipal operator) {
        var status = decision.status();
        var reason = decision.reason() == null ? "" : decision.reason().strip();
        if (!"approved".equals(status) && !"rejected".equals(status)
                || "rejected".equals(status) && (reason.isEmpty() || reason.length() > 500)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }

        // 승인하면 가입 때 고른 병원과 연결된다. 그사이 같은 병원을 다른 업체가 먼저 승인받았으면 막는다.
        if ("approved".equals(status)) {
            var taken = database.queryForObject("""
                    SELECT COUNT(*) FROM businesses mine JOIN businesses other ON other.place_id = mine.place_id
                    WHERE mine.business_number = ? AND other.business_number <> mine.business_number
                      AND other.registration_status = 'approved'
                    """, Integer.class, businessNumber);
            if (taken != null && taken > 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "place_already_linked");
            }
        }

        if (database.update("""
                UPDATE businesses SET registration_status = ?, rejection_reason = ?,
                                      reviewed_by_operator = ?, reviewed_at = CURRENT_TIMESTAMP
                WHERE business_number = ? AND registration_status = 'pending_review'
                """, status, "rejected".equals(status) ? reason : null, operator.id(), businessNumber) == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }

        // 공공데이터 목록에 없는 동물병원(사업자등록증으로 확인)은 펫생이 병원을 직접 올려 업체 찾기에 바로 나오게 한다.
        if ("approved".equals(status)) {
            var unlisted = database.query("""
                    SELECT name, address, contact_phone, categories FROM businesses
                    WHERE business_number = ? AND place_id IS NULL
                    """, (row, n) -> new String[] {row.getString("name"), row.getString("address"),
                    row.getString("contact_phone"), row.getString("categories")}, businessNumber);
            for (var business : unlisted) {
                if (!splitCategories(business[3]).contains("hospital")) continue;
                var placeId = PetsaengPlaces.create(database, businessNumber, business[0], business[1], business[2],
                        decision.latitude(), decision.longitude());
                database.update("UPDATE businesses SET place_id = ? WHERE business_number = ?", placeId, businessNumber);
            }
        }
    }

    private static List<String> splitCategories(String categories) {
        return List.of(categories.split(","));
    }

    /**
     * @param latitude 목록에 없는 병원을 승인할 때 운영자 화면이 주소로 찾은 좌표. 못 찾았으면 null
     */
    record Decision(String status, String reason, Double latitude, Double longitude) {

        Decision(String status, String reason) {
            this(status, reason, null, null);
        }
    }
    record ApplicationSummary(String businessNumber, String name, List<String> categories, String status) {}
    /**
     * @param place 동물병원이 가입할 때 고른 공공데이터 병원. 목록에 없다고 했거나 병원이 아니면 null
     * @param placeMatch 이름·주소·전화번호가 맞아 보이는지(참고용)
     * @param placeTakenByOther 그 병원이 이미 다른 업체와 승인돼 연결돼 있는지. 그러면 승인할 수 없다
     * @param document 가입 때 올린 사업자등록증. 없으면 null
     */
    record ApplicationDetail(String businessNumber, String name, List<String> categories, String status,
            String representativeName, LocalDate openingDate, String contactPhone, String address,
            String applicantEmail, String rejectionReason, PlaceLinks.LinkedPlace place, PlaceLinks.Match placeMatch,
            boolean placeTakenByOther, DocumentInfo document) {}

    /** 가입 때 올린 사업자등록증. 내용은 GET /{businessNumber}/document로 본다 */
    record DocumentInfo(String fileName, String contentType, int sizeBytes) {}
}
