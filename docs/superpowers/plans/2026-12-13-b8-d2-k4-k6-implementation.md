# Kế hoạch B8, D2, K4, K6 — demo 19/12/2026

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [x]`) syntax for tracking.

**Goal:** Hoàn thành bốn task theo thiết kế đã duyệt, đủ nghiệm thu demo 19/12 và giữ cấu trúc để phát triển tiếp cho thí điểm.

**Architecture:** Bốn kế hoạch độc lập theo thứ tự B8 → D2 → K4 → K6. Chưa thực thi code khi ghi kế hoạch; không đẩy production.

**Tech Stack:** React/TypeScript, Spring Boot, PostgreSQL, SMTP kiểm thử.

**Spec:** [Thiết kế được người dùng duyệt](../specs/2026-12-13-b8-d2-k4-k6-design.md).

## Global Constraints

Đọc Global Constraints trong từng kế hoạch. Dùng worktree/branch `codex/` cho code, giữ nguyên thay đổi có sẵn của người dùng. Không bắt buộc hoàn thành B5/B7/D3 trước demo. Không tuyên bố đủ vận hành doanh nghiệp sau nghiệm thu demo.

## Review Focus

Các rủi ro và test đối chứng nằm trong từng kế hoạch; đặc biệt là session/tenant, null/0, token một lần, concurrency cấp hộ chiếu và tương thích chữ ký/Merkle cũ.

## Thứ tự triển khai

- [x] [B8 — Kiểm tra hồ sơ](2026-12-13-b8-implementation.md): 2 task, card và truy vết qua API thật.
- [x] [D2 — Ràng buộc cơ sở](2026-12-13-d2-implementation.md): 2 task, decimal và form theo cơ sở.
- [x] [K4 — Tài khoản](2026-12-13-k4-implementation.md): 4 task, token/rate limit, JWT version, SMTP và frontend.
- [x] [K6 — Phiên bản hộ chiếu](2026-12-13-k6-implementation.md): 3 task, migration, transaction và xác minh/UI.

Bốn task nghiệp vụ không đồng nghĩa bốn thay đổi nhỏ: K4/K6 chiếm phần lớn công triển khai và kiểm thử. Không cam kết ngày hoàn thành trước khi chạy được môi trường và kiểm chứng từng phần.

## Bàn giao và phương pháp thực thi

Các kế hoạch đã được tự rà soát theo thiết kế, hợp đồng giữa task và các failure mode; không triển khai code trong lượt lập kế hoạch.

Đề xuất **Native**: triển khai tuần tự trong phiên hiện tại theo executing-plans, sau đó một lượt review độc lập toàn nhánh. B8/D2 ổn định trước khi thay đổi auth/passport. Cách khác là **Subagent-driven**, mỗi task có implementer/reviewer riêng; chi phí context cao hơn, review sớm hơn. Người dùng chọn phương pháp trước bước thực thi theo writing-plans.
