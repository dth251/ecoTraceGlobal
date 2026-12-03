-- K3: mã khóa đã ký từng hộ chiếu (vd. vault:ecotrace-passport:v2, local:3f9a...).
-- Nhờ đó sau khi đổi khóa, hộ chiếu cũ vẫn xác minh bằng đúng khóa công khai đã dùng.
-- Hộ chiếu cấp trước K3 có key_id NULL và được xác minh bằng khóa hiện tại như trước.
ALTER TABLE passport ADD COLUMN key_id VARCHAR(128);
