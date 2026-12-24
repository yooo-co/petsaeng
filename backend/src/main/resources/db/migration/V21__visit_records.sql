-- 병원이 다녀간 예약에 남기는 방문 기록. 보호자 수첩의 기록 표를 같이 써서, 수첩·AI 질문·정보 공유에 그대로 쓰인다.
-- written_by가 있으면 업체가 쓴 기록이다(쓸 때의 업체 이름). 보호자가 직접 적은 기록은 셋 다 비어 있다.
ALTER TABLE pet_notebook_entries ADD COLUMN reservation_id UUID;
ALTER TABLE pet_notebook_entries ADD CONSTRAINT pet_notebook_entries_reservation_fk
    FOREIGN KEY (reservation_id) REFERENCES reservations(id) ON DELETE SET NULL;
ALTER TABLE pet_notebook_entries ADD COLUMN written_by VARCHAR(120);
ALTER TABLE pet_notebook_entries ADD COLUMN written_at TIMESTAMP WITH TIME ZONE;
-- 집에서 주의할 점
ALTER TABLE pet_notebook_entries ADD COLUMN care_guide VARCHAR(500);
CREATE INDEX pet_notebook_entries_reservation ON pet_notebook_entries (reservation_id);
