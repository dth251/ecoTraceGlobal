-- B2: định mức mặc định theo ngành và ngưỡng của các kiểm tra đối chiếu chéo.
-- Số liệu là THAM KHẢO, GIẢ ĐỊNH (is_assumption = TRUE): thay bằng số có nguồn khi Thạch thu thập xong.

CREATE TABLE industry_norm (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    industry_code  VARCHAR(32)   NOT NULL,   -- STEEL, TEXTILE, FURNITURE
    metric         VARCHAR(48)   NOT NULL,   -- MATERIAL_LOSS_PCT, ELECTRICITY_KWH_PER_T
    min_value      NUMERIC(18,6) NOT NULL,
    typical_value  NUMERIC(18,6) NOT NULL,
    max_value      NUMERIC(18,6) NOT NULL,
    source         TEXT          NOT NULL,
    is_assumption  BOOLEAN       NOT NULL DEFAULT TRUE,
    created_at     TIMESTAMPTZ   NOT NULL DEFAULT now(),
    UNIQUE (industry_code, metric),
    CHECK (min_value <= typical_value AND typical_value <= max_value)
);

-- Ngưỡng của kiểm tra; industry_code = 'DEFAULT' áp dụng khi ngành không có dòng riêng.
CREATE TABLE reconciliation_threshold (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    industry_code  VARCHAR(32)   NOT NULL,
    threshold_key  VARCHAR(48)   NOT NULL,
    value          NUMERIC(18,6) NOT NULL CHECK (value >= 0),
    note           TEXT,
    created_at     TIMESTAMPTZ   NOT NULL DEFAULT now(),
    UNIQUE (industry_code, threshold_key)
);

INSERT INTO industry_norm (industry_code, metric, min_value, typical_value, max_value, source) VALUES
  ('STEEL',     'MATERIAL_LOSS_PCT',     1,   5,    12,   'GIẢ ĐỊNH – hao hụt cán, cắt thép thường gặp; cần đối chiếu'),
  ('STEEL',     'ELECTRICITY_KWH_PER_T', 80,  400,  750,  'GIẢ ĐỊNH – từ xưởng cán (thấp) đến lò điện hồ quang (cao); cần đối chiếu'),
  ('TEXTILE',   'MATERIAL_LOSS_PCT',     5,   15,   25,   'GIẢ ĐỊNH – hao hụt cắt vải trong may mặc; cần đối chiếu'),
  ('TEXTILE',   'ELECTRICITY_KWH_PER_T', 500, 2000, 5000, 'GIẢ ĐỊNH – may mặc (thấp) đến dệt nhuộm (cao); cần đối chiếu'),
  ('FURNITURE', 'MATERIAL_LOSS_PCT',     20,  40,   60,   'GIẢ ĐỊNH – hao hụt từ gỗ nguyên liệu đến thành phẩm; cần đối chiếu'),
  ('FURNITURE', 'ELECTRICITY_KWH_PER_T', 150, 400,  1000, 'GIẢ ĐỊNH – chế biến gỗ, sấy, sơn; cần đối chiếu');

INSERT INTO reconciliation_threshold (industry_code, threshold_key, value, note) VALUES
  ('DEFAULT', 'MASS_BALANCE_TOLERANCE_PCT',     15, 'Lệch cân bằng vật chất cho phép trước khi cảnh báo'),
  ('DEFAULT', 'MASS_BALANCE_FAIL_PCT',          40, 'Lệch cân bằng vật chất coi là sai số liệu'),
  ('DEFAULT', 'ENERGY_OVERRIDE_TOLERANCE_PCT',  20, 'Khoảng cho phép quanh định mức điện doanh nghiệp tự khai'),
  ('DEFAULT', 'ENERGY_FAIL_FACTOR',             2,  'Gấp bao nhiêu lần giới hạn thì coi là sai số liệu'),
  ('DEFAULT', 'SHIPMENT_WEIGHT_TOLERANCE_PCT',  5,  'Lệch khối lượng vận đơn so với hóa đơn nguyên liệu'),
  ('DEFAULT', 'SHIPMENT_DATE_WINDOW_DAYS',      30, 'Số ngày chênh tối đa giữa vận đơn và hóa đơn nguyên liệu');
