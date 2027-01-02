# Hướng dẫn: Một mô hình trên máy tính của bạn

<!-- languages -->
[English](local-model.md) · [Español](local-model.es.md) · [Français](local-model.fr.md) · [Deutsch](local-model.de.md) · [Русский](local-model.ru.md) · [Українська](local-model.uk.md) · [Polski](local-model.pl.md) · [Português (Brasil)](local-model.pt.md) · [Bahasa Indonesia](local-model.id.md) · [Filipino](local-model.tl.md) · **Tiếng Việt** · [简体中文](local-model.zh.md) · [हिन्दी](local-model.hi.md) · [עברית](local-model.he.md) · [العربية](local-model.ar.md)
<!-- /languages -->

KVASIR có thể trả lời bằng một mô hình chạy trên máy tính này. Mã của bạn ở lại đây, và bạn không
cần tài khoản hay khóa. Bước lâu nhất là tải về.

## 1. Khởi động một máy chủ có mô hình

Ollama là con đường ngắn nhất. Hãy cài đặt từ <https://ollama.com/download>, rồi gõ trong terminal:

```bash
ollama pull qwen2.5-coder:7b
```

```bash
ollama ls
```

**Bạn thấy:** tên mô hình ở cột đầu tiên. Bạn sẽ cần đúng tên như ở đó. Mô hình này tải về 4,7 GB;
mọi mô hình khác trong thư viện của Ollama biết trò chuyện đều dùng được.

| Máy chủ | Cách khởi động | Địa chỉ cho KVASIR |
|---|---|---|
| Ollama | ứng dụng của nó, hoặc `ollama serve` | `http://localhost:11434/v1` |
| llama.cpp | `llama-server -hf bartowski/SmolLM2-135M-Instruct-GGUF:Q4_K_M --port 8080` | `http://localhost:8080/v1` |
| LM Studio | công tắc **Start server** ở thẻ **Developer** của nó | `http://localhost:1234/v1` |

Dòng của llama.cpp tải về một mô hình rất nhỏ. Nó cho thấy kết nối hoạt động và không giúp gì về mã.

## 2. Cho KVASIR biết

1. Chọn vài dòng mã, nhấp chuột phải và chọn **Hỏi KVASIR về vùng chọn…**. Chưa có gì được thiết lập, và KVASIR nói như vậy. Nhấn **Thiết lập KVASIR…**. Nếu KVASIR đã dùng một AI khác, hãy nhấn **Khóa API…** ở trang cài đặt **Giá & Đám mây**.
2. Chọn **Your own model (OpenAI-compatible)** và gõ địa chỉ trong bảng. Ở **Mô hình cho Nhanh**, gõ tên từ bước đầu tiên.
3. Nhấn **Kiểm tra kết nối**.
4. Nhấn OK.

**Bạn thấy:** *Máy chủ tại localhost:11434 đã trả lời với tư cách mô hình qwen2.5-coder:7b.*

## 3. Hỏi

Gõ một câu hỏi về những dòng đã chọn. Lần đầu, KVASIR cho biết nó gửi gì và gửi tới địa chỉ nào, rồi
xin phép. Sau đó câu trả lời sẽ đến, và bạn có thể hỏi tiếp.

Khi một lần chạy hỏng, thiết bị KVASIR trong giá trả lời bằng chính mô hình đó: nhấn **EXPLAIN**.

## Nếu không có câu trả lời

| Bạn thấy | Nghĩa là |
|---|---|
| *Không có gì đang lắng nghe tại localhost:11434. Máy chủ mô hình của bạn có đang chạy không?* | Máy chủ không chạy, hoặc nghe ở cổng khác. |
| Máy chủ không biết mô hình | Tên khác với tên mà máy chủ liệt kê. |
| Quá lâu sau khi nhấn **Kiểm tra kết nối** | Lần kiểm tra chờ 30 giây, và một mô hình lớn có thể nạp lâu hơn. Nhấn OK rồi hỏi: một câu hỏi được chờ năm phút. |
| Rất lâu không có gì | Câu trả lời đầu tiên phải nạp mô hình. KVASIR chờ năm phút. |

Mỗi đêm, các bài kiểm thử của sản phẩm xin câu trả lời từ một Ollama thật và một máy chủ llama.cpp thật.
LM Studio mô tả cùng giao diện đó trong tài liệu của mình; KVASIR chưa từng chạy với nó.
