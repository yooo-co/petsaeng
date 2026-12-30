-- 회원의 반려동물, 반려동물의 기록·예약, 업체를 찾을 때 표 전체를 훑지 않게 한다.
CREATE INDEX IF NOT EXISTS pets_owner ON pets (owner_id);
CREATE INDEX IF NOT EXISTS pet_family_members_member ON pet_family_members (member_id);
CREATE INDEX IF NOT EXISTS pet_notebook_entries_pet_date ON pet_notebook_entries (pet_id, entry_date);
CREATE INDEX IF NOT EXISTS reservations_pet ON reservations (pet_id);
CREATE INDEX IF NOT EXISTS businesses_applicant ON businesses (applicant_id);
CREATE INDEX IF NOT EXISTS businesses_place ON businesses (place_id);
