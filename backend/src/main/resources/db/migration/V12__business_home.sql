-- 업체 홈: 승인된 업체가 자기 병원 운영 정보를 직접 고친다.
-- 운영자가 고치면 updated_by(운영자), 업체가 고치면 updated_by_member(업체 신청 회원)에 남긴다.
ALTER TABLE place_details ADD COLUMN IF NOT EXISTS updated_by_member UUID;
ALTER TABLE place_details ADD CONSTRAINT place_details_updated_by_member_fk
    FOREIGN KEY (updated_by_member) REFERENCES members(id);

-- 공공데이터 목록에 없는 병원이 승인되면 펫생이 places 행을 직접 만든다.
-- source = 'petsaeng', source_id = 사업자등록번호. 나중에 공공데이터에 같은 병원이 올라오면 운영자가 합친다.
CREATE INDEX IF NOT EXISTS places_source ON places (source);
