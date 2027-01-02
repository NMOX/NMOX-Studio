# Bắt đầu nhanh: năm phút để dự án của bạn chạy

<!-- languages -->
[English](quickstart.md) · [Español](quickstart.es.md) · [Français](quickstart.fr.md) · [Deutsch](quickstart.de.md) · [Русский](quickstart.ru.md) · [Українська](quickstart.uk.md) · [Polski](quickstart.pl.md) · [Português (Brasil)](quickstart.pt.md) · [Bahasa Indonesia](quickstart.id.md) · [Filipino](quickstart.tl.md) · **Tiếng Việt** · [简体中文](quickstart.zh.md) · [हिन्दी](quickstart.hi.md) · [עברית](quickstart.he.md) · [العربية](quickstart.ar.md)
<!-- /languages -->

Trang này giúp một dự án của chính bạn chạy được trong NMOX Studio. Nó chỉ
nói những gì bạn cần cho việc đó. [Hướng dẫn sử dụng](user-guide.vi.md) là
cẩm nang đầy đủ. Nếu bạn dùng VS Code, hãy đọc tiếp
[Chuyển từ VS Code sang](coming-from-vscode.vi.md).

<a id="1-install-one-minute"></a>
## 1. Cài đặt (một phút)

**macOS, với Homebrew:**

```bash
brew install nmox/nmox-studio/nmox-studio
```

Homebrew hỏi một lần xem bạn có tin cask này không: trả lời `y`. Nó sẽ
không hỏi lại khi bạn cập nhật.

**macOS, Windows, Linux, không dùng Homebrew:** tải bản phát hành mới nhất
cho hệ điều hành của bạn từ
[trang các bản phát hành](https://github.com/NMOX/NMOX-Studio/releases/latest):

| Hệ điều hành | Tệp | Sau đó |
|---|---|---|
| macOS | `NMOX-Studio-<version>-macos.dmg` | Kéo ứng dụng vào Applications. |
| Windows | `NMOX-Studio-<version>-windows-setup.exe` | Chạy trình cài đặt. |
| Debian, Ubuntu | `nmox-studio_<version>_amd64.deb` | `sudo apt install ./nmox-studio_<version>_amd64.deb` |
| Linux khác | `NMOX-Studio-<version>-linux.tar.gz` | Giải nén rồi chạy `bin/nmoxstudio`. |

Mỗi tệp trên đều mang sẵn môi trường chạy Java của riêng nó, nên bạn
không phải cài thêm gì. Chỉ bản zip di động mới cần Java 21 trở lên có
sẵn trên máy. Các dự án của bạn vẫn cần công cụ riêng: một dự án
JavaScript cần Node và npm. Một trang HTML, CSS và JavaScript đơn giản
thì không cần công cụ nào.

Tệp cho macOS được dựng cho Apple silicon, tệp cho Windows cho x64, còn các
tệp cho Linux cho x86-64. Trên bộ xử lý khác, hãy dùng bản zip di động cùng
Java 21 trở lên của riêng bạn. Dung lượng, bộ nhớ và những gì ứng dụng gửi
qua mạng có trong [những câu hỏi mọi người hỏi trước tiên](faq.md), bằng
tiếng Anh.

Trên macOS, ứng dụng đã được Apple công chứng. Lần đầu bạn mở nó, macOS hỏi
có mở một ứng dụng tải về từ internet không: bấm **Mở** (Open).

Trên Windows, trình cài đặt chưa được ký, nên lần đầu SmartScreen báo
*Windows protected your PC* (Windows đã bảo vệ PC của bạn). Bấm **More
info** (thông tin thêm), rồi **Run anyway** (vẫn chạy).

<a id="2-open-your-project-one-minute"></a>
## 2. Mở dự án của bạn (một phút)

Khởi động **NMOX Studio**. Nó mở ba thẻ: **Chào mừng**, **Giá tác vụ** và
**Trình duyệt**.

Để mở dự án, chọn **Tệp ▸ Mở thư mục…** (⌥⌘O trên macOS, Ctrl+Alt+O trên
Windows và Linux) rồi chọn thư mục của nó. Bạn cũng có thể làm việc này từ
dòng lệnh, giống như với `code .`:

```bash
cd ~/code/my-app
nmox .
```

Lệnh trả về ngay. Nếu NMOX Studio đang chạy, nó nhận thư mục đó; nếu chưa,
nó sẽ khởi động. Homebrew, trình cài đặt Windows và các gói Linux đưa `nmox`
vào PATH của bạn. Với bản cài từ DMG, xem
[đưa `nmox` vào PATH](user-guide.vi.md#2-first-launch).

Một thư mục được coi là dự án nếu nó có `package.json`, `Cargo.toml`,
`go.mod`, `pom.xml`, `composer.json`, `pyproject.toml` hoặc một trong 57 tệp
dự án khác. Một thư mục toàn tệp HTML thuần cũng được tính.

Khi bạn mở một dự án, ba việc xảy ra:

- **Studio dự án**, ở bên trái, hiện các tệp của bạn.
- Thanh trạng thái, ở phía dưới, hiện nhánh git của bạn. Số tệp đã thay đổi
  hiện thêm bên cạnh khi thư mục đã được tin cậy, vì đếm chúng phải chạy
  git.
- **Giá tác vụ** được dựng sẵn theo loại dự án. Một dự án Vite nhận một
  bảng điều khiển Vite, một dự án Cargo nhận các làn chạy, gỡ lỗi và kiểm
  thử, và cứ thế. Một thư mục chưa phải là dự án nhưng có đúng một script —
  `hello.py`, `app.js`, `main.go` — nhận một thiết bị **SOLDER** đã chỉnh
  sẵn để chạy tệp đó: mở thẻ **Giá tác vụ** rồi nhấn **GO**.

Nếu thư mục là một kho git mà bạn chưa tin cậy, một thông báo cho biết những
gì đang chờ điều đó: số tệp đã thay đổi, cùng chú giải khi rê chuột, gợi ý
hoàn thành mã và đi tới định nghĩa cho những ngôn ngữ có máy chủ chạy mã của
dự án. Bấm vào thông báo để quyết định.

Chú giải khi rê chuột, gợi ý hoàn thành mã và đi tới định nghĩa đến từ các
máy chủ ngôn ngữ. Máy chủ cho TypeScript và JavaScript có sẵn trong bộ cài
cho macOS, Windows và Linux: một tệp `.ts` hoặc `.js` có đủ những thứ đó
ngay lần đầu bạn mở, không phải cài gì thêm. Một dự án đã cài TypeScript 7
dùng trình biên dịch của chính nó ngay khi bạn tin cậy dự án.

Nếu dự án cài TypeScript 5 hoặc 6, máy chủ có sẵn cho chú giải và gợi ý hoàn
thành mã, và một thông báo nêu tên `typescript-language-server` cho phần còn
lại: các lỗi của phiên bản mà dự án của bạn dùng. Một cú bấm sẽ cài nó bằng
npm, cùng với máy chủ của ESLint khi dự án có cấu hình ESLint. (Nếu PATH của
bạn không có npm, cú bấm sẽ sao chép câu lệnh.) Các tệp đang mở có được trí
tuệ của chúng khi cài xong; bạn không phải mở lại. Bản zip di động không kèm
TypeScript: ở đó một thông báo đề nghị cài phần còn thiếu.

<a id="3-run-it-one-minute"></a>
## 3. Chạy nó (một phút)

Nhấn **▶** trên thanh công cụ, hoặc F6. Nó chạy dự án của bạn theo đúng cách
các công cụ của dự án chạy nó: kịch bản `dev`, `start` hoặc `serve` trong
`package.json`, `cargo run`, `go run`. Nó dùng chính trình quản lý gói của
dự án: npm, pnpm hoặc yarn, hoặc bun với một dự án Bun.

NMOX Studio hỏi bạn có tin cậy một thư mục không khi bạn bấm vào thông báo
đó, hoặc lần đầu bạn chạy bất cứ thứ gì trong đó. Một dự án bạn chưa tin cậy
không chạy chút mã nào của chính nó: không kịch bản, không lần dựng, không
kiểm thử, và cũng không git hay máy chủ ngôn ngữ, vì cả hai đều chạy những
gì dự án chỉ ra. Bấm **Tin cậy không gian làm việc** cho mã của chính bạn.

Nếu dự án của bạn là một máy chủ phát triển, địa chỉ của nó hiện trên thanh
trạng thái cạnh ký hiệu **⇄**, và trang mở ra trong thẻ **Trình duyệt**. Sửa
một tệp rồi lưu, trang sẽ tải lại.

Để dừng mọi thứ đang chạy, nhấn **■** cạnh ▶, hoặc ⌥⌘. (Option, Command và
dấu chấm).

Nếu không có gì xảy ra, hãy xem thẻ **Output** ở phía dưới. Nó giải thích
vì sao lượt chạy không khởi động được, chẳng hạn một công cụ chưa được cài
hoặc các phụ thuộc chưa được cài, và đề nghị sửa giúp. **Công cụ ▸ Trình
chẩn đoán môi trường…** liệt kê mọi công cụ NMOX Studio có thể dùng và cho
biết cái nào đã được cài.

<a id="4-find-anything-thirty-seconds"></a>
## 4. Tìm bất cứ thứ gì (ba mươi giây)

Nhấn **⌘I** (Ctrl+I trên Windows và Linux) rồi gõ. Tìm kiếm nhanh tìm ra
tệp, hành động trong trình đơn, ký hiệu, thiết bị trên giá, các máy chủ và
lệnh đang chạy, và các kịch bản trong `package.json` của bạn. Nhấn Enter để
mở hoặc chạy kết quả.

Nhấn **⌘P** để mở một tệp theo tên.

<a id="5-test-it-thirty-seconds"></a>
## 5. Kiểm thử nó (ba mươi giây)

Nhấn **⌃F6** (Alt+F6 trên Windows và Linux) để chạy các bài kiểm thử của dự
án. Để thấy mọi bài kiểm thử trong dự án trước khi chạy bài nào, hãy mở cửa
sổ **Kiểm thử** bằng ⌥⌘2.

<a id="6-plug-a-cable-one-minute"></a>
## 6. Cắm một sợi cáp (một phút)

Với một sợi cáp, công cụ này khởi động công cụ kia. Ở đây các bài kiểm thử
khởi động máy chủ của bạn.

1. Mở thẻ **Giá tác vụ**. Bạn cần hai thiết bị: **VERITAS** chạy các bài
   kiểm thử và **SURGE** chạy máy chủ. Nếu thiếu một cái, nhấp đúp vào nó
   trên kệ bên trái.
2. Nhấn **Tab**. Giá quay lại và bạn thấy các giắc cắm. Nhấp **OK** trên
   VERITAS, rồi **RUN** trên SURGE: đó là sợi cáp của bạn.
3. Nhấn **Tab** lần nữa, rồi **TEST** trên VERITAS. Khi các bài kiểm thử
   đạt, máy chủ khởi động. Khi một bài hỏng, nó không khởi động.

Chưa có dự án nào có kiểm thử? Hãy clone kho mã của NMOX Studio và mở
[`examples/demo-shop`](../examples/demo-shop/README.md): giá của nó đã
được cắm cáp sẵn, và một bài kiểm thử của nó cố ý hỏng.

<a id="if-you-have-no-project-handy"></a>
## Nếu bạn chưa có sẵn dự án nào

- **Tệp ▸ Dự án mới…** tạo một dự án thật từ một mẫu (Angular, Vue, Svelte,
  React với Vite, JavaScript thuần, PHP, Elixir với Mix và nhiều nữa). Nó
  tạo các tệp, thiết lập git và cài các phụ thuộc.
- **Tệp ▸ Không gian học tập mới…** mở một bài hướng dẫn có dắt tay. *Trang
  web đầu tiên của bạn* đứng đầu danh sách.

<a id="where-to-go-next"></a>
## Đi đâu tiếp theo

- **[Giá tác vụ](user-guide.vi.md#4-the-task-rack)**. Mỗi công cụ bạn chạy
  là một thiết bị trên giá, và dây nối giữa các thiết bị xâu chúng thành
  chuỗi: chẳng hạn, chạy các bài kiểm thử mỗi khi bản dựng thành công.
- **[Trình soạn thảo](user-guide.vi.md#5-the-editor)**. Có Emmet, ô màu,
  gỡ lỗi bằng điểm dừng cho Node và Chrome, và khuôn mẫu Angular.
- **[Các studio](user-guide.vi.md#6-the-studios)**. Studio API, Studio cơ sở
  dữ liệu, Studio hợp đồng và Studio khối, cùng Bảng công việc.
- **[Bảng thuật ngữ](glossary.vi.md)** giải thích những từ riêng của sản
  phẩm: giá, bản đấu nối, giắc, làn, nhắm, KVASIR.
