# Kiểm tra mock gọi đúng overload sau khi đổi chữ ký

- Date: 2026-12-03
- Tags: test

## Symptom

`MailCapProblemTest` nhận HTTP 202 thay vì 429 sau khi controller truyền site cho luồng gửi magic link.

## Root cause

Lệnh `doThrow` dùng bốn matcher `any()` nên vẫn biên dịch sau khi đổi chữ ký. Mockito gắn stub vào overload bốn tham số, trong khi controller gọi overload năm tham số để truyền cả site và địa chỉ client.

## Fix

Stub đúng overload năm tham số và dùng `eq(Site.TUVI)` để kiểm tra site mặc định của client cũ.

## How to catch earlier

Khi đổi chữ ký một phương thức có overload, kiểm cả `when`, `doThrow` và `verify` của từng lớp gọi. Chạy test controller có stub để xác nhận luồng lỗi còn được kích hoạt.

## Escalation

none
