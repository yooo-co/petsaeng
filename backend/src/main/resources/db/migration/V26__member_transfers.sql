-- 링크 없이 가입한 회원에게 바로 넘겨주기. 받을 회원이 정해져 있으면 토큰 대신 그 회원만 받을 수 있다.
ALTER TABLE pet_transfers ADD COLUMN to_member UUID REFERENCES members(id);
ALTER TABLE pet_transfers ALTER COLUMN token_hash DROP NOT NULL;
ALTER TABLE pet_transfers ADD CONSTRAINT pet_transfers_target CHECK (token_hash IS NOT NULL OR to_member IS NOT NULL);
CREATE INDEX pet_transfers_to_member ON pet_transfers (to_member);
