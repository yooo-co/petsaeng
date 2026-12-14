-- Flyway 도입 전 schema.sql을 그대로 옮긴 기준 스키마.
-- 이후 변경은 이 파일을 고치지 말고 V2__설명.sql처럼 새 파일로 추가한다.

CREATE TABLE IF NOT EXISTS members (
    id UUID PRIMARY KEY,
    email VARCHAR(254) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    ci_hash CHAR(64) NOT NULL UNIQUE,
    full_name TEXT NOT NULL,
    birth_date DATE NOT NULL,
    phone_number TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS businesses (
    business_number VARCHAR(10) PRIMARY KEY,
    applicant_id UUID NOT NULL REFERENCES members(id),
    name VARCHAR(120) NOT NULL,
    representative_name VARCHAR(100) NOT NULL,
    opening_date DATE NOT NULL,
    contact_phone VARCHAR(30) NOT NULL,
    address VARCHAR(250) NOT NULL,
    categories TEXT NOT NULL
);

ALTER TABLE businesses ADD COLUMN IF NOT EXISTS registration_status VARCHAR(20)
    NOT NULL DEFAULT 'pending_review';

ALTER TABLE businesses ADD COLUMN IF NOT EXISTS rejection_reason VARCHAR(500);
ALTER TABLE businesses ADD COLUMN IF NOT EXISTS reviewed_by UUID REFERENCES members(id);
ALTER TABLE businesses ADD COLUMN IF NOT EXISTS reviewed_at TIMESTAMP WITH TIME ZONE;

CREATE TABLE IF NOT EXISTS pets (
    id UUID PRIMARY KEY,
    owner_id UUID NOT NULL REFERENCES members(id),
    name VARCHAR(60) NOT NULL,
    species VARCHAR(16) NOT NULL CHECK (species IN ('dog', 'cat', 'other')),
    birth_date DATE
);

CREATE TABLE IF NOT EXISTS pet_notebook_entries (
    id UUID PRIMARY KEY,
    pet_id UUID NOT NULL REFERENCES pets(id) ON DELETE CASCADE,
    kind VARCHAR(16) NOT NULL CHECK (kind IN ('record', 'schedule')),
    category VARCHAR(20) NOT NULL CHECK (category IN ('medical', 'vaccine', 'medication', 'grooming', 'other')),
    title VARCHAR(100) NOT NULL,
    notes VARCHAR(1000) NOT NULL DEFAULT '',
    entry_date DATE NOT NULL
);

CREATE TABLE IF NOT EXISTS pet_family_members (
    pet_id UUID NOT NULL REFERENCES pets(id) ON DELETE CASCADE,
    member_id UUID NOT NULL REFERENCES members(id),
    PRIMARY KEY (pet_id, member_id)
);

CREATE TABLE IF NOT EXISTS pet_family_invites (
    token_hash CHAR(64) PRIMARY KEY,
    pet_id UUID NOT NULL REFERENCES pets(id) ON DELETE CASCADE,
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    accepted_by UUID REFERENCES members(id)
);

ALTER TABLE pets ADD COLUMN IF NOT EXISTS registration_number VARCHAR(15);
CREATE UNIQUE INDEX IF NOT EXISTS pets_registration_number_unique ON pets (registration_number);

ALTER TABLE pets ADD COLUMN IF NOT EXISTS sex VARCHAR(16);
ALTER TABLE pets ADD COLUMN IF NOT EXISTS breed VARCHAR(100);
ALTER TABLE pets ADD COLUMN IF NOT EXISTS neutered BOOLEAN;

ALTER TABLE pets ADD COLUMN IF NOT EXISTS photo_data BYTEA;
ALTER TABLE pets ADD COLUMN IF NOT EXISTS photo_content_type VARCHAR(32);
ALTER TABLE pets ADD COLUMN IF NOT EXISTS photo_version UUID;

ALTER TABLE pets ADD COLUMN IF NOT EXISTS care_note VARCHAR(500) NOT NULL DEFAULT '';

ALTER TABLE pet_family_members ADD COLUMN IF NOT EXISTS can_manage_pet BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE pet_family_invites ADD COLUMN IF NOT EXISTS can_manage_pet BOOLEAN NOT NULL DEFAULT FALSE;
