# Hướng dẫn: KVASIR — trình giải thích lỗi bằng AI

<!-- languages -->
[English](kvasir.md) · [Español](kvasir.es.md) · [Français](kvasir.fr.md) · [Deutsch](kvasir.de.md) · [Русский](kvasir.ru.md) · [Українська](kvasir.uk.md) · [Polski](kvasir.pl.md) · [Português (Brasil)](kvasir.pt.md) · [Bahasa Indonesia](kvasir.id.md) · [Filipino](kvasir.tl.md) · **Tiếng Việt** · [简体中文](kvasir.zh.md) · [हिन्दी](kvasir.hi.md) · [עברית](kvasir.he.md) · [العربية](kvasir.ar.md)
<!-- /languages -->

KVASIR là một thiết bị trên giá, đọc lần chạy hỏng gần nhất của bạn rồi hỏi AI
của bạn — Claude, ChatGPT hoặc Gemini — xem đã sai ở đâu. Đây là trợ giúp AI
theo đúng ẩn dụ của giá: một nút bấm, một cổng đồng ý rõ ràng và một màn hình
LCD trung thực — không tệp dự án hay bí mật nào bị gửi đi, chỉ có phần ngữ
cảnh lỗi đã được giới hạn.

![KVASIR đang giải thích một lần chạy hỏng thật: chẩn đoán đã được cho phép và cách sửa trên mặt máy](../images/vi/kvasir-explain.png)

## Trước khi bắt đầu

Bạn cần một khóa API từ một trong ba nhà cung cấp mà KVASIR nói chuyện được:
Anthropic (Claude), OpenAI (ChatGPT) hoặc Google (Gemini). Với máy chủ mô hình của riêng bạn (Ollama, LM Studio, bất kỳ máy chủ nào tương thích OpenAI) thì không cần khóa: chọn nó trong **KEY…** rồi nhập địa chỉ và tên mô hình. Nhấn **KEY…** trên
mặt máy để chọn nhà cung cấp và lưu khóa của họ vào chùm khóa của hệ điều hành,
hoặc export biến môi trường của nhà cung cấp —
`ANTHROPIC_API_KEY` / `CLAUDE_API_KEY`, `OPENAI_API_KEY` /
`CHATGPT_API_KEY`, hoặc `GEMINI_API_KEY` / `GOOGLE_API_KEY`. Lựa chọn nhà cung
cấp áp dụng cho mọi gương mặt của KVASIR và cũng nằm ở Tùy chọn ▸ Giá & Đám mây.

Để dùng một mô hình trên máy tính này, hãy theo [trang riêng của nó](local-model.vi.md).

## Các bước

1. **Gây ra một lần hỏng.** Chạy thứ gì đó thất bại — một lần dựng có lỗi cú
   pháp, một bài kiểm thử ném ngoại lệ. Hộp đen của giá ghi lại lệnh, mã thoát
   và tối đa năm dòng đầu ra cho biết điều gì đã sai.

2. **Gắn KVASIR** từ bảng chọn (nhóm OBSERVE) và nhấn **EXPLAIN**.

3. **Đồng ý (lần đầu).** KVASIR có hộp thoại đồng ý một lần của riêng nó, theo
   từng nhà cung cấp, gọi tên bên sẽ nhận dữ liệu và nói rõ đúng những gì rời
   khỏi máy bạn: lệnh bị hỏng, mã thoát của nó, tối đa 5 dòng đầu ra của nó, tên
   thiết bị và tên dự án — ngoài ra không có gì (không mã nguồn, không biến môi
   trường). Những gì trông giống khóa hoặc mật khẩu sẽ được bỏ đi trước. Lòng
   tin không gian làm việc canh việc *chạy* mã; còn luồng dữ liệu đi ra ngoài
   này có cổng riêng.

4. **Đọc phán quyết.** Một chẩn đoán ngắn hiện trên màn hình LCD nhiều dòng;
   nhấn **VIEW** để mở phần giải thích đầy đủ trong một cửa sổ hội thoại. Núm **MODEL** chọn FAST
   (mặc định) hoặc DEEP — Haiku / Sonnet, GPT-6.1 Terra / GPT-6.1 Sol, hoặc Gemini
   Flash / Pro, tùy nhà cung cấp bạn đã chọn.

## Bạn vừa học được gì

- KVASIR không tốn gì lúc khởi động và không gọi mạng nếu chưa nhấn nút — cả
  cổng khóa lẫn cổng đồng ý đều được thực thi.
- Khóa chỉ đi trong tiêu đề xác thực của nhà cung cấp (`x-api-key`,
  `Authorization: Bearer`, `x-goog-api-key`) — không bao giờ trong URL, phần
  thân hay nhật ký.
- Khóa không bao giờ đi lạc sang nhà cung cấp khác, và sự đồng ý tính theo
  từng nhà cung cấp: đồng ý với Anthropic không có nghĩa là đồng ý với Google
  hay OpenAI.
- Khi có trục trặc, nó nói thật: thiếu khóa, chưa đồng ý, không có gì để giải
  thích, mất mạng và bị từ chối, mỗi trường hợp đều có một thông báo LCD rõ ràng.

## Tiếp theo

- Đấu dây để khỏi phải bấm: một dây `VERITAS FAIL → KVASIR EXPLAIN` tự giải
  thích một lần chạy kiểm thử hỏng (đường dây không bao giờ hỏi và bị giới hạn
  một lần mỗi 30 giây); đầu ra OUT của nó cấp cho MONITOR/PHOSPHOR.
