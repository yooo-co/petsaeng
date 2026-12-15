-- 운영 정보를 고친 사람을 회원이 아니라 운영자로 바꾼다. 예전 값(개발용 회원 계정)은 비운다.
ALTER TABLE place_details DROP CONSTRAINT IF EXISTS place_details_updated_by_fkey;
ALTER TABLE place_details ALTER COLUMN updated_by DROP NOT NULL;
UPDATE place_details SET updated_by = NULL;
ALTER TABLE place_details ADD CONSTRAINT place_details_updated_by_operator_fk
    FOREIGN KEY (updated_by) REFERENCES operators(id);

-- 회원 테이블에 만들었던 개발용 운영자 계정(admin)을 지운다. 운영자는 이제 operators에 있다.
UPDATE businesses SET reviewed_by = NULL WHERE reviewed_by = '00000000-0000-0000-0000-00000000ad01';
DELETE FROM members WHERE id = '00000000-0000-0000-0000-00000000ad01';
