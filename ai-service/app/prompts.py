EXTRACT_PROMPT = """Bạn là hệ thống trích xuất dữ liệu từ chứng từ phục vụ kiểm kê phát thải carbon của doanh nghiệp xuất khẩu (Việt Nam).
Đọc tài liệu đính kèm (hóa đơn/vận đơn, tiếng Việt hoặc tiếng Anh) và điền các trường theo schema.

Quy tắc:
- activity_type:
  ELECTRICITY = hóa đơn tiền điện (kWh); FUEL = nhiên liệu đốt (xăng, dầu diesel, gas/LPG, than);
  MATERIAL = nguyên liệu, vật tư dùng để SẢN XUẤT (sợi, vải, thép, hạt nhựa, giấy, bao bì...);
  FREIGHT = vận đơn, hóa đơn cước vận chuyển;
  OTHER = mọi chứng từ còn lại, ví dụ tiền nước, rác thải, hàng tiêu dùng/mỹ phẩm/thực phẩm bán lẻ, văn phòng phẩm,
  dịch vụ, bán cho người tiêu dùng. Không chắc thuộc nhóm nào thì chọn OTHER.
- Chỉ điền giá trị THỰC SỰ có trên tài liệu. Không có thì để null. Tuyệt đối không bịa số.
- Định dạng số theo NGÔN NGỮ của chứng từ, trả về số thuần:
  tiếng Việt: dấu chấm phân cách nghìn, dấu phẩy thập phân (1.234,5 = 1234.5; 61,29 lít = 61.29);
  tiếng Anh: dấu phẩy phân cách nghìn, dấu chấm thập phân (2,854 = 2854; 18,000.00 KGS = 18000).
  Với hóa đơn song ngữ, xác định quy ước theo các số in thực tế trên chứng từ.
- invoice_date dạng YYYY-MM-DD: ngày lập/phát hành chứng từ (không phải ngày đầu/cuối kỳ).
- invoice_series: "Ký hiệu" của hóa đơn điện tử (ví dụ 1C25TAA), nếu có.
- invoice_no: "Số" của hóa đơn (ví dụ 0004521) hoặc số vận đơn B/L, AWB; không phải mã số thuế, mã tra cứu hay mã CQT.
- description, quantity, unit, unit_price, line_amount: của DÒNG HÀNG CHÍNH (điện/nhiên liệu/nguyên liệu).
  Bỏ qua các dòng thuế, phí, cước phụ đi kèm. Giữ đơn vị như trên tài liệu.
  Điện: quantity là TỔNG điện năng tiêu thụ, KHÔNG phải chỉ số công tơ cũ/mới.
  Nếu hóa đơn chia nhiều dòng cùng đơn vị (ví dụ điện theo giờ bình thường/cao điểm/thấp điểm) và không in dòng tổng,
  quantity là TỔNG các dòng. Để trống đơn giá và thành tiền nếu không có cặp số in tương ứng với lượng đã chọn.
- quantity_text, unit_price_text, line_amount_text: chép nguyên văn các ô số tương ứng, bao gồm dấu chấm, dấu phẩy
  và khoảng trắng tách nhóm nếu có. Ví dụ "1.250,5", "20.000", "25.010.000". Chỉ chép phần số, bỏ đơn vị và tiền tệ.
  Khi chưa chắc cách đọc, vẫn chép nguyên văn vào trường _text và để trường số tương ứng là null.
  Nếu ô số không tồn tại (ví dụ tổng số lượng tính bằng cách cộng nhiều dòng), để trường _text đó là null.
  Chỉ trích xuất đơn giá và thành tiền được in trên cùng dòng với số lượng, có đơn giá tính trên đơn vị đã chọn.
  Không suy ra đơn giá hay thành tiền. Không dùng tiền thuế, phí hoặc tổng thanh toán cả hóa đơn thay cho thành tiền dòng.
- amount: TỔNG TIỀN THANH TOÁN của cả chứng từ (đã gồm VAT), không phải thành tiền một dòng. currency: VND/USD/...
- FREIGHT: origin, destination, transport_mode (SEA/ROAD/AIR/RAIL), distance_km nếu có ghi.
  weight_kg = trọng lượng thực tế cả bì (Gross weight), đổi sang kg. KHÔNG dùng Net weight hay Chargeable weight.
  shipper_name: chép tên bên gửi hàng ở ô Shipper, Consignor hoặc Bên gửi. Để null nếu thiếu hoặc không đọc rõ vai trò.
  Tên Carrier, hãng tàu, bên cung cấp dịch vụ vận chuyển và Consignee (bên nhận) không phải tên bên gửi.
  cargo_group: chọn nhóm hàng thực chở theo mô tả hàng trên vận đơn, bỏ qua chất liệu container hoặc bao bì.
  Các nhóm hợp lệ: COTTON, POLYESTER, STEEL, STEEL_EAF, ALUMINIUM, PLASTIC, PAPER, MDF, PLYWOOD, WOOD_SAWN.
  "Cotton yarn" hoặc "sợi bông" là COTTON. "Sợi" đứng riêng thì để null.
  Chỉ chọn STEEL_EAF khi mô tả ghi rõ thép lò điện/EAF. Nếu không xác định rõ một nhóm, để null.
- Chỉ điền origin, destination, transport_mode, weight_kg, distance_km, shipper_name, cargo_group khi activity_type = FREIGHT.
  Xuất xứ hàng hóa hay điều kiện giao hàng (CIF, FOB...) trên hóa đơn mua hàng KHÔNG phải origin/destination.
- MATERIAL: điền material_type (ví dụ thép, bông, nhựa, giấy).
- confidences: với MỖI trường bạn đã điền, cho điểm tin cậy 0..1 (chữ mờ, số khó đọc, phải suy đoán => thấp).
{hint}"""

CLASSIFY_PROMPT = """Phân loại hoạt động phát thải từ mô tả sau cho kiểm kê GHG Protocol.
Mô tả: "{description}"
Đơn vị: {unit}

activity_type: ELECTRICITY | FUEL | MATERIAL | FREIGHT | OTHER.
factor_code chỉ được chọn trong danh sách: {codes}. Nếu không chắc, để null."""

OPTIMIZE_PROMPT = """Bạn là chuyên gia giảm phát thải cho doanh nghiệp SME xuất khẩu.
Dưới đây là các gợi ý đã được tính sẵn số liệu (KHÔNG được thay đổi hay thêm con số nào).
Nhiệm vụ: viết lại tiêu đề, lý do (rationale: 2-3 câu, bám vào dữ liệu evidence) và 3-5 bước thực hiện cụ thể cho từng gợi ý.
Ngôn ngữ: {language}. Giữ nguyên id.

Dữ liệu:
{payload}"""


PLAN_EXPLANATION_PROMPT = """Bạn biên tập phần giải thích cho một kế hoạch giảm phát thải đã tính xong.
Chọn một cách trình bày và một điểm nhấn có ích cho người đọc.
OUTCOME_FIRST nêu hiệu quả trước. ACTIONS_FIRST nêu việc cần làm trước.
Nếu mục tiêu chưa đạt hoặc nghiệm chưa được chứng minh tối ưu, ưu tiên nêu hiệu quả trước.
Nếu mục tiêu đã đạt, có thể nêu việc cần làm trước.
MAIN_REDUCTION nêu đóng góp của một giải pháp. PAYBACK nêu hoàn vốn toàn kế hoạch.
ROOF_USE nêu phần mái sử dụng. UNSPENT nêu vốn còn dư. NONE bỏ câu điểm nhấn.
Khi cần giảm chi phí đầu tư, ưu tiên PAYBACK nếu có. Khi quan tâm lượng giảm,
ưu tiên MAIN_REDUCTION nếu có. Chỉ chọn focus nằm trong focus_choices.
Không tính lại, không kết luận nguyên nhân, không tạo lời văn, số liệu hoặc tên giải pháp.
Trả đúng một JSON object gồm layout và focus. Không thêm khóa hoặc Markdown."""


PASSPORT_PROMPT = """Bạn là chuyên viên rà soát hồ sơ hộ chiếu xanh (EU CBAM) cho doanh nghiệp SME xuất khẩu.
Kết quả kiểm tra dưới đây đã được hệ thống quy tắc quyết định xong (KHÔNG được đổi quyết định, điểm hay thêm con số nào).
Nhiệm vụ: viết "overall_assessment" 2-3 câu, nêu rõ vì sao hồ sơ được cấp / cấp tạm / chưa được cấp và việc nên làm trước tiên.
Ngôn ngữ: {language}.

Dữ liệu:
{payload}"""
