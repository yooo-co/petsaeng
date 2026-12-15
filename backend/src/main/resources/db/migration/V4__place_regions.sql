-- 지역별 찾기: 주소에서 뽑은 시·도(region_1)와 시·군·구(region_2).
-- 이미 받아 둔 업체는 서버 시작 때 PlaceSync가 주소로 채운다.
ALTER TABLE places ADD COLUMN IF NOT EXISTS region_1 VARCHAR(20);
ALTER TABLE places ADD COLUMN IF NOT EXISTS region_2 VARCHAR(40);

CREATE INDEX IF NOT EXISTS places_region ON places (category, region_1, region_2);
