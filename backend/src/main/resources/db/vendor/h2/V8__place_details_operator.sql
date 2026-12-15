-- 테스트용 H2는 매번 빈 DB에서 시작하므로 운영 정보 테이블을 운영자 기준으로 다시 만든다(PostgreSQL V8과 같은 결과).
DROP TABLE place_hours;
DROP TABLE place_details;

CREATE TABLE place_details (
    place_id UUID PRIMARY KEY REFERENCES places(id),
    open_24_hours BOOLEAN NOT NULL DEFAULT FALSE,
    night_care BOOLEAN NOT NULL DEFAULT FALSE,
    emergency BOOLEAN NOT NULL DEFAULT FALSE,
    note VARCHAR(500),
    source VARCHAR(20) NOT NULL CHECK (source IN ('operator', 'business')),
    verified_on DATE NOT NULL,
    updated_by UUID REFERENCES operators(id),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE TABLE place_hours (
    place_id UUID NOT NULL REFERENCES place_details(place_id) ON DELETE CASCADE,
    day_of_week SMALLINT NOT NULL CHECK (day_of_week BETWEEN 1 AND 7),
    opens TIME NOT NULL,
    closes TIME NOT NULL,
    break_starts TIME,
    break_ends TIME,
    PRIMARY KEY (place_id, day_of_week)
);
