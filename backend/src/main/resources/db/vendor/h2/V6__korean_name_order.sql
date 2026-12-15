-- 테스트용 H2는 기본으로 코드포인트 순서로 비교해서 한글이 이미 가나다순이다. PostgreSQL 쪽(V6)과 버전만 맞춘다.
CREATE INDEX IF NOT EXISTS places_name ON places (category, name);
