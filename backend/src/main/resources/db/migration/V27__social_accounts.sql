-- 소셜 로그인으로 가입한 회원은 비밀번호가 없다.
ALTER TABLE members ALTER COLUMN password_hash DROP NOT NULL;

-- 회원에게 연결된 소셜 계정. provider_user_id는 그 업체가 준 바뀌지 않는 회원번호다(이메일로 찾지 않는다).
CREATE TABLE member_social_accounts (
    provider VARCHAR(20) NOT NULL,
    provider_user_id VARCHAR(255) NOT NULL,
    member_id UUID NOT NULL REFERENCES members(id) ON DELETE CASCADE,
    linked_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL,
    PRIMARY KEY (provider, provider_user_id),
    UNIQUE (member_id, provider)
);
