-- 보호자가 업종마다 정해 둔 '업체에 보여 줄 범위'. 예약할 때 처음 값으로 채우기만 하고, 동의는 예약마다 따로 받는다.
-- 정한 적이 없으면 행이 없고 서버의 기본값(ShareRangeController)을 쓴다. 모두 끄면 items가 빈 글이다.
CREATE TABLE member_share_ranges (
    member_id UUID NOT NULL REFERENCES members(id) ON DELETE CASCADE,
    category VARCHAR(20) NOT NULL,
    items VARCHAR(200) NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    PRIMARY KEY (member_id, category)
);
