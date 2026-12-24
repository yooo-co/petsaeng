-- 보호자가 바뀔 때 반려동물과 기록을 새 보호자에게 넘기는 링크. 토큰은 해시만 둔다.
-- 수락하면 pets.owner_id가 바뀌고, 이 행은 언제 누구에게서 누구에게 넘어갔는지 남는 기록이 된다.
CREATE TABLE pet_transfers (
    id UUID PRIMARY KEY,
    token_hash CHAR(64) NOT NULL UNIQUE,
    pet_id UUID NOT NULL REFERENCES pets(id) ON DELETE CASCADE,
    from_member UUID NOT NULL REFERENCES members(id),
    -- 함께 넘길, 골라 뺄 수 있는 항목: daily(직접 적은 미용·기타 기록), care_other(기타 특이사항)
    items VARCHAR(60) NOT NULL DEFAULT '',
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    accepted_by UUID REFERENCES members(id),
    accepted_at TIMESTAMP WITH TIME ZONE
);
CREATE INDEX pet_transfers_pet ON pet_transfers (pet_id);
