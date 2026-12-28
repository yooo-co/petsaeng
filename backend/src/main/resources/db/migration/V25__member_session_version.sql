-- 비밀번호를 재설정하면 1 올린다. 세션에 담긴 값과 다르면 그 세션은 로그아웃된다.
ALTER TABLE members ADD COLUMN session_version INTEGER DEFAULT 0 NOT NULL;
