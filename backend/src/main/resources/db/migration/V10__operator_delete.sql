-- 운영자 삭제. 업체 심사·운영 정보에 "누가 했는지"가 연결돼 있어서 행을 지우지 않고 삭제 표시만 한다.
-- 삭제된 운영자는 목록에 안 보이고 로그인할 수 없다. 아이디는 기록과 헷갈리지 않게 다시 쓰지 않는다.
ALTER TABLE operators ADD COLUMN IF NOT EXISTS deleted_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE operators ADD COLUMN IF NOT EXISTS deleted_by UUID REFERENCES operators(id);
