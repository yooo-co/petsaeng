-- 회원 탈퇴. 값이 있으면 탈퇴한 회원이라 로그인할 수 없고, 이 시각이 지나면 회원과 반려동물 기록을 지운다.
-- 그 전에 다시 본인확인하면 비워서 복구한다.
ALTER TABLE members ADD COLUMN delete_after TIMESTAMP WITH TIME ZONE;
CREATE INDEX members_delete_after ON members (delete_after);
