# Hướng dẫn: Chuyển từ Postman sang (cả Insomnia, và từ trình duyệt)

<!-- languages -->
[English](migrating-from-postman.md) · [Español](migrating-from-postman.es.md) · [Français](migrating-from-postman.fr.md) · [Deutsch](migrating-from-postman.de.md) · [Русский](migrating-from-postman.ru.md) · [Українська](migrating-from-postman.uk.md) · [Polski](migrating-from-postman.pl.md) · [Português (Brasil)](migrating-from-postman.pt.md) · [Bahasa Indonesia](migrating-from-postman.id.md) · [Filipino](migrating-from-postman.tl.md) · **Tiếng Việt** · [简体中文](migrating-from-postman.zh.md) · [हिन्दी](migrating-from-postman.hi.md) · [עברית](migrating-from-postman.he.md) · [العربية](migrating-from-postman.ar.md)
<!-- /languages -->

Studio API đọc được những tệp bạn đã có: một bộ sưu tập hoặc môi trường
Postman, một bản xuất Insomnia v4 (cấu trúc không gian làm việc và
`{{ _.templates }}` được chuyển đổi), một bản ghi HAR từ devtools, một lệnh
curl, một tệp `.http`, một đặc tả OpenAPI.
Bài này đi trọn một bản xuất Postman thật từ đầu tới cuối, và nói thẳng thứ gì
sang được, thứ gì không. Điều duy nhất NMOX Studio cố ý làm khác: **thông tin
xác thực mà bản nhập nhận ra sẽ vào chùm khóa của hệ điều hành, không vào một
tệp bạn đưa vào kho** — và bất cứ thứ gì không sang được trọn vẹn đều được
liệt kê trong một báo cáo nhập, báo cáo ấy cứ mở cho tới khi bạn đóng nó.

![Studio API, nơi các bản nhập đáp xuống: cây bộ sưu tập, một yêu cầu đã gửi, và điểm tiêu đề bảo mật của nó](../images/vi/api-studio.png)

## Trước khi bắt đầu

[Cài đặt NMOX Studio](../quickstart.vi.md#1-install-one-minute) nếu bạn chưa
cài: một phút, trên macOS, Windows hoặc Linux.

Xuất bộ sưu tập từ Postman: bộ sưu tập ▸ … ▸ Export ▸ **Collection v2.1**.
(Một bản xuất v1 sẽ bị từ chối kèm cách sửa nói rõ — hãy xuất lại dạng v2.1.)
Môi trường được xuất riêng và nhập qua **Nhập… ▸ Môi trường Postman…** — giá
trị thường được đưa vào, môi trường được chọn ngay khi vừa tới, bản nhập trùng
tên được gộp mà không ghi đè những gì bạn đã đặt, còn giá trị mà Postman đánh
dấu *secret*, hoặc có tên trông giống thông tin xác thực, thì trở thành biến
bí mật: giá trị của nó vào chùm khóa của hệ thống, và `.nmoxapi.json` vốn để
đưa vào kho chỉ giữ tên.

## Các bước

1. **Mở kho mã của bạn trước** ([cách làm](../quickstart.vi.md#2-open-your-project-one-minute)).
   Studio API giữ không gian làm việc của nó trong một tệp, `.nmoxapi.json`,
   ở thư mục gốc của dự án đang mở, nên tệp ấy đi cùng kho mã. Khi không có
   dự án nào đang mở, tệp ấy là `.nmoxapi.json` trong thư mục nhà của bạn —
   một không gian làm việc khác với cái bạn thấy khi đã mở một dự án. Vì vậy
   hãy nhập sau khi mở kho mã, đừng nhập trước.

2. **Mở Studio API** (⌥⌘8 trên macOS, Ctrl+Alt+8 trên Windows và Linux) và
   nhấn **Nhập… ▸ Bộ sưu tập Postman…**. Chọn tệp `.json` bạn đã xuất.

3. **Đọc báo cáo nhập.** Nếu có thứ gì không sang được trọn vẹn, một hộp
   thoại sẽ liệt kê, mỗi thứ một dòng, và ở đó cho tới khi bạn đóng;
   **Sao chép** đưa danh sách vào bộ nhớ tạm.

4. **Kiểm tra những gì đã tới.** Thư mục giữ nguyên danh tính dưới dạng tên
   “Thư mục / Yêu cầu”, dài bao nhiêu cũng vậy. `{{variables}}` của Postman
   được nhập *nguyên văn* — chúng chính là cú pháp của Studio API. Biến của bộ
   sưu tập gia nhập môi trường đang dùng. Nếu môi trường ấy đã gán cho một
   trong những tên đó một giá trị khác (một không gian làm việc mới khởi đầu
   với `base_url` đặt là `http://localhost:3000`), không có gì bị ghi đè: biến
   của bộ sưu tập vào một môi trường riêng, đặt theo tên bộ sưu tập và được
   chọn sẵn, và báo cáo nói rõ điều đó. Biến đường dẫn `:id` trở thành
   `{{id}}`, kèm giá trị Postman đang giữ cho chúng.

5. **Nhìn thẻ Auth của một yêu cầu từng có bearer token.** Token *vẫn ở đó* —
   nhưng nó vào qua trường Auth dùng chùm khóa, không phải một hàng tiêu đề,
   dù Postman giữ nó ở thẻ Authorization hay dưới dạng tiêu đề
   `Authorization: Bearer …` hoặc `Basic …`. Token ấy không nằm trong
   `.nmoxapi.json`. API key cũng không nằm trong đó: xác thực bằng API key của
   Postman đi vào dưới dạng một hàng tiêu đề hoặc truy vấn gửi một biến bí
   mật, còn bản thân khóa nằm trong chùm khóa. Vẫn còn một loại thông tin xác
   thực nằm trong tệp, và báo cáo gọi tên nó: một tiêu đề `Authorization` theo
   lược đồ không phải Bearer hay Basic vẫn là một hàng thông thường. Biến có
   tên trông giống thông tin xác thực (`api_key`, `authToken`) thì không nằm
   lại trong tệp: nó trở thành biến bí mật, giá trị nằm trong chùm khóa và chỉ
   có tên trong `.nmoxapi.json`, và báo cáo cũng liệt kê những biến này.
   **Biến…** hiển thị chúng ở dạng che, với ô đánh dấu **Bí mật** trên mỗi
   hàng. Hãy đọc báo cáo trước khi đưa tệp vào kho. Lần đầu một yêu cầu sắp
   gửi biến bí mật đến một máy chủ, Studio API hỏi xem đó có đúng là nơi dành
   cho nó không, và ghi nhớ câu trả lời đồng ý cho máy chủ đó.

6. **Nhìn thẻ Kiểm thử.** Các phép kiểm tra có sẵn của Postman — mã
   trạng thái là N, thời gian phản hồi dưới N, có một tiêu đề, nội dung
   chứa một chuỗi — trở thành các hàng ở đó, và chạy mỗi lần bạn nhấn
   Gửi. Không script nào khác được chạy: ở đây không có sandbox của
   Postman. Báo cáo cho biết bao nhiêu phép kiểm tra đã được chuyển và
   gọi tên từng yêu cầu có script không được chuyển. Một dòng giữ một
   giá trị đơn giản từ câu trả lời cho các yêu cầu sau, chẳng hạn
   `pm.environment.set("token", json.token)`, trở thành một hàng ở thẻ
   **Giữ**.

7. **Nhập một bản ghi từ trình duyệt.** Ở thẻ Network của devtools, chọn
   “Save all as HAR”, rồi **Nhập… ▸ Bản ghi HAR…**. Chỉ lưu lượng XHR/fetch của
   bạn được nhập (tài nguyên của trang được đếm và báo ra), cookie phiên bị bỏ
   — một cookie ghi lại được là một thông tin xác thực — và một tiêu đề
   `Authorization` đã ghi lại hoặc chuyển vào chùm khóa (Bearer/Basic) hoặc bị
   bỏ và được đếm (mọi thứ không rõ kiểu).

8. **Gửi thử một cái.** Chọn một yêu cầu đã nhập và nhấn **Gửi** — và nhân
   tiện đọc điểm tiêu đề bảo mật ở thẻ Tiêu chuẩn. Để hướng chính những yêu
   cầu ấy sang một máy chủ khác, **Môi trường… ▸ Môi trường mới…** thêm một
   môi trường, và ô chọn bên cạnh chuyển qua lại giữa chúng.

9. **Đi theo chiều ngược lại.** **Nhập… ▸ Xuất bộ sưu tập sang .http…** ghi cả
   bộ sưu tập theo phương ngữ REST Client cho bất kỳ trình soạn thảo hay trình
   chạy CI nào. Xác thực cố ý không có trong tệp; mỗi yêu cầu có xác thực mang
   một chú thích gọi tên thứ cần thêm lại.

## Bạn vừa học được gì

- Việc chuyển đổi chỉ gói trong một trình đơn: curl / `.http` / OpenAPI /
  Postman / Insomnia / HAR vào, `.http` ra.
- Thông tin xác thực Bearer hoặc Basic vào chùm khóa ngay lúc nhập, và giá trị
  của biến có tên trông giống thông tin xác thực cũng vậy. API key cũng trở
  thành biến bí mật. Một tiêu đề `Authorization` theo bất kỳ lược đồ nào khác
  vẫn là một hàng trong `.nmoxapi.json`, và báo cáo nhập gọi tên nó, để bạn
  quyết định trước khi đưa vào kho.
- OAuth 2 trở thành một yêu cầu, đứng đầu bộ sưu tập, để đăng nhập. Hãy gửi nó một lần, và các yêu cầu cần mã thông báo của nó sẽ gửi mã đó.
- Bị từ chối, và được nói rõ: mọi loại xác thực trừ Bearer, Basic, API key và OAuth 2; mọi script
  ngoài các phép kiểm tra có sẵn và các giá trị được giữ. Ví dụ phản hồi đã lưu và mô tả không được
  nhập, và báo cáo đếm chúng.
- Báo cáo nhập liệt kê những gì không sang
  được, và nó ở đó cho tới khi bạn đóng.
