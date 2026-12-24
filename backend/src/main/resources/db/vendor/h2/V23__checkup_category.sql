-- H2는 이름 없이 만든 CHECK의 이름을 알 수 없어서 칸을 새로 만들어 바꾼다(PostgreSQL V23과 같은 결과).
ALTER TABLE pet_notebook_entries ADD COLUMN new_category VARCHAR(20);
UPDATE pet_notebook_entries SET new_category = category;
ALTER TABLE pet_notebook_entries DROP COLUMN category;
ALTER TABLE pet_notebook_entries ALTER COLUMN new_category RENAME TO category;
ALTER TABLE pet_notebook_entries ALTER COLUMN category SET NOT NULL;
ALTER TABLE pet_notebook_entries ADD CONSTRAINT pet_notebook_entries_category_check
    CHECK (category IN ('medical', 'checkup', 'vaccine', 'medication', 'grooming', 'other'));
