-- D2: ràng buộc của từng nhà máy cho bộ lập kế hoạch giảm phát thải (Module D).
CREATE TABLE facility_optimizer_constraint (
    id                    UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    facility_id           UUID          NOT NULL UNIQUE REFERENCES facility(id) ON DELETE CASCADE,
    roof_area_m2          NUMERIC(18,2) CHECK (roof_area_m2 >= 0),          -- diện tích mái dùng được cho điện mặt trời
    budget_vnd            NUMERIC(18,2) CHECK (budget_vnd >= 0),            -- ngân sách đầu tư tối đa
    target_reduction_pct  NUMERIC(5,2)  CHECK (target_reduction_pct > 0 AND target_reduction_pct <= 100),
    target_year           INT           CHECK (target_year BETWEEN 2025 AND 2100),
    note                  TEXT,
    created_at            TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at            TIMESTAMPTZ   NOT NULL DEFAULT now()
);
