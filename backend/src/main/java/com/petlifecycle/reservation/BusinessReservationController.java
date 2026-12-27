package com.petlifecycle.reservation;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.petlifecycle.security.MemberPrincipal;

/**
 * 업체의 예약 관리: 펫생 예약 요청을 확정·거절하고, 전화·네이버 등으로 받은 예약을 직접 추가해 한곳에서 본다.
 * 승인된 업체의 신청 계정만 쓸 수 있다.
 */
@RestController
@RequestMapping("/api/me/businesses/{businessNumber}/reservations")
class BusinessReservationController {

    private final JdbcTemplate database;
    private final ReservationRepository reservations;
    private final ReservationEvents events;
    private final ReservationSlots slots;
    private final PetSharing sharing;

    BusinessReservationController(JdbcTemplate database, ReservationRepository reservations, ReservationEvents events,
            ReservationSlots slots, PetSharing sharing) {
        this.database = database;
        this.reservations = reservations;
        this.events = events;
        this.slots = slots;
        this.sharing = sharing;
    }

    /**
     * @param view new(신규 예약 요청: 처음 들어온 요청), changes(변경 요청: 보호자가 시각을 바꿔 다시 확인을 기다리는 것),
     *     requested(둘 다. 아직 시각이 오지 않았고 업체가 답할 차례인 것),
     *     upcoming(다가오는 확정 예약과, 업체가 시각을 바꿔 보호자 수락을 기다리는 예약),
     *     past(지난 예약, 응답 없이 시각이 지난 요청, 거절·취소)
     * @param date 이 날짜(한국)의 예약만. 없으면 전체
     * @param from 이날(포함)부터 잡힌 예약만(지난·취소의 기간 보기). date가 있으면 무시한다
     * @param to 이날(포함)까지 잡힌 예약만
     */
    @GetMapping
    List<Reservation> list(@PathVariable("businessNumber") String businessNumber, @RequestParam(name = "view", defaultValue = "upcoming") String view,
            @RequestParam(name = "date", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @AuthenticationPrincipal MemberPrincipal member) {
        owned(businessNumber, member);
        var now = ReservationRepository.now();
        if (date != null) {
            from = date;
            to = date;
        }
        if (from != null && to != null && to.isBefore(from)) throw ReservationKind.invalid("기간을 확인해 주세요.");
        var dateFilter = (from == null ? "" : " AND r.starts_at >= ?") + (to == null ? "" : " AND r.starts_at < ?");
        var args = new java.util.ArrayList<Object>(List.of(businessNumber));
        String where = switch (view) {
            case "requested" -> {
                args.add(now);
                yield "r.business_number = ? AND r.status = 'requested' AND r.starts_at > ? AND (r.changed_by IS NULL OR r.changed_by <> 'business')";
            }
            case "new" -> {
                args.add(now);
                yield "r.business_number = ? AND r.status = 'requested' AND r.starts_at > ? AND r.changed_by IS NULL";
            }
            case "changes" -> {
                args.add(now);
                yield "r.business_number = ? AND r.status = 'requested' AND r.starts_at > ? AND r.changed_by = 'guardian'";
            }
            case "upcoming" -> {
                args.add(now.toLocalDate().atStartOfDay());
                yield "r.business_number = ? AND (r.status = 'confirmed' OR r.status = 'requested' AND r.changed_by = 'business')"
                        + " AND r.starts_at >= ?";
            }
            case "past" -> {
                args.add(now);
                yield "r.business_number = ? AND (r.status IN ('declined', 'canceled') OR r.starts_at < ?)";
            }
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        };
        if (from != null) args.add(from.atStartOfDay());
        if (to != null) args.add(to.plusDays(1).atStartOfDay());
        var order = view.equals("past") ? " ORDER BY r.starts_at DESC LIMIT 300" : " ORDER BY r.starts_at";
        return reservations.query(where + dateFilter + order, args.toArray());
    }

    /**
     * 업체 홈에 보여 줄 요약
     *
     * @param requested 확인을 기다리는 요청 수(신규 + 변경)
     * @param newRequests 처음 들어온 예약 요청 수
     * @param changeRequests 보호자가 시각을 바꿔 다시 확인을 기다리는 요청 수
     * @param today 오늘(한국) 확정 예약
     * @param recentGuardianCancels 최근 하루 동안 보호자가 취소한 예약 수(업체가 놓치지 않게 알린다)
     * @param toRecord 다녀갔는데 아직 방문 기록을 보내지 않은 예약 수(지금 보낼 수 있는 것만)
     */
    record Summary(int requested, int newRequests, int changeRequests, List<Reservation> today, int upcoming,
            int recentGuardianCancels, int toRecord) {}

    /**
     * 예약 소식 연결(SSE). 보호자가 요청·변경·취소하면 'reservation' 이벤트가 온다.
     * 같은 업체 화면을 여러 개 열었을 때 한쪽에서 처리한 것도 다른 화면에 알린다.
     */
    @GetMapping(value = "/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    SseEmitter events(@PathVariable("businessNumber") String businessNumber,
            @AuthenticationPrincipal MemberPrincipal member) {
        owned(businessNumber, member);
        return events.subscribe(businessNumber);
    }

    @GetMapping("/summary")
    Summary summary(@PathVariable("businessNumber") String businessNumber, @AuthenticationPrincipal MemberPrincipal member) {
        owned(businessNumber, member);
        var now = ReservationRepository.now();
        var today = now.toLocalDate();
        var newRequests = database.queryForObject(
                "SELECT COUNT(*) FROM reservations r WHERE r.business_number = ? AND r.status = 'requested' AND r.starts_at > ?"
                        + " AND r.changed_by IS NULL",
                Integer.class, businessNumber, now);
        var changeRequests = database.queryForObject(
                "SELECT COUNT(*) FROM reservations r WHERE r.business_number = ? AND r.status = 'requested' AND r.starts_at > ?"
                        + " AND r.changed_by = 'guardian'",
                Integer.class, businessNumber, now);
        int fresh = newRequests == null ? 0 : newRequests;
        int changes = changeRequests == null ? 0 : changeRequests;
        var recentCancels = database.queryForObject("""
                SELECT COUNT(*) FROM reservations
                WHERE business_number = ? AND status = 'canceled' AND canceled_by = 'guardian' AND updated_at >= ?
                """, Integer.class, businessNumber, java.sql.Timestamp.from(java.time.Instant.now().minus(java.time.Duration.ofDays(1))));
        var upcoming = database.queryForObject("""
                SELECT COUNT(*) FROM reservations WHERE business_number = ? AND status = 'confirmed' AND starts_at >= ?
                """, Integer.class, businessNumber, today.plusDays(1).atStartOfDay());
        var todays = reservations.query("""
                r.business_number = ? AND r.status = 'confirmed' AND r.starts_at >= ? AND r.starts_at < ?
                ORDER BY r.starts_at
                """, businessNumber, today.atStartOfDay(), today.plusDays(1).atStartOfDay());
        var toRecord = reservations.query("""
                r.business_number = ? AND r.source = 'petsaeng' AND r.status = 'confirmed' AND r.starts_at >= ? AND r.starts_at <= ?
                """, businessNumber, today.minusDays(VisitRecordController.DAYS_AFTER_VISIT).atStartOfDay(), now).stream()
                .filter(visit -> visit.canRecord() && visit.visitRecords() == 0).count();
        return new Summary(fresh + changes, fresh, changes, todays, upcoming == null ? 0 : upcoming,
                recentCancels == null ? 0 : recentCancels, (int) toRecord);
    }

    /** 전화·네이버·방문 등으로 받은 예약. 업체가 받은 것이라 바로 확정 상태다. */
    /** @param petSpecies 반려동물 종(꼭). 업체는 모든 종을 넣을 수 있고, other면 petSpeciesNote에 어떤 동물인지 적는다 */
    record ManualReservation(String source, LocalDateTime startsAt, LocalDateTime endsAt, String serviceName,
            String customerName, String customerPhone, String petName, String note, String petSpecies,
            String petSpeciesNote) {

        /** 강아지 */
        ManualReservation(String source, LocalDateTime startsAt, LocalDateTime endsAt, String serviceName,
                String customerName, String customerPhone, String petName, String note) {
            this(source, startsAt, endsAt, serviceName, customerName, customerPhone, petName, note, "dog", null);
        }
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    Reservation add(@PathVariable("businessNumber") String businessNumber, @RequestBody ManualReservation input,
            @AuthenticationPrincipal MemberPrincipal member) {
        var kind = owned(businessNumber, member);
        if (input == null || input.source() == null || "petsaeng".equals(input.source())
                || !ReservationKind.SOURCES.contains(input.source())) {
            throw ReservationKind.invalid("예약 경로를 골라 주세요.");
        }
        kind.checkTimes(input.startsAt(), input.endsAt());
        var now = ReservationRepository.now();
        if (input.startsAt().isBefore(now.minusDays(30)) || input.startsAt().isAfter(now.plusDays(365))) {
            throw ReservationKind.invalid("예약 시각을 확인해 주세요.");
        }
        var name = GuardianReservationController.clean(input.customerName(), 50);
        if (name == null) throw ReservationKind.invalid("보호자 이름을 넣어 주세요.");
        var choice = PetSpecies.check(input.petSpecies(), input.petSpeciesNote(), null);
        // 업체가 직접 넣을 때는 운영시간 밖도 허용하지만, 다 찬 칸·막은 시간은 막는다.
        slots.check(businessNumber, kind.category(), input.startsAt(), null, false);
        var made = reservations.insert(new ReservationRepository.NewReservation(businessNumber, kind.category(),
                input.source(), "confirmed", input.startsAt(), input.endsAt(),
                kind.service(input.serviceName()), null, null, name,
                GuardianReservationController.clean(input.customerPhone(), 30),
                GuardianReservationController.clean(input.petName(), 60),
                GuardianReservationController.clean(input.note(), 500), choice, null));
        events.publish(businessNumber, "updated");
        return made;
    }

    /**
     * @param startsAt 다른 시각으로 확정할 때만(보호자와 통화해 바꾼 경우). 아니면 null
     * @param note 보호자에게 남기는 말. 거절할 때는 꼭 쓴다
     * @param agreed 보호자와 통화 등으로 이미 정한 시각이면 true: 보호자 수락 없이 바로 확정한다.
     *     시각을 바꿀 때만 보내므로 없을 수 있다(boolean이면 값이 빠진 확정·거절·취소 요청을 읽지 못한다)
     */
    record Decision(LocalDateTime startsAt, LocalDateTime endsAt, String note, Boolean agreed) {
        Decision(LocalDateTime startsAt, LocalDateTime endsAt, String note) {
            this(startsAt, endsAt, note, false);
        }
    }

    @PostMapping("/{id}/confirm")
    @Transactional
    Reservation confirm(@PathVariable("businessNumber") String businessNumber, @PathVariable("id") UUID id,
            @RequestBody(required = false) Decision decision, @AuthenticationPrincipal MemberPrincipal member) {
        var kind = owned(businessNumber, member);
        var current = reservations.find(id);
        if (!current.businessNumber().equals(businessNumber)) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        if ("requested".equals(current.status()) && "business".equals(current.changedBy())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "바꾼 시각을 보호자가 확인하고 있어요.");
        }
        if (decision != null && decision.startsAt() != null) {
            kind.checkTimes(decision.startsAt(), decision.endsAt());
            if (!decision.startsAt().equals(current.startsAt())
                    || !java.util.Objects.equals(decision.endsAt(), current.endsAt())) {
                // 다른 시각이면 보호자에게 제안한다(보호자가 수락해야 확정). 이미 정한 시각이면 바로 확정한다.
                return propose(businessNumber, kind, id, decision, List.of("requested"));
            }
        }
        reservations.transition(id, businessNumber, List.of("requested"), "confirmed",
                note(decision, false), null, null);
        events.publish(businessNumber, "updated");
        events.publishToMembers(reservations.watchers(id), "confirmed");
        return reservations.find(id);
    }

    /**
     * 확인 중이거나 확정된 예약의 시각을 업체가 바꾼다. 보통은 보호자에게 제안한다:
     * 보호자가 수락하면 확정되고, 그때까지는 '확인 중'(changed_by = business)으로 둔다.
     * 보호자와 이미 정한 시각(agreed)이거나 업체가 직접 넣은 예약(전화·네이버 등, 펫생 보호자가 없다)이면 바로 확정한다.
     */
    @PostMapping("/{id}/reschedule")
    @Transactional
    Reservation reschedule(@PathVariable("businessNumber") String businessNumber, @PathVariable("id") UUID id,
            @RequestBody Decision decision, @AuthenticationPrincipal MemberPrincipal member) {
        var kind = owned(businessNumber, member);
        if (decision == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        kind.checkTimes(decision.startsAt(), decision.endsAt());
        if (!decision.startsAt().isAfter(ReservationRepository.now())) {
            throw ReservationKind.invalid("지난 시각으로는 바꿀 수 없어요.");
        }
        return propose(businessNumber, kind, id, decision, List.of("requested", "confirmed"));
    }

    private Reservation propose(String businessNumber, ReservationKind kind, UUID id, Decision decision,
            List<String> from) {
        slots.check(businessNumber, kind.category(), decision.startsAt(), id, false);
        var direct = Boolean.TRUE.equals(decision.agreed()) || !"petsaeng".equals(reservations.find(id).source());
        reservations.transition(id, businessNumber, from, direct ? "confirmed" : "requested", note(decision, false), null,
                new LocalDateTime[] {decision.startsAt(), decision.endsAt()});
        events.publish(businessNumber, "updated");
        events.publishToMembers(reservations.watchers(id), direct ? "confirmed" : "proposed");
        return reservations.find(id);
    }

    @PostMapping("/{id}/decline")
    Reservation decline(@PathVariable("businessNumber") String businessNumber, @PathVariable("id") UUID id, @RequestBody Decision decision,
            @AuthenticationPrincipal MemberPrincipal member) {
        owned(businessNumber, member);
        reservations.transition(id, businessNumber, List.of("requested"), "declined", note(decision, true), null, null);
        events.publish(businessNumber, "updated");
        events.publishToMembers(reservations.watchers(id), "declined");
        return reservations.find(id);
    }

    /** 확정된 예약을 업체 사정으로 취소한다. */
    @PostMapping("/{id}/cancel")
    Reservation cancel(@PathVariable("businessNumber") String businessNumber, @PathVariable("id") UUID id,
            @RequestBody(required = false) Decision decision, @AuthenticationPrincipal MemberPrincipal member) {
        owned(businessNumber, member);
        reservations.transition(id, businessNumber, List.of("confirmed"), "canceled", note(decision, false),
                "business", null);
        events.publish(businessNumber, "updated");
        events.publishToMembers(reservations.watchers(id), "canceled");
        return reservations.find(id);
    }

    /** 보호자가 보여 주기로 한 반려동물 정보. 볼 수 없는 때(취소, 기간 지남, 공유 멈춤)면 404 */
    @GetMapping("/{id}/pet")
    PetSharing.PetInfo pet(@PathVariable("businessNumber") String businessNumber, @PathVariable("id") UUID id,
            @AuthenticationPrincipal MemberPrincipal member) {
        return sharing.read(ownReservation(businessNumber, id, member));
    }

    @GetMapping("/{id}/pet/photo")
    ResponseEntity<byte[]> petPhoto(@PathVariable("businessNumber") String businessNumber, @PathVariable("id") UUID id,
            @AuthenticationPrincipal MemberPrincipal member) {
        var photo = sharing.photo(ownReservation(businessNumber, id, member));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .contentType(MediaType.parseMediaType(photo.contentType())).body(photo.data());
    }

    private Reservation ownReservation(String businessNumber, UUID id, MemberPrincipal member) {
        return reservations.ofBusiness(businessNumber, id, member.id());
    }

    private static String note(Decision decision, boolean required) {
        var note = decision == null ? null : GuardianReservationController.clean(decision.note(), 500);
        if (required && note == null) throw ReservationKind.invalid("보호자에게 보낼 사유를 써 주세요.");
        return note;
    }

    /**
     * 하루의 예약 칸(예약 추가·다른 시각 제안 화면에서 고를 시각)
     *
     * @param exclude 시각을 바꾸는 예약. 자기 자리는 빈 것으로 본다
     */
    @GetMapping("/availability")
    ReservationSlots.Availability availability(@PathVariable("businessNumber") String businessNumber,
            @RequestParam("date") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(name = "exclude", required = false) UUID exclude,
            @AuthenticationPrincipal MemberPrincipal member) {
        var kind = owned(businessNumber, member);
        if (!ReservationSlots.applies(kind.category())) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return slots.day(businessNumber, date, exclude);
    }

    /**
     * 예약 받는 틀
     *
     * @param slotMinutes 한 칸의 길이(15, 20, 30, 60분)
     * @param capacity 한 칸에 받을 수 있는 예약 수(1~20)
     */
    record SettingsInput(int slotMinutes, int capacity) {}

    @GetMapping("/settings")
    ReservationSlots.Settings settings(@PathVariable("businessNumber") String businessNumber,
            @AuthenticationPrincipal MemberPrincipal member) {
        owned(businessNumber, member);
        return slots.settings(businessNumber);
    }

    @PutMapping("/settings")
    ReservationSlots.Settings saveSettings(@PathVariable("businessNumber") String businessNumber,
            @RequestBody SettingsInput input, @AuthenticationPrincipal MemberPrincipal member) {
        owned(businessNumber, member);
        if (input == null || !List.of(15, 20, 30, 60).contains(input.slotMinutes())) {
            throw ReservationKind.invalid("예약 단위를 골라 주세요.");
        }
        if (input.capacity() < 1 || input.capacity() > 20) throw ReservationKind.invalid("한 칸에 1~20건까지 받을 수 있어요.");
        var now = Timestamp.from(Instant.now());
        var updated = database.update("""
                UPDATE reservation_settings SET slot_minutes = ?, capacity = ?, updated_at = ? WHERE business_number = ?
                """, input.slotMinutes(), input.capacity(), now, businessNumber);
        if (updated == 0) {
            database.update("""
                    INSERT INTO reservation_settings (business_number, slot_minutes, capacity, updated_at)
                    VALUES (?, ?, ?, ?)
                    """, businessNumber, input.slotMinutes(), input.capacity(), now);
        }
        return slots.settings(businessNumber);
    }

    /** 예약을 받지 않기로 막은 시간. [startsAt, endsAt) */
    record Block(UUID id, LocalDateTime startsAt, LocalDateTime endsAt, String note) {}

    record BlockInput(LocalDateTime startsAt, LocalDateTime endsAt, String note) {}

    /**
     * 휴진(막은 시간), 이른 것부터.
     *
     * @param from 이날부터(포함). to와 함께 주면 그 기간과 겹치는 것(진료 일정 달력). 없으면 아직 끝나지 않은 것
     * @param to 이날까지(포함)
     */
    @GetMapping("/blocks")
    List<Block> blocks(@PathVariable("businessNumber") String businessNumber,
            @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @AuthenticationPrincipal MemberPrincipal member) {
        owned(businessNumber, member);
        if (from != null && to != null) {
            if (to.isBefore(from) || to.isAfter(from.plusDays(62))) throw ReservationKind.invalid("기간을 확인해 주세요.");
            return database.query("""
                    SELECT id, starts_at, ends_at, note FROM reservation_blocks
                    WHERE business_number = ? AND starts_at < ? AND ends_at > ? ORDER BY starts_at
                    """, BLOCK, businessNumber, to.plusDays(1).atStartOfDay(), from.atStartOfDay());
        }
        return database.query("""
                SELECT id, starts_at, ends_at, note FROM reservation_blocks
                WHERE business_number = ? AND ends_at > ? ORDER BY starts_at LIMIT 100
                """, BLOCK, businessNumber, ReservationRepository.now());
    }

    private static final org.springframework.jdbc.core.RowMapper<Block> BLOCK = (row, n) -> new Block(
            row.getObject("id", UUID.class), row.getObject("starts_at", LocalDateTime.class),
            row.getObject("ends_at", LocalDateTime.class), row.getString("note"));

    /**
     * 하루의 휴진을 한 번에 정한다(진료 일정 달력에서 고르고 [저장]).
     *
     * @param wholeDay 하루 종일 휴진
     * @param times 휴진할 칸의 시작 시각("HH:mm"). 이어진 칸은 한 구간으로 합친다. wholeDay면 무시한다
     * @param note 그날 메모(예: 원장님 학회)
     */
    record DayClosure(boolean wholeDay, List<java.time.LocalTime> times, String note) {}

    @PutMapping("/blocks/days/{date}")
    @Transactional
    List<Block> saveDay(@PathVariable("businessNumber") String businessNumber,
            @PathVariable("date") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestBody DayClosure input, @AuthenticationPrincipal MemberPrincipal member) {
        owned(businessNumber, member);
        if (input == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        var today = ReservationRepository.now().toLocalDate();
        if (date.isBefore(today) || date.isAfter(today.plusDays(365))) throw ReservationKind.invalid("날짜를 확인해 주세요.");
        var note = GuardianReservationController.clean(input.note(), 100);
        var start = date.atStartOfDay();
        var end = date.plusDays(1).atStartOfDay();
        // 그날 안에 있는 휴진을 지우고 다시 넣는다. 여러 날에 걸친 휴진은 그대로 둔다.
        database.update("DELETE FROM reservation_blocks WHERE business_number = ? AND starts_at >= ? AND ends_at <= ?",
                businessNumber, start, end);
        var ranges = new java.util.ArrayList<LocalDateTime[]>();
        if (input.wholeDay()) {
            ranges.add(new LocalDateTime[] {start, end});
        } else if (input.times() != null) {
            var minutes = slots.settings(businessNumber).slotMinutes();
            var sorted = input.times().stream().filter(java.util.Objects::nonNull).distinct().sorted().toList();
            for (var time : sorted) {
                var from = date.atTime(time);
                var to = from.plusMinutes(minutes);
                if (to.isAfter(end)) to = end;
                var last = ranges.isEmpty() ? null : ranges.getLast();
                if (last != null && !last[1].isBefore(from)) last[1] = to.isAfter(last[1]) ? to : last[1];
                else ranges.add(new LocalDateTime[] {from, to});
            }
        }
        var now = Timestamp.from(Instant.now());
        for (var range : ranges) {
            database.update("""
                    INSERT INTO reservation_blocks (id, business_number, starts_at, ends_at, note, created_at)
                    VALUES (?, ?, ?, ?, ?, ?)
                    """, UUID.randomUUID(), businessNumber, range[0], range[1], note, now);
        }
        events.publish(businessNumber, "updated");
        return database.query("""
                SELECT id, starts_at, ends_at, note FROM reservation_blocks
                WHERE business_number = ? AND starts_at < ? AND ends_at > ? ORDER BY starts_at
                """, BLOCK, businessNumber, end, start);
    }

    /** 시간을 막는다. 이미 들어온 예약은 그대로 두고, 새 요청만 받지 않는다. */
    @PostMapping("/blocks")
    @ResponseStatus(HttpStatus.CREATED)
    Block addBlock(@PathVariable("businessNumber") String businessNumber, @RequestBody BlockInput input,
            @AuthenticationPrincipal MemberPrincipal member) {
        owned(businessNumber, member);
        if (input == null || input.startsAt() == null || input.endsAt() == null) {
            throw ReservationKind.invalid("막을 날짜와 시간을 넣어 주세요.");
        }
        if (!input.endsAt().isAfter(input.startsAt())) throw ReservationKind.invalid("끝나는 시각이 시작보다 늦어야 해요.");
        if (input.endsAt().isAfter(input.startsAt().plusDays(31))) {
            throw ReservationKind.invalid("한 번에 31일까지 막을 수 있어요.");
        }
        if (!input.endsAt().isAfter(ReservationRepository.now())) throw ReservationKind.invalid("이미 지난 시간이에요.");
        var block = new Block(UUID.randomUUID(), input.startsAt(), input.endsAt(),
                GuardianReservationController.clean(input.note(), 100));
        database.update("""
                INSERT INTO reservation_blocks (id, business_number, starts_at, ends_at, note, created_at)
                VALUES (?, ?, ?, ?, ?, ?)
                """, block.id(), businessNumber, block.startsAt(), block.endsAt(), block.note(),
                Timestamp.from(Instant.now()));
        events.publish(businessNumber, "updated");
        return block;
    }

    @DeleteMapping("/blocks/{blockId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteBlock(@PathVariable("businessNumber") String businessNumber, @PathVariable("blockId") UUID blockId,
            @AuthenticationPrincipal MemberPrincipal member) {
        owned(businessNumber, member);
        if (database.update("DELETE FROM reservation_blocks WHERE id = ? AND business_number = ?", blockId,
                businessNumber) == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        events.publish(businessNumber, "updated");
    }

    /** 내가 신청해 승인받은 업체의 예약 규칙. 아니면 404 */
    private ReservationKind owned(String businessNumber, MemberPrincipal member) {
        var categories = database.query("""
                SELECT categories FROM businesses
                WHERE business_number = ? AND applicant_id = ? AND registration_status = 'approved'
                """, (row, n) -> row.getString("categories"), businessNumber, member.id()).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return ReservationKind.of(List.of(categories.split(",")));
    }
}
