-- P2: hệ số nguyên liệu cho 3 ngành thí điểm (thép/nhôm, dệt may, đồ gỗ).
-- TẤT CẢ là số THAM KHẢO, GIẢ ĐỊNH, chưa đối chiếu với văn bản gốc: chỉ dùng cho demo và thử nghiệm.
-- Khi có nguồn chính thức (Thạch thu thập), nhập phiên bản mới (version 2) với số và trích dẫn đã kiểm chứng.
-- Mã hệ số theo quy ước MAT_<NHÓM>; sub_category khớp mã nhóm nguyên liệu trong EntryMapper.materialOf.
INSERT INTO emission_factor (code, category, sub_category, region, value, unit_numerator, unit_denominator,
                             source, source_year, valid_from) VALUES
  -- Thép, nhôm (thuộc CBAM)
  ('MAT_STEEL_EAF',          'PURCHASED_MATERIAL', 'STEEL_EAF',          'GLOBAL', 0.68, 'kgCO2e', 'kg',
   'GIẢ ĐỊNH – tham khảo worldsteel, thép lò điện hồ quang dùng thép phế; cần đối chiếu', 2023, '2020-01-01'),
  ('MAT_ALUMINIUM',          'PURCHASED_MATERIAL', 'ALUMINIUM',          'GLOBAL', 16.0, 'kgCO2e', 'kg',
   'GIẢ ĐỊNH – tham khảo IAI, nhôm nguyên sinh trung bình toàn cầu; cần đối chiếu', 2023, '2020-01-01'),
  ('MAT_ALUMINIUM_RECYCLED', 'PURCHASED_MATERIAL', 'ALUMINIUM_RECYCLED', 'GLOBAL', 0.6,  'kgCO2e', 'kg',
   'GIẢ ĐỊNH – tham khảo IAI, nhôm tái chế; cần đối chiếu', 2023, '2020-01-01'),
  -- Dệt may
  ('MAT_POLYESTER',          'PURCHASED_MATERIAL', 'POLYESTER',          'GLOBAL', 5.5,  'kgCO2e', 'kg',
   'GIẢ ĐỊNH – tham khảo các nghiên cứu LCA sợi polyester nguyên sinh (dao động khoảng 3–9); cần đối chiếu', 2023, '2020-01-01'),
  -- Đồ gỗ (không tính lượng carbon gỗ hấp thụ)
  ('MAT_WOOD_SAWN',          'PURCHASED_MATERIAL', 'WOOD_SAWN',          'GLOBAL', 0.26, 'kgCO2e', 'kg',
   'GIẢ ĐỊNH – tham khảo ICE Database, gỗ xẻ, không tính carbon sinh học; cần đối chiếu', 2023, '2020-01-01'),
  ('MAT_PLYWOOD',            'PURCHASED_MATERIAL', 'PLYWOOD',            'GLOBAL', 0.68, 'kgCO2e', 'kg',
   'GIẢ ĐỊNH – tham khảo ICE Database, ván ép, không tính carbon sinh học; cần đối chiếu', 2023, '2020-01-01'),
  ('MAT_MDF',                'PURCHASED_MATERIAL', 'MDF',                'GLOBAL', 0.39, 'kgCO2e', 'kg',
   'GIẢ ĐỊNH – tham khảo ICE Database, ván sợi MDF, không tính carbon sinh học; cần đối chiếu', 2023, '2020-01-01')
ON CONFLICT (code, version) DO NOTHING;
