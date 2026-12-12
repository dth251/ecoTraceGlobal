-- Use in a test database or schema after the normal Flyway migrations.
INSERT INTO emission_factor (
    code, category, sub_category, region, value, unit_numerator, unit_denominator,
    gas, source, source_year, valid_from, valid_to, version
) VALUES (
    'S2_SCOPE2_SAMPLE', 'ELECTRICITY', 'GRID', 'S2-SAMPLE', 0.6592, 'kgCO2e', 'kWh',
    'CO2e', 'Hệ số giả lập cho ca đối chứng Scope 2', 2026, DATE '2026-01-01', DATE '2026-12-31', 1
)
ON CONFLICT (code, version) DO NOTHING;
