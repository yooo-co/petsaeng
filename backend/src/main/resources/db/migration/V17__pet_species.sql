-- 예약한 반려동물의 종. 병원이 어떤 동물인지 미리 알 수 있게 예약마다 남긴다.
-- dog, cat, rabbit, small(햄스터·기니피그 등 소동물), ferret, bird, reptile, other(직접 입력)
-- 지금 보호자는 강아지만 예약을 요청할 수 있고, 업체가 직접 넣는 예약은 모든 종을 넣을 수 있다.
ALTER TABLE reservations ADD COLUMN IF NOT EXISTS pet_species VARCHAR(20);
-- 종이 other일 때 적은 이름(예: 고슴도치)
ALTER TABLE reservations ADD COLUMN IF NOT EXISTS pet_species_note VARCHAR(30);

-- 지금까지의 예약: 수첩 반려동물이 연결돼 있으면 그 종, 아니면 강아지(그동안 강아지만 받았다)
UPDATE reservations SET pet_species = COALESCE((SELECT p.species FROM pets p WHERE p.id = reservations.pet_id), 'dog')
WHERE pet_species IS NULL;
