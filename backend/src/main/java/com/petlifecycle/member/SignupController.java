package com.petlifecycle.member;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Locale;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import jakarta.servlet.http.HttpSession;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import com.petlifecycle.business.BusinessDocuments;
import com.petlifecycle.business.BusinessLookupController;
import com.petlifecycle.business.PlaceLinks;
import com.petlifecycle.common.Sha256;

@RestController
class SignupController {

    private static final Pattern EMAIL = Pattern.compile("[^\\s@]+@[^\\s@]+\\.[^\\s@]+");

    private final IdentityVerificationController identityVerification;
    private final JdbcTemplate database;
    private final PasswordEncoder passwords;

    SignupController(IdentityVerificationController identityVerification, JdbcTemplate database,
            PasswordEncoder passwords) {
        this.identityVerification = identityVerification;
        this.database = database;
        this.passwords = passwords;
    }

    @PostMapping(value = "/api/signup", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    void signup(@RequestBody SignupRequest request, HttpSession session) {
        create(request, null, session);
    }

    /**
     * 사업자등록증을 함께 올리는 업체 가입. request 부분은 JSON, businessRegistration 부분은 jpg·png·pdf 파일이다.
     * 공공데이터 목록에 없는 동물병원은 이 방식으로 가입해야 한다.
     */
    @PostMapping(value = "/api/signup", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    void signupWithDocument(@RequestPart("request") SignupRequest request,
            @RequestPart(value = "businessRegistration", required = false) MultipartFile businessRegistration,
            HttpSession session) {
        create(request, businessRegistration == null || businessRegistration.isEmpty() ? null
                : BusinessDocuments.read(businessRegistration), session);
    }

    private void create(SignupRequest request, BusinessDocuments.Document document, HttpSession session) {
        var email = normalizedEmail(request.email());
        var password = request.password();
        if (email == null || password == null || password.isBlank() || password.length() < 8 || password.length() > 128) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }

        var business = request.business() == null ? null : request.business().validated();
        if (document != null && business == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        // 공공데이터 목록에 없는 동물병원은 사업자등록증으로 확인한다.
        if (business != null && business.categories().contains("hospital") && business.placeId() == null
                && document == null) {
            throw new BusinessDocumentRequired();
        }

        synchronized (session) {
            if (business != null) {
                var identity = new BusinessLookupController.BusinessIdentity(
                        business.businessNumber(), business.representativeName(), business.openingDate());
                BusinessLookupController.requireVerified(identity, session);
                if (business.placeId() != null) PlaceLinks.requireLinkable(database, business.placeId());
            }
            var customer = identityVerification.findSignupCustomer(session);
            // 업체 등록은 대표자 본인 명의의 휴대폰으로 본인확인해야 한다.
            if (business != null && !isRepresentative(customer.name(), business.representativeName())) {
                throw new RepresentativeMismatch();
            }
            var ciHash = Sha256.hex(customer.ci());
            if (!database.queryForList("SELECT 1 FROM members WHERE ci_hash = ? AND delete_after IS NOT NULL", ciHash)
                    .isEmpty()) {
                throw new WithdrawnAccount();
            }
            var memberId = UUID.randomUUID();
            try {
                database.update("""
                        INSERT INTO members (id, email, password_hash, ci_hash, full_name, birth_date, phone_number)
                        VALUES (?, ?, ?, ?, ?, ?, ?)
                        """, memberId, email, passwords.encode(password), ciHash,
                        customer.name(), LocalDate.parse(customer.birthDate()), customer.phoneNumber());
                if (business != null) {
                    try {
                        database.update("""
                            INSERT INTO businesses (business_number, applicant_id, name, representative_name,
                                                    opening_date, contact_phone, address, categories, place_id)
                            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                            """, business.businessNumber(), memberId, business.name(),
                            business.representativeName(), business.openingDate(), business.contactPhone(),
                            business.address(), String.join(",", business.categories()), business.placeId());
                    } catch (DuplicateKeyException exception) {
                        throw new BusinessAlreadyRegistered();
                    }
                    if (document != null) BusinessDocuments.save(database, business.businessNumber(), document);
                }
            } catch (DuplicateKeyException exception) {
                throw new ResponseStatusException(HttpStatus.CONFLICT);
            } catch (DateTimeParseException exception) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT);
            }
            if (business != null) BusinessLookupController.clearVerification(session);
            session.removeAttribute(IdentityVerificationController.VERIFIED_FOR_SIGNUP);
        }
    }

    /** 저장하는 모양(소문자)으로 다듬은 이메일. 이메일이 아니면 null */
    static String normalizedEmail(String value) {
        var email = value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
        return email.length() <= 254 && EMAIL.matcher(email).matches() ? email : null;
    }

    /** 본인확인 이름이 대표자명(공동대표면 그중 한 명)과 같은지. 띄어쓰기와 대소문자는 무시한다. */
    static boolean isRepresentative(String verifiedName, String representativeName) {
        if (verifiedName == null || representativeName == null) return false;
        var name = compact(verifiedName);
        if (name.isEmpty()) return false;
        for (var candidate : representativeName.split("[,·/&]|\\s+외\\s*|\\s*및\\s*")) {
            if (compact(candidate).equals(name)) return true;
        }
        return false;
    }

    private static String compact(String name) {
        return name.replaceAll("\\s+", "").toLowerCase(java.util.Locale.ROOT);
    }

    @ExceptionHandler(RepresentativeMismatch.class)
    ResponseEntity<SignupError> representativeMismatch() {
        return ResponseEntity.badRequest().body(new SignupError("representative_mismatch"));
    }

    /** 탈퇴하고 보관 중인 회원이다. 새로 가입하는 대신 복구할 수 있다. */
    @ExceptionHandler(WithdrawnAccount.class)
    ResponseEntity<SignupError> withdrawnAccount() {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(new SignupError("withdrawn_account"));
    }

    @ExceptionHandler(BusinessAlreadyRegistered.class)
    ResponseEntity<SignupError> businessAlreadyRegistered() {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(new SignupError("business_already_registered"));
    }

    /** 가입할 때 고른 병원을 이미 다른 업체가 골랐다(심사 중이거나 승인됨). */
    @ExceptionHandler(PlaceLinks.PlaceAlreadyLinked.class)
    ResponseEntity<SignupError> placeAlreadyLinked() {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(new SignupError("place_already_linked"));
    }

    @ExceptionHandler(BusinessDocumentRequired.class)
    ResponseEntity<SignupError> businessDocumentRequired() {
        return ResponseEntity.badRequest().body(new SignupError("business_document_required"));
    }

    @ExceptionHandler(BusinessDocuments.InvalidDocument.class)
    ResponseEntity<SignupError> invalidDocument() {
        return ResponseEntity.badRequest().body(new SignupError("business_document_invalid"));
    }

    private static class WithdrawnAccount extends RuntimeException {}

    private static class BusinessAlreadyRegistered extends RuntimeException {}

    private static class RepresentativeMismatch extends RuntimeException {}

    private static class BusinessDocumentRequired extends RuntimeException {}

    record SignupError(String code) {}

    record SignupRequest(String email, String password, BusinessApplication business) {
        SignupRequest(String email, String password) {
            this(email, password, null);
        }
    }

    /**
     * @param placeId 동물병원이 공공데이터 목록에서 고른 자기 병원. 목록에 없으면(막 개업한 곳 등) 비워 둔다.
     */
    record BusinessApplication(String businessNumber, String name, String representativeName,
            LocalDate openingDate, String contactPhone, String address, List<String> categories, UUID placeId) {

        private static final Set<String> CATEGORIES = Set.of(
                "hospital", "grooming", "daycare", "hotel", "shop", "other");

        BusinessApplication validated() {
            if (openingDate == null || openingDate.isAfter(LocalDate.now())
                    // 업종은 하나만 고른다(동물병원이면 공공데이터 병원 연결과 짝이 맞아야 해서).
                    || categories == null || categories.size() != 1
                    || categories.stream().anyMatch(category -> category == null || !CATEGORIES.contains(category))
                    || placeId != null && !categories.contains("hospital")) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            }
            var phone = required(contactPhone, 30);
            if (!phone.matches("[+0-9() .-]+") || phone.replaceAll("[^0-9]", "").length() < 8) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            }
            return new BusinessApplication(BusinessLookupController.normalizeNumber(businessNumber),
                    required(name, 120), required(representativeName, 30), openingDate, phone,
                    required(address, 250), categories.stream().distinct().toList(), placeId);
        }

        private static String required(String value, int limit) {
            if (value == null || value.isBlank() || value.strip().length() > limit) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            }
            return value.strip();
        }
    }
}
