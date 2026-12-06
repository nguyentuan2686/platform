# Giữ thứ tự đầu vào khi so sánh prompt

- Date: 2026-12-03
- Tags: test

## Symptom

Fixture prompt trả phí khớp trên một lần chạy nhưng khác thứ tự hai năm ở lần khác.

## Root cause

Test truyền `Map.of` vào bộ dựng ngữ cảnh. Thứ tự duyệt của map đó có thể khác giữa hai tiến trình JVM. Luồng thực tế đã truyền các năm theo thứ tự.

## Fix

Test truyền map sắp theo năm và giữ nguyên nội dung fixture.

## How to catch earlier

Khi so sánh từng ký tự, dùng đầu vào có thứ tự tường minh và chạy lại fixture trong một tiến trình mới.

## Escalation

none
