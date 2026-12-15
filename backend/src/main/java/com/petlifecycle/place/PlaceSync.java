package com.petlifecycle.place;

import java.sql.Timestamp;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 공공데이터 동물병원 목록을 places 테이블로 옮긴다.
 *
 * <p>전국 약 1만 건을 페이지마다 받아 관리번호(MNG_NO)로 덮어쓴다. 서버가 한 페이지에 100건까지만 줘서
 * 한 번에 약 108번 호출한다. 하루 한도(500회) 안이며, 폐업·삭제도 그대로 반영된다.
 * 다 받지 못하면 저장하지 않고 다음 기회에 다시 받는다.
 */
@Service
public class PlaceSync {

    private static final Logger log = LoggerFactory.getLogger(PlaceSync.class);
    static final int PAGE_SIZE = 1000;
    /** 하루 호출 한도(500회) 안에서 서버 시작·새벽 동기화가 모두 돌 수 있게 한 번에 최대 200페이지까지만 받는다. */
    static final int MAX_PAGES = 200;

    private final AnimalHospitalClient hospitals;
    private final JdbcTemplate database;
    private final TransactionTemplate transaction;
    private final boolean enabled;

    PlaceSync(AnimalHospitalClient hospitals, JdbcTemplate database, TransactionTemplate transaction,
            @Value("${places.sync.enabled:true}") boolean enabled) {
        this.hospitals = hospitals;
        this.database = database;
        this.transaction = transaction;
        this.enabled = enabled;
    }

    /** 서버가 뜰 때 한 번도 받은 적이 없거나 하루가 지났으면 받는다. */
    @Async
    @EventListener(ApplicationReadyEvent.class)
    public void syncOnStartupIfStale() {
        fillMissingRegions();
        if (!enabled || !hospitals.configured()) {
            log.info("동물병원 동기화 건너뜀 (enabled={}, key={})", enabled, hospitals.configured());
            return;
        }
        var last = database.query("SELECT finished_at FROM place_sync_runs WHERE source = ?",
                (row, n) -> row.getObject("finished_at", OffsetDateTime.class), AnimalHospitalClient.SOURCE);
        if (!last.isEmpty() && last.getFirst().isAfter(OffsetDateTime.now().minusHours(20))) return;
        syncSafely();
    }

    /** 매일 새벽 4시 10분(한국 시간)에 받는다. 공공데이터는 2일 전 기준으로 하루 한 번 갱신된다. */
    @Scheduled(cron = "0 10 4 * * *", zone = "Asia/Seoul")
    public void nightly() {
        if (enabled && hospitals.configured()) syncSafely();
    }

    private void syncSafely() {
        try {
            var count = syncHospitals();
            log.info("동물병원 동기화 완료: {}건", count);
        } catch (RuntimeException exception) {
            log.warn("동물병원 동기화 실패: {}", exception.getMessage());
        }
    }

    /** 모든 페이지를 받아 저장하고 받은 건수를 돌려준다. */
    public int syncHospitals() {
        // 서버가 요청한 것보다 적게 줄 수 있어서(실제로 한 페이지 100건) 첫 페이지 크기로 페이지 수를 정한다.
        var all = new ArrayList<AnimalHospitalClient.Hospital>();
        var first = hospitals.fetch(1, PAGE_SIZE);
        all.addAll(first.hospitals());
        var perPage = Math.max(1, first.hospitals().size());
        var pages = Math.min(MAX_PAGES, (first.totalCount() + perPage - 1) / perPage);
        for (var page = 2; page <= pages; page++) {
            var next = hospitals.fetch(page, PAGE_SIZE).hospitals();
            if (next.isEmpty()) break;
            all.addAll(next);
        }
        if (all.size() < first.totalCount()) {
            throw new IllegalStateException("받은 건수가 모자람: " + all.size() + "/" + first.totalCount());
        }
        transaction.executeWithoutResult(status -> save(all));
        return all.size();
    }

    private void save(List<AnimalHospitalClient.Hospital> fetched) {
        var existing = new HashMap<String, UUID>();
        database.query("SELECT id, source_id FROM places WHERE source = ?",
                row -> { existing.put(row.getString("source_id"), row.getObject("id", UUID.class)); },
                AnimalHospitalClient.SOURCE);

        var now = Timestamp.from(java.time.Instant.now());
        var updates = new ArrayList<Object[]>();
        var inserts = new ArrayList<Object[]>();
        var seen = new HashMap<String, Boolean>();
        for (var hospital : fetched) {
            if (hospital.managementNumber() == null || hospital.name() == null) continue;
            if (seen.put(hospital.managementNumber(), true) != null) continue;
            Double lat = null;
            Double lng = null;
            if (hospital.x() != null && hospital.y() != null) {
                var point = KoreanTmCoordinates.toWgs84(hospital.x(), hospital.y());
                if (insideKorea(point)) {
                    lat = point.latitude();
                    lng = point.longitude();
                }
            }
            var region = Regions.of(hospital.roadAddress(), hospital.lotAddress());
            var values = new Object[] {hospital.name(), hospital.roadAddress(), hospital.lotAddress(),
                    hospital.zipCode(), hospital.phone(), lat, lng, hospital.operating(), hospital.statusName(),
                    hospital.licensedOn(), hospital.sourceUpdatedAt() == null ? null
                            : Timestamp.valueOf(hospital.sourceUpdatedAt()),
                    region == null ? null : region.region1(), region == null ? null : region.region2(), now};
            var id = existing.get(hospital.managementNumber());
            if (id == null) {
                var row = new Object[values.length + 3];
                row[0] = UUID.randomUUID();
                row[1] = AnimalHospitalClient.SOURCE;
                row[2] = hospital.managementNumber();
                System.arraycopy(values, 0, row, 3, values.length);
                inserts.add(row);
            } else {
                var row = new Object[values.length + 1];
                System.arraycopy(values, 0, row, 0, values.length);
                row[values.length] = id;
                updates.add(row);
            }
        }
        database.batchUpdate("""
                UPDATE places SET name = ?, road_address = ?, lot_address = ?, zip_code = ?, phone = ?,
                    latitude = ?, longitude = ?, operating = ?, status_name = ?, licensed_on = ?,
                    source_updated_at = ?, region_1 = ?, region_2 = ?, synced_at = ?
                WHERE id = ?
                """, updates);
        database.batchUpdate("""
                INSERT INTO places (id, source, source_id, category, name, road_address, lot_address, zip_code,
                    phone, latitude, longitude, operating, status_name, licensed_on, source_updated_at,
                    region_1, region_2, synced_at)
                VALUES (?, ?, ?, 'hospital', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, inserts);

        var changed = database.update("UPDATE place_sync_runs SET finished_at = ?, fetched = ? WHERE source = ?",
                now, fetched.size(), AnimalHospitalClient.SOURCE);
        if (changed == 0) {
            database.update("INSERT INTO place_sync_runs (source, finished_at, fetched) VALUES (?, ?, ?)",
                    AnimalHospitalClient.SOURCE, now, fetched.size());
        }
    }

    /** 지역 칸이 생기기 전에 받아 둔 업체의 시·도, 시·군·구를 주소로 채운다. */
    public int fillMissingRegions() {
        var updates = new ArrayList<Object[]>();
        database.query("SELECT id, road_address, lot_address FROM places WHERE region_1 IS NULL", row -> {
            var region = Regions.of(row.getString("road_address"), row.getString("lot_address"));
            if (region != null) {
                updates.add(new Object[] {region.region1(), region.region2(), row.getObject("id", UUID.class)});
            }
        });
        if (!updates.isEmpty()) {
            database.batchUpdate("UPDATE places SET region_1 = ?, region_2 = ? WHERE id = ?", updates);
            log.info("업체 지역 채움: {}건", updates.size());
        }
        return updates.size();
    }

    private static boolean insideKorea(KoreanTmCoordinates.LatLng point) {
        return point.latitude() > 32.5 && point.latitude() < 39 && point.longitude() > 124 && point.longitude() < 132;
    }
}
