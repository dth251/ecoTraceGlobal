-- B1: ngành của doanh nghiệp và định mức doanh nghiệp tự khai khi Onboarding.
-- Định mức tự khai được ưu tiên hơn định mức mặc định của ngành (bảng industry_norm, V10).
ALTER TABLE organization ADD COLUMN industry_code VARCHAR(32);

CREATE TABLE org_norm_override (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id UUID          NOT NULL REFERENCES organization(id),
    metric          VARCHAR(48)   NOT NULL,   -- MATERIAL_LOSS_PCT, ELECTRICITY_KWH_PER_T
    value           NUMERIC(18,6) NOT NULL CHECK (value >= 0),
    note            TEXT,
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    UNIQUE (organization_id, metric)
);
