-- 대한민국 공휴일(설·추석 연휴, 대체공휴일, 임시공휴일 포함). 공공데이터포털 '한국천문연구원_특일 정보'에서 받는다.
-- API를 아직 쓸 수 없을 때는 날짜가 고정된 공휴일(신정·삼일절·어린이날·현충일·광복절·개천절·한글날·성탄절)만 넣어 둔다.
CREATE TABLE IF NOT EXISTS public_holidays (
    holiday_date DATE PRIMARY KEY,
    name VARCHAR(50) NOT NULL,
    -- api: 특일 정보에서 받음, fixed: 날짜가 고정된 공휴일로 미리 넣음
    source VARCHAR(10) NOT NULL CHECK (source IN ('api', 'fixed'))
);

-- 업체의 공휴일 운영. open: 평소대로, closed: 휴진, hours: 공휴일에만 따로 정한 시간(holiday_opens~holiday_closes)
ALTER TABLE place_details ADD COLUMN holiday_mode VARCHAR(10) NOT NULL DEFAULT 'open';
ALTER TABLE place_details ADD CONSTRAINT place_details_holiday_mode CHECK (holiday_mode IN ('open', 'closed', 'hours'));
ALTER TABLE place_details ADD COLUMN holiday_opens TIME;
ALTER TABLE place_details ADD COLUMN holiday_closes TIME;
