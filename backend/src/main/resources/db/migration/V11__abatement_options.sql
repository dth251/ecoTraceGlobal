-- D1: dữ liệu từng giải pháp giảm phát thải cho bộ lập kế hoạch tối ưu (Module D).
-- Mọi con số là THAM KHẢO, GIẢ ĐỊNH (is_assumption = TRUE) cho bối cảnh Việt Nam 2025–2026;
-- thay bằng báo giá thật khi Thạch thu thập xong (task D1, phần thu giá).
CREATE TABLE abatement_option (
    id                            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    code                          VARCHAR(48)   NOT NULL UNIQUE,
    name_vi                       VARCHAR(255)  NOT NULL,
    name_en                       VARCHAR(255)  NOT NULL,
    unit                          VARCHAR(32)   NOT NULL,   -- đơn vị đầu tư: kWp, bộ đèn, kW động cơ, t/h hơi
    affected_category             VARCHAR(32)   NOT NULL,   -- hạng mục hoạt động bị giảm: ELECTRICITY, STATIONARY_FUEL
    capex_per_unit_vnd            NUMERIC(18,2) NOT NULL CHECK (capex_per_unit_vnd >= 0),
    annual_saving_per_unit_vnd    NUMERIC(18,2) NOT NULL,
    annual_co2e_reduction_kg_per_unit NUMERIC(18,4) NOT NULL CHECK (annual_co2e_reduction_kg_per_unit >= 0),
    lifetime_years                INT           NOT NULL CHECK (lifetime_years > 0),
    max_units                     NUMERIC(18,4),            -- giới hạn kỹ thuật chung, null nếu không có
    constraint_type               VARCHAR(32),              -- ROOF_AREA_M2: bị giới hạn bởi diện tích mái
    constraint_per_unit           NUMERIC(18,4),            -- ví dụ 6 m² mái cho mỗi kWp
    assumptions                   TEXT          NOT NULL,   -- cách tính các con số trên
    source                        TEXT          NOT NULL,
    is_assumption                 BOOLEAN       NOT NULL DEFAULT TRUE,
    created_at                    TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at                    TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CHECK ((constraint_type IS NULL) = (constraint_per_unit IS NULL))
);

INSERT INTO abatement_option (code, name_vi, name_en, unit, affected_category, capex_per_unit_vnd,
                              annual_saving_per_unit_vnd, annual_co2e_reduction_kg_per_unit, lifetime_years,
                              constraint_type, constraint_per_unit, assumptions, source) VALUES
  ('SOLAR_ROOFTOP', 'Điện mặt trời áp mái tự dùng', 'Rooftop solar for self-consumption', 'kWp', 'ELECTRICITY',
   12000000, 2600000, 857, 25, 'ROOF_AREA_M2', 6,
   '1.300 kWh/kWp/năm × giá điện 2.000 đ/kWh; giảm = 1.300 × 0,6592 kgCO2e/kWh (hệ số lưới V7); 6 m² mái/kWp',
   'GIẢ ĐỊNH – giá lắp đặt áp mái phổ biến tại Việt Nam; cần báo giá thật'),
  ('LED_LIGHTING', 'Thay đèn huỳnh quang bằng đèn LED', 'Replace fluorescent lighting with LED', 'bộ đèn', 'ELECTRICITY',
   300000, 240000, 79, 10, NULL, NULL,
   'Mỗi bộ tiết kiệm 40 W × 3.000 giờ/năm = 120 kWh; × 2.000 đ/kWh; × 0,6592 kgCO2e/kWh',
   'GIẢ ĐỊNH – cần báo giá thật'),
  ('VFD_MOTOR', 'Lắp biến tần cho động cơ bơm, quạt', 'Variable frequency drives for pumps and fans', 'kW động cơ', 'ELECTRICITY',
   2500000, 1600000, 527, 10, NULL, NULL,
   'Tiết kiệm 20% điện của động cơ chạy 4.000 giờ/năm: 800 kWh/kW; × 2.000 đ/kWh; × 0,6592 kgCO2e/kWh',
   'GIẢ ĐỊNH – cần báo giá thật'),
  ('BIOMASS_BOILER', 'Chuyển lò hơi dầu sang sinh khối', 'Switch oil-fired boiler to biomass', 't/h hơi', 'STATIONARY_FUEL',
   2000000000, 2400000000, 804000, 15, NULL, NULL,
   'Lò 1 t/h chạy 4.000 giờ/năm dùng khoảng 300.000 lít dầu (75 lít/t hơi); giảm = 300.000 × 2,68 kgCO2e/lít; tiết kiệm 40% chi phí nhiên liệu ở giá dầu 20.000 đ/lít',
   'GIẢ ĐỊNH – cần báo giá và số liệu vận hành thật');
