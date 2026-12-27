-- 반려동물의 몸무게 기록. 하루에 하나만 남긴다(같은 날 다시 적으면 바뀐다).
CREATE TABLE pet_weights (
    id UUID PRIMARY KEY,
    pet_id UUID NOT NULL REFERENCES pets(id) ON DELETE CASCADE,
    weight_kg NUMERIC(5, 2) NOT NULL CHECK (weight_kg > 0),
    measured_on DATE NOT NULL,
    UNIQUE (pet_id, measured_on)
);
