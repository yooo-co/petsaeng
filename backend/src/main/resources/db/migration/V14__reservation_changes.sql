-- 예약 시각 변경. 보호자가 바꾸면 업체가 다시 확인해야 하고(requested), 업체가 바꾸면 바로 확정(confirmed)된다.
-- 누가 마지막으로 바꿨는지와 바꾸기 전 시각을 남겨 상대에게 "시간이 바뀌었어요"를 보여 준다.
ALTER TABLE reservations ADD COLUMN changed_by VARCHAR(10) CHECK (changed_by IN ('guardian', 'business'));
ALTER TABLE reservations ADD COLUMN previous_starts_at TIMESTAMP;
ALTER TABLE reservations ADD COLUMN previous_ends_at TIMESTAMP;
