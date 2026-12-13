ALTER TABLE passport ADD COLUMN version_number integer;
ALTER TABLE passport ADD COLUMN previous_passport_id uuid;
ALTER TABLE passport ADD COLUMN revocation_reason varchar(1000);
ALTER TABLE passport ADD COLUMN revoked_by uuid REFERENCES app_user(id);

WITH ordered AS (
    SELECT id, row_number() OVER chain_order AS version_number,
           lag(id) OVER chain_order AS previous_id
    FROM passport
    WINDOW chain_order AS (PARTITION BY organization_id,period_id,product_id ORDER BY issued_at,id)
)
UPDATE passport p SET version_number=o.version_number,previous_passport_id=o.previous_id
FROM ordered o WHERE p.id=o.id;

ALTER TABLE passport ALTER COLUMN version_number SET NOT NULL;
ALTER TABLE passport ALTER COLUMN version_number SET DEFAULT 1;
ALTER TABLE passport ADD CONSTRAINT passport_version_positive CHECK (
    (previous_passport_id IS NULL AND version_number=1) OR
    (previous_passport_id IS NOT NULL AND version_number>1)
);
ALTER TABLE passport ADD CONSTRAINT passport_version_unique UNIQUE(organization_id,period_id,product_id,version_number);
ALTER TABLE passport ADD CONSTRAINT passport_previous_unique UNIQUE(previous_passport_id);
ALTER TABLE passport ADD CONSTRAINT passport_tuple_unique UNIQUE(id,organization_id,period_id,product_id);
ALTER TABLE passport ADD CONSTRAINT passport_previous_same_tuple FOREIGN KEY(previous_passport_id,organization_id,period_id,product_id)
    REFERENCES passport(id,organization_id,period_id,product_id);
