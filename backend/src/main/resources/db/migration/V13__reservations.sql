-- 예약. 펫생에서 보호자가 요청한 예약과, 업체가 전화·네이버 등으로 받아 직접 추가한 예약을 한곳에 둔다.
-- 병원뿐 아니라 미용·호텔·유치원도 같은 표를 쓰도록 업체(business_number)에 묶고, 시작·끝 시각과 서비스 이름을 둔다.
--   병원: starts_at(방문 시각)만, 호텔: starts_at(체크인)~ends_at(체크아웃), 미용: service_name(예: 목욕·컷)
CREATE TABLE IF NOT EXISTS reservations (
    id UUID PRIMARY KEY,
    business_number VARCHAR(10) NOT NULL REFERENCES businesses(business_number),
    -- 예약을 받은 업종(hospital, grooming, hotel, daycare). 업종별 입력 규칙을 고른다.
    category VARCHAR(20) NOT NULL,
    -- 예약이 들어온 곳. petsaeng 말고는 업체가 직접 추가한 예약이다.
    source VARCHAR(20) NOT NULL CHECK (source IN ('petsaeng', 'phone', 'naver', 'kakao', 'walk_in', 'other')),
    -- requested(요청) → confirmed(확정) / declined(거절), 확정 뒤 canceled(취소)
    status VARCHAR(20) NOT NULL CHECK (status IN ('requested', 'confirmed', 'declined', 'canceled')),
    -- 한국 시간 기준 시각
    starts_at TIMESTAMP NOT NULL,
    ends_at TIMESTAMP,
    service_name VARCHAR(50),
    -- 펫생으로 요청한 보호자와 반려동물. 직접 추가한 예약은 비어 있다.
    guardian_id UUID REFERENCES members(id),
    pet_id UUID REFERENCES pets(id) ON DELETE SET NULL,
    -- 예약 당시의 이름·연락처(보호자가 나중에 바꿔도 예약 기록은 그대로 둔다)
    customer_name VARCHAR(50) NOT NULL,
    customer_phone VARCHAR(30),
    pet_name VARCHAR(60),
    request_note VARCHAR(500),
    -- 업체가 남기는 말(거절 사유, 안내)
    business_note VARCHAR(500),
    canceled_by VARCHAR(10) CHECK (canceled_by IN ('guardian', 'business')),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX IF NOT EXISTS reservations_business_time ON reservations (business_number, starts_at);
CREATE INDEX IF NOT EXISTS reservations_guardian_time ON reservations (guardian_id, starts_at);
