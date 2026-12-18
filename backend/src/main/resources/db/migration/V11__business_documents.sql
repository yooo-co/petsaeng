-- 업체 가입 서류. 공공데이터 목록에 없는 동물병원(막 개업 등)은 사업자등록증을 올리고, 운영자가 가입 심사에서 확인한다.
-- 업체당 한 장(사업자등록증)이며 jpg·png·pdf만 받는다.
CREATE TABLE IF NOT EXISTS business_documents (
    business_number VARCHAR(10) PRIMARY KEY REFERENCES businesses(business_number),
    file_name VARCHAR(200) NOT NULL,
    content_type VARCHAR(50) NOT NULL,
    size_bytes INTEGER NOT NULL,
    data BYTEA NOT NULL,
    uploaded_at TIMESTAMP WITH TIME ZONE NOT NULL
);
