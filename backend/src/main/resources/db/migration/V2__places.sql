-- 업체 찾기: 공공데이터 등에서 모은 반려동물 관련 업체.
-- 업종(category)으로 구분해서 병원부터 시작하고 미용실·호텔·유치원을 같은 테이블에 추가한다.
CREATE TABLE IF NOT EXISTS places (
    id UUID PRIMARY KEY,
    category VARCHAR(20) NOT NULL CHECK (category IN ('hospital', 'grooming', 'hotel', 'daycare')),
    source VARCHAR(40) NOT NULL,
    source_id VARCHAR(60) NOT NULL,
    name VARCHAR(200) NOT NULL,
    road_address VARCHAR(300),
    lot_address VARCHAR(300),
    zip_code VARCHAR(10),
    phone VARCHAR(40),
    latitude DOUBLE PRECISION,
    longitude DOUBLE PRECISION,
    operating BOOLEAN NOT NULL,
    status_name VARCHAR(60),
    licensed_on DATE,
    source_updated_at TIMESTAMP,
    synced_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT places_source_unique UNIQUE (source, source_id)
);

CREATE INDEX IF NOT EXISTS places_search ON places (category, operating, latitude, longitude);

-- 출처별 마지막 동기화 기록
CREATE TABLE IF NOT EXISTS place_sync_runs (
    source VARCHAR(40) PRIMARY KEY,
    finished_at TIMESTAMP WITH TIME ZONE NOT NULL,
    fetched INTEGER NOT NULL
);

-- 업체 가입 신청과 공공데이터 업체를 잇는다. 승인되면 지도에 "인증 업체"로 표시한다.
ALTER TABLE businesses ADD COLUMN IF NOT EXISTS place_id UUID;
ALTER TABLE businesses ADD CONSTRAINT businesses_place_fk FOREIGN KEY (place_id) REFERENCES places(id);
