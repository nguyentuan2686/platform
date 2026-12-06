# Báo cáo Search Console

Dùng chung cho chiêm tinh và tử vi. Chuẩn bị JSON trả về của Search Analytics với dimension page và JSON chứa mảng URL công khai lấy từ sitemap của trang. Chạy:

    node tools/search-console/report.mjs search-analytics.json public-pages.json

Báo cáo ưu tiên số lượt hiển thị giảm dần, chọn trang có từ 100 lượt hiển thị và CTR dưới 1,5% hoặc vị trí trung bình từ 5 đến 20. Danh sách URL công khai giới hạn phạm vi báo cáo. Chạy thử bộ lọc với:

    node --test tools/search-console/review-pages.test.mjs

Kết nối Search Console và tạo issue hằng tuần sẽ được cấu hình sau khi property của trang đã xác minh và tài khoản dịch vụ có quyền đọc.
