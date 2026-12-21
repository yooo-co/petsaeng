-- 예약을 받는 틀. 업체가 정하지 않았으면 30분 단위, 한 칸에 1건으로 본다(행이 없으면 기본값).
-- 지금은 시간 단위로 받는 병원에만 쓴다(호텔·유치원은 하루 단위 정원이라 나중에 따로).
CREATE TABLE IF NOT EXISTS reservation_settings (
    business_number VARCHAR(10) PRIMARY KEY REFERENCES businesses(business_number),
    -- 한 칸의 길이(분). 15, 20, 30, 60 중 하나
    slot_minutes SMALLINT NOT NULL DEFAULT 30 CHECK (slot_minutes IN (15, 20, 30, 60)),
    -- 한 칸에 받을 수 있는 예약 수(예: 진료하는 의사 수)
    capacity SMALLINT NOT NULL DEFAULT 1 CHECK (capacity BETWEEN 1 AND 20),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);

-- 업체가 예약을 받지 않기로 막은 시간(휴진, 수술 등). 한국 시간 기준 [starts_at, ends_at)
CREATE TABLE IF NOT EXISTS reservation_blocks (
    id UUID PRIMARY KEY,
    business_number VARCHAR(10) NOT NULL REFERENCES businesses(business_number),
    starts_at TIMESTAMP NOT NULL,
    ends_at TIMESTAMP NOT NULL,
    note VARCHAR(100),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CHECK (ends_at > starts_at)
);

CREATE INDEX IF NOT EXISTS reservation_blocks_business_time ON reservation_blocks (business_number, starts_at);
