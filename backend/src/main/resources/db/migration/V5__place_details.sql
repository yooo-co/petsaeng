-- 업체 운영 정보. 공공데이터에는 없어서 운영자가 확인해 넣거나, 나중에 가입 업체가 직접 고친다.
-- 이 행이 없으면 "운영 정보 없음"이다.
CREATE TABLE IF NOT EXISTS place_details (
    place_id UUID PRIMARY KEY REFERENCES places(id),
    open_24_hours BOOLEAN NOT NULL DEFAULT FALSE,
    night_care BOOLEAN NOT NULL DEFAULT FALSE,
    emergency BOOLEAN NOT NULL DEFAULT FALSE,
    note VARCHAR(500),
    -- operator: 운영자가 확인함, business: 업체가 직접 입력함
    source VARCHAR(20) NOT NULL CHECK (source IN ('operator', 'business')),
    verified_on DATE NOT NULL,
    updated_by UUID NOT NULL REFERENCES members(id),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);

-- 요일별 운영시간. 행이 없는 요일은 휴무다. day_of_week는 ISO(월=1 … 일=7).
-- closes가 opens보다 이르면 자정을 넘겨 다음 날 그 시각에 닫는다(예: 10:00~02:00).
CREATE TABLE IF NOT EXISTS place_hours (
    place_id UUID NOT NULL REFERENCES place_details(place_id) ON DELETE CASCADE,
    day_of_week SMALLINT NOT NULL CHECK (day_of_week BETWEEN 1 AND 7),
    opens TIME NOT NULL,
    closes TIME NOT NULL,
    break_starts TIME,
    break_ends TIME,
    PRIMARY KEY (place_id, day_of_week)
);
