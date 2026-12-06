# Di chuyển test theo mã khi tách Maven module

- Date: 2026-12-03
- Tags: test

## Symptom

JaCoCo báo `reading-core` đạt 70,1% độ phủ dòng trong domain và application sau khi chuyển thêm các kiểu Q&A.

## Root cause

Nhiều kiểu được kiểm tra qua hành vi của `reading-tuvi`. Báo cáo theo module không tính các lượt chạy đó vào độ phủ của `reading-core`.

## Fix

Chuyển test bảng chuyển trạng thái sang cùng module với `QaStatus`. Thêm các ca kiểm tra tên lưu trữ của nguồn câu trả lời, mặc định của chính sách và giới hạn độ dài.

## How to catch earlier

Sau mỗi nhóm file được chuyển, chạy `verify` của module đích. Gate kiểm từng package độc lập. Dùng báo cáo theo lớp để tìm những kiểu dữ liệu từng được bao phủ ở module gọi.

## Escalation

none
