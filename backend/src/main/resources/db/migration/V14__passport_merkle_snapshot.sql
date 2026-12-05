CREATE TABLE passport_merkle_snapshot (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    passport_id UUID NOT NULL UNIQUE REFERENCES passport(id),
    organization_id UUID NOT NULL REFERENCES organization(id),
    period_id UUID NOT NULL REFERENCES reporting_period(id),
    tree JSONB NOT NULL
);
