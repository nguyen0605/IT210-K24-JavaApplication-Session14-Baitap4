# Bài 4 - Giỏ hàng tạm và đồng bộ kho

## Phần 1 - Phân tích và đề xuất

### I/O

Input:

- `customerId`: khách hàng checkout.
- `productId`: sản phẩm cần giữ.
- `quantity`: số lượng cần giữ.

Output:

- Reserve thành công: tạo bản ghi giữ hàng có hạn 15 phút, giảm tồn kho khả dụng hoặc tăng số lượng đang giữ.
- Thanh toán thành công: reservation chuyển sang `PAID`, hàng đã được chốt vĩnh viễn.
- Quá hạn/hủy: reservation chuyển sang `RELEASED`, hàng được hoàn lại.
- Sản phẩm bị xóa hoặc session khách hàng timeout: không crash, ghi trạng thái lỗi hoặc hoàn theo dữ liệu reservation còn lưu trong DB.

### Giải pháp 1 - Transaction ngắn + trạng thái Pending

Khi checkout, mở transaction ngắn, khóa dòng sản phẩm, kiểm tra tồn kho, trừ phần khả dụng và tạo reservation `PENDING` có `expiresAt = now + 15 minutes`. Không giữ transaction trong 15 phút.

Khi thanh toán, mở transaction mới, khóa reservation, nếu chưa quá hạn thì chuyển sang `PAID`. Nếu quá hạn thì release trước và yêu cầu khách tạo checkout mới.

### Giải pháp 2 - Scheduled Task quét reservation hết hạn

Một job chạy định kỳ tìm các reservation `PENDING` đã hết hạn. Với từng reservation, mở transaction ngắn, khóa reservation và product, cộng lại kho, đổi trạng thái `RELEASED`.

Có thể dùng Hibernate Interceptor cho một số hook lifecycle, nhưng release theo thời gian phù hợp hơn với scheduled task vì nghiệp vụ phụ thuộc `expiresAt`.

## Phần 2 - So sánh và lựa chọn

| Tiêu chí | Pending + Transaction ngắn | Scheduled release |
| --- | --- | --- |
| Tốc độ xử lý | Nhanh, chỉ khóa trong lúc ghi DB | Tốn thêm job nền nhưng không ảnh hưởng nhiều request chính |
| An toàn dữ liệu | Cao nếu có lock và rollback đúng | Cao, xử lý được khách bỏ checkout hoặc session timeout |
| Tài nguyên bộ nhớ | Thấp, không giữ session/transaction lâu | Thấp, job xử lý theo batch |
| Bảo trì code | Dễ hiểu, nằm trong service checkout/payment | Cần thêm job vận hành nhưng rõ trách nhiệm |

Lựa chọn phù hợp cho thương mại điện tử traffic cao: kết hợp cả hai. Request chính dùng transaction ngắn và trạng thái `PENDING`; scheduled task chịu trách nhiệm hoàn kho các reservation hết hạn. Thiết kế này tránh long-running transaction và vẫn không thất thoát tồn kho.

## Phần 3 - Thiết kế luồng

### Reserve

1. Mở transaction.
2. Khóa `Product` bằng `PESSIMISTIC_WRITE`.
3. Kiểm tra sản phẩm tồn tại và còn đủ hàng.
4. Trừ `stock`.
5. Tạo `CartReservation(PENDING, expiresAt)`.
6. Commit.

### Pay

1. Mở transaction.
2. Khóa reservation.
3. Nếu không tồn tại hoặc không còn `PENDING`, báo lỗi.
4. Nếu quá hạn, release và rollback/commit trạng thái release, báo hết hạn.
5. Nếu hợp lệ, chuyển sang `PAID`.
6. Commit.

### Release expired

1. Job tìm reservation `PENDING` đã quá hạn.
2. Với từng reservation, mở transaction riêng.
3. Khóa reservation và product.
4. Cộng lại stock nếu product còn tồn tại.
5. Chuyển reservation sang `RELEASED`; nếu product đã bị xóa, chuyển `RELEASE_FAILED`.
6. Commit hoặc rollback khi lỗi.

Triển khai nằm trong `src/main/java/com/rikkei/ss14/ReservationService.java` và `ReservationCleanupJob.java`.
