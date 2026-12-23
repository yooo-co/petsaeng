-- 보호자가 이 예약의 업체에 보여 주기로 동의한 반려동물 정보(쉼표로 이은 항목). 비어 있으면 아무것도 보여 주지 않는다.
-- 내용은 복사하지 않는다. 업체가 볼 때마다 수첩에서 읽고, 볼 수 있는 때인지 서버가 확인한다(PetSharing).
ALTER TABLE reservations ADD COLUMN shared_items VARCHAR(200);
-- 마지막으로 동의하거나 항목을 바꾼 때
ALTER TABLE reservations ADD COLUMN shared_at TIMESTAMP WITH TIME ZONE;
