-- 수첩 기록 분류에 건강검진(checkup)을 더한다. 예전 기록은 그대로 둔다.
ALTER TABLE pet_notebook_entries DROP CONSTRAINT pet_notebook_entries_category_check;
ALTER TABLE pet_notebook_entries ADD CONSTRAINT pet_notebook_entries_category_check
    CHECK (category IN ('medical', 'checkup', 'vaccine', 'medication', 'grooming', 'other'));
