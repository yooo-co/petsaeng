-- 운영자 계정. 회원(members)과 분리해서 아이디·비밀번호로 /operator/login에서 로그인한다.
-- 최고 관리자(super_admin)는 하나이고, 일반 운영자(operator)를 만들고 권한을 나눠 준다.
CREATE TABLE IF NOT EXISTS operators (
    id UUID PRIMARY KEY,
    login_id VARCHAR(30) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    name VARCHAR(40) NOT NULL,
    role VARCHAR(20) NOT NULL CHECK (role IN ('super_admin', 'operator')),
    -- 쉼표로 구분한 권한: business_review(업체 등록 심사), place_info(업체 운영 정보). 최고 관리자는 모든 권한을 가진다.
    permissions VARCHAR(200) NOT NULL DEFAULT '',
    active BOOLEAN NOT NULL DEFAULT TRUE,
    -- 최고 관리자가 정해 준 임시 비밀번호로 로그인하면 먼저 비밀번호를 바꿔야 한다.
    must_change_password BOOLEAN NOT NULL DEFAULT FALSE,
    created_by UUID REFERENCES operators(id),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    last_login_at TIMESTAMP WITH TIME ZONE
);

-- 업체 심사를 한 운영자. 예전 reviewed_by(회원 ID)는 기록으로만 남긴다.
ALTER TABLE businesses ADD COLUMN IF NOT EXISTS reviewed_by_operator UUID REFERENCES operators(id);
