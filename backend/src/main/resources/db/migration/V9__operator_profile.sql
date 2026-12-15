-- 운영자 인사 정보. 모두 선택 입력이다.
ALTER TABLE operators ADD COLUMN IF NOT EXISTS email VARCHAR(254);
ALTER TABLE operators ADD COLUMN IF NOT EXISTS phone VARCHAR(20);
ALTER TABLE operators ADD COLUMN IF NOT EXISTS department VARCHAR(40);
-- 직급(사원, 대리, 과장…)과 직책(팀장, 파트장…)
ALTER TABLE operators ADD COLUMN IF NOT EXISTS job_grade VARCHAR(30);
ALTER TABLE operators ADD COLUMN IF NOT EXISTS job_title VARCHAR(30);
