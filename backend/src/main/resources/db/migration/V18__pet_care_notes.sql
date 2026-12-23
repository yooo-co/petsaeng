-- 특이사항을 한 항목씩 종류를 붙여 남긴다. 예약할 때 업체에 보여 줄 항목을 종류별로 고를 수 있게 하기 위해서다.
-- allergy(알레르기), health(질병·약), behavior(성격·주의), other(기타)
CREATE TABLE pet_care_notes (
    id UUID PRIMARY KEY,
    pet_id UUID NOT NULL REFERENCES pets(id) ON DELETE CASCADE,
    category VARCHAR(20) NOT NULL CHECK (category IN ('allergy', 'health', 'behavior', 'other')),
    content VARCHAR(500) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);
CREATE INDEX pet_care_notes_pet ON pet_care_notes (pet_id);

-- 지금까지 한 덩어리로 적은 특이사항은 '기타' 한 항목으로 옮긴다. 반려동물마다 하나뿐이라 그 id를 그대로 쓴다.
INSERT INTO pet_care_notes (id, pet_id, category, content, created_at)
SELECT id, id, 'other', TRIM(care_note), CURRENT_TIMESTAMP FROM pets WHERE TRIM(care_note) <> '';

-- 옮긴 글이 두 곳에 남지 않게 비운다. 배포 중에 잠깐 도는 이전 서버가 이 열을 읽으므로 열은 남겨 둔다.
UPDATE pets SET care_note = '' WHERE care_note <> '';
