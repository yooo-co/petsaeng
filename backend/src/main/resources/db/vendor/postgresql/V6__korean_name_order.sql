-- 업체 이름·지역을 가나다순으로 정렬하고 초성(ㄱ~ㅎ) 범위로 거르기 위해 바이트(코드포인트) 순서 정렬 규칙 "C"를 쓴다.
-- 한글 완성형은 유니코드에서 가나다순으로 놓여 있어서 C 정렬이 곧 가나다순이다.
-- 운영체제 기본 정렬 규칙(en_US.utf8 등)은 한글을 길이 순처럼 뒤섞어 정렬하는 경우가 있었다.
ALTER TABLE places ALTER COLUMN name TYPE VARCHAR(200) COLLATE "C";
ALTER TABLE places ALTER COLUMN region_1 TYPE VARCHAR(20) COLLATE "C";
ALTER TABLE places ALTER COLUMN region_2 TYPE VARCHAR(40) COLLATE "C";
CREATE INDEX IF NOT EXISTS places_name ON places (category, name);
