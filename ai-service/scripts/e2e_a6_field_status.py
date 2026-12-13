"""E2E A6: trạng thái xanh/vàng của từng trường đi từ AI -> backend -> màn hình nhập liệu.

Cần backend (8080, PostgreSQL) và AI service (8001) đang chạy. Tạo một tổ chức thử, tải 2 chứng từ giả lập của bộ eval,
cho AI đọc qua backend, lưu bản nháp, rồi đọc `GET /documents/{id}/entry` như màn hình nhập liệu:

  1. tự duyệt   : hóa đơn điện đọc đúng -> các ô chính xanh
  2. cần xem    : hóa đơn điện bảng giờ, AI bỏ sót số kWh -> ô kWh vàng kèm lý do
  3. chưa có kết quả: bản nháp cũ không có field_status -> available=false, không ô nào xanh

    python scripts/e2e_a6_field_status.py [--out payloads.json]

Với `--out`, ghi phản hồi `/entry` của 3 trường hợp (dùng làm payload mẫu cho frontend).
"""
import argparse
import json
import sys
import uuid
from pathlib import Path

import httpx

ROOT = Path(__file__).resolve().parent.parent
DATASET = ROOT / "eval" / "dataset"
OK, FAIL = "✔", "✘"
failures = 0


def check(name: str, ok: bool, detail: str = "") -> bool:
    global failures
    failures += 0 if ok else 1
    print(f"  {OK if ok else FAIL} {name}" + (f" ({detail})" if detail else ""))
    return ok


def main():
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    ap = argparse.ArgumentParser()
    ap.add_argument("--backend", default="http://localhost:8080/api/v1")
    ap.add_argument("--out")
    args = ap.parse_args()
    c = httpx.Client(timeout=180)
    be = args.backend

    email, pw = f"a6_{uuid.uuid4().hex[:8]}@example.com", "Passw0rdA6e2e"
    r = c.post(be + "/auth/register", json={"organizationName": "Nhà máy thử A6", "taxCode": "0312345678",
                                            "fullName": "Tester A6", "email": email, "password": pw})
    check("Đăng ký", r.status_code in (200, 201), f"HTTP {r.status_code} {r.text[:160] if r.status_code >= 300 else ''}")
    r = c.post(be + "/auth/login", json={"email": email, "password": pw})
    if not check("Đăng nhập", r.status_code == 200 and "accessToken" in r.json(), f"HTTP {r.status_code}"):
        sys.exit(1)
    auth = {"Authorization": "Bearer " + r.json()["accessToken"]}
    fac = c.post(be + "/facilities", headers=auth, json={"name": "Xưởng 1", "address": "Bình Dương", "country": "VN",
                                                         "gridRegion": "VN"}).json()
    per = c.post(be + "/periods", headers=auth, json={"facilityId": fac["id"], "name": "2025", "startDate": "2025-01-01",
                                                      "endDate": "2025-12-31"})
    if not check("Tạo nhà máy và kỳ báo cáo", per.status_code < 300, f"HTTP {per.status_code}"):
        sys.exit(1)
    period_id = per.json()["id"]

    def draft(fname: str, strip_status: bool = False) -> dict:
        """Tải chứng từ, AI đọc qua backend, lưu bản nháp, trả phản hồi /entry."""
        path = DATASET / fname
        mime = "application/pdf" if path.suffix == ".pdf" else "image/jpeg"
        doc = c.post(be + "/documents", headers=auth, data={"periodId": period_id, "docType": "ELECTRICITY_BILL"},
                     files={"file": (fname, path.read_bytes(), mime)}).json()
        ext = c.post(be + "/ai/extract-invoice", headers=auth, files={"file": (fname, path.read_bytes(), mime)})
        check(f"{fname}: AI đọc qua backend", ext.status_code == 200, f"HTTP {ext.status_code}")
        extraction = ext.json()
        check(f"{fname}: backend giữ field_status/auto_approve khi chuyển tiếp",
              bool(extraction.get("field_status")) and extraction.get("auto_approve") is not None)
        if strip_status:  # mô phỏng bản nháp lưu trước A6
            extraction.pop("field_status", None)
            extraction.pop("auto_approve", None)
        r = c.put(be + f"/documents/{doc['id']}/ai-draft", headers=auth, json=extraction)
        check(f"{fname}: lưu bản nháp", r.status_code == 200, f"HTTP {r.status_code}")
        return c.get(be + f"/documents/{doc['id']}/entry", headers=auth).json()

    print("1. Tự duyệt")
    green = draft("003_E1_ky_lech_clean.pdf")
    fs = green.get("fieldStatus", {})
    check("mô hình có sẵn", green.get("autoApprove", {}).get("available") is True, str(green.get("autoApprove")))
    check("ô kWh và ngày cuối kỳ xanh", fs.get("totalKwh", {}).get("status") == "AUTO_APPROVED"
          and fs.get("endDate", {}).get("status") == "AUTO_APPROVED",
          json.dumps({k: v["status"] for k, v in fs.items()}))
    check("ngày đầu kỳ không lấy từ AI nên không có trạng thái (giao diện coi là vàng)", "startDate" not in fs)

    print("2. Cần xem")
    yellow = draft("001_E0_bang_gio_clean.pdf")
    kwh = yellow.get("fieldStatus", {}).get("totalKwh", {})
    check("ô kWh vàng kèm lý do", kwh.get("status") == "NEEDS_REVIEW" and bool(kwh.get("reasons")), json.dumps(kwh))
    check("cảnh báo AI_UNCERTAIN gắn đúng ô kWh của form", any(i["code"] == "AI_UNCERTAIN" and i["field"] == "totalKwh"
                                                          for i in yellow["issues"]))

    print("3. Chưa có kết quả")
    none = draft("005_E2_english_mwh_clean.pdf", strip_status=True)  # file khác: backend chặn tải trùng
    check("available=false và không ô nào xanh", none.get("autoApprove", {}).get("available") is False
          and none.get("fieldStatus") == {}, json.dumps({"fieldStatus": none.get("fieldStatus"),
                                                          "autoApprove": none.get("autoApprove")}))

    if args.out:
        Path(args.out).write_text(json.dumps({"auto_approved": green, "needs_review": yellow, "no_result": none},
                                             ensure_ascii=False, indent=2), encoding="utf-8")
        print(f"Ghi payload: {args.out}")
    print("ĐẠT" if not failures else f"{failures} kiểm tra KHÔNG ĐẠT")
    sys.exit(1 if failures else 0)


if __name__ == "__main__":
    main()
