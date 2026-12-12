-- New versions keep existing emission_record.factor_id references reproducible.
INSERT INTO emission_factor
    (code, category, sub_category, region, value, unit_numerator, unit_denominator, gas,
     source, source_year, valid_from, valid_to, version)
VALUES
    ('ELEC_GRID_VN_2023', 'ELECTRICITY', 'GRID', 'VN', 0.6592, 'kgCO2', 'kWh', 'CO2',
     'Hệ số lưới Việt Nam năm 2023, Cục Biến đổi khí hậu, 1726/BĐKH-PTCBT', 2023, '2023-01-01', '2023-12-31', 1),
    ('ELEC_GRID_VN', 'ELECTRICITY', 'GRID', 'VN', 0.6187, 'kgCO2', 'kWh', 'CO2',
     'Bộ NN&MT, Công văn 11232/BNNMT-BĐKH ngày 30/09/2026, lưới Việt Nam năm 2024', 2024, '2024-01-01', NULL, 3),
    ('MAT_COTTON_FIBRE', 'PURCHASED_MATERIAL', 'COTTON_FIBRE', 'GLOBAL', 2.1, 'kgCO2e', 'kg', 'CO2e',
     'GIẢ ĐỊNH – bông xơ thường, Greencalculus apparel/textile PCF; docs/du-lieu-det-may.md §1', 2026, '2026-01-01', NULL, 1),
    ('MAT_COTTON_YARN', 'PURCHASED_MATERIAL', 'COTTON_YARN', 'GLOBAL', 4.2, 'kgCO2e', 'kg', 'CO2e',
     'GIẢ ĐỊNH – 2,1 kgCO2e/kg bông + 3,4 kWh/kg × 0,6187, làm tròn; docs/du-lieu-det-may.md §1', 2026, '2026-01-01', NULL, 1),
    ('MAT_POLYESTER_RECYCLED', 'PURCHASED_MATERIAL', 'POLYESTER_RECYCLED', 'GLOBAL', 1.1, 'kgCO2e', 'kg', 'CO2e',
     'GIẢ ĐỊNH – xơ polyester tái chế, khoảng tham khảo 0,68–1,56; docs/du-lieu-det-may.md §1', 2026, '2026-01-01', NULL, 1),
    ('STEAM_OIL_BOILER', 'PURCHASED_STEAM', 'OIL_BOILER', 'GLOBAL', 0.201, 'kgCO2e', 'kg', 'CO2e',
     'GIẢ ĐỊNH – hơi mua từ lò dầu: 75 lít/tấn hơi × 2,68 kgCO2e/lít ÷ 1.000, theo kịch bản V11', 2026, '2026-01-01', NULL, 1);

-- Default for the spinning pilot. Organization-specific norms still take precedence.
UPDATE industry_norm n
SET min_value = v.minimum, typical_value = v.typical, max_value = v.maximum, source = v.source
FROM (VALUES
    ('ELECTRICITY_KWH_PER_T', 3000, 3500, 4500, 'GIẢ ĐỊNH – kéo sợi bông, Vasudha Foundation, Electrifying the Textile Industry; docs/du-lieu-det-may.md §2'),
    ('MATERIAL_LOSS_PCT', 8, 12, 30, 'GIẢ ĐỊNH – hao hụt kéo sợi chải thô/chải kỹ; docs/du-lieu-det-may.md §2')
) AS v(metric, minimum, typical, maximum, source)
WHERE n.industry_code = 'TEXTILE' AND n.metric = v.metric AND n.is_assumption;

-- Demo scenario with a fixed tariff and grid year. Keep units, constraints and verified quotes intact.
UPDATE abatement_option o
SET capex_per_unit_vnd = v.capex, annual_saving_per_unit_vnd = v.kwh * 1833,
    annual_co2e_reduction_kg_per_unit = v.kwh * 0.6187, updated_at = now(),
    assumptions = v.basis || ' × 1.833 đ/kWh (giá mẫu 2025); giảm phát thải theo 0,6187 kg CO2/kWh.',
    source = v.source
FROM (VALUES
    ('SOLAR_ROOFTOP', 9500000, 1300, '1.300 kWh/kWp/năm', 'GIẢ ĐỊNH – 9,5 triệu đ/kWp, khoảng 8,5–10,5 triệu của nhà cung cấp; docs/du-lieu-det-may.md §3'),
    ('LED_LIGHTING', 300000, 108, 'Một bộ hai bóng, mỗi bóng giảm 18 W × 3.000 giờ/năm: 108 kWh', 'GIẢ ĐỊNH – thông số đèn Rạng Đông, chi phí bộ đèn theo V11; docs/du-lieu-det-may.md §3'),
    ('VFD_MOTOR', 1700000, 800, 'Tiết kiệm 20% × 4.000 giờ = 800 kWh/kW động cơ/năm', 'GIẢ ĐỊNH – trung điểm giá thiết bị LS 1,4–2 triệu đ/kW, chưa gồm lắp đặt; docs/du-lieu-det-may.md §3')
) AS v(code, capex, kwh, basis, source)
WHERE o.code = v.code AND o.is_assumption;

UPDATE abatement_option
SET source = 'GIẢ ĐỊNH – giữ giá trọn gói mẫu V11. Giá Navis chỉ gồm thân lò; docs/du-lieu-det-may.md §3',
    updated_at = now()
WHERE code = 'BIOMASS_BOILER' AND is_assumption;
