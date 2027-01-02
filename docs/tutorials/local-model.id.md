# Tutorial: Model di komputer Anda sendiri

<!-- languages -->
[English](local-model.md) · [Español](local-model.es.md) · [Français](local-model.fr.md) · [Deutsch](local-model.de.md) · [Русский](local-model.ru.md) · [Українська](local-model.uk.md) · [Polski](local-model.pl.md) · [Português (Brasil)](local-model.pt.md) · **Bahasa Indonesia** · [Filipino](local-model.tl.md) · [Tiếng Việt](local-model.vi.md) · [简体中文](local-model.zh.md) · [हिन्दी](local-model.hi.md) · [עברית](local-model.he.md) · [العربية](local-model.ar.md)
<!-- /languages -->

KVASIR dapat menjawab dengan model yang berjalan di komputer ini. Kode Anda tetap di sini, dan
Anda tidak perlu akun maupun kunci. Langkah terlama adalah pengunduhan.

## 1. Jalankan server dengan sebuah model

Ollama adalah jalan terpendek. Pasang dari <https://ollama.com/download>, lalu ketik di
terminal:

```bash
ollama pull qwen2.5-coder:7b
```

```bash
ollama ls
```

**Terlihat:** nama model di kolom pertama. Anda memerlukannya persis seperti yang tertulis di
sana. Yang ini berukuran unduhan 4,7 GB; model lain dari pustaka Ollama yang bisa mengobrol juga
bisa dipakai.

| Server | Cara menjalankan | Alamat untuk KVASIR |
|---|---|---|
| Ollama | aplikasinya, atau `ollama serve` | `http://localhost:11434/v1` |
| llama.cpp | `llama-server -hf bartowski/SmolLM2-135M-Instruct-GGUF:Q4_K_M --port 8080` | `http://localhost:8080/v1` |
| LM Studio | sakelar **Start server** di tab **Developer** miliknya | `http://localhost:1234/v1` |

Baris llama.cpp mengunduh model yang sangat kecil. Model itu menunjukkan bahwa koneksi berfungsi
dan tidak membantu soal kode.

## 2. Beri tahu KVASIR

1. Pilih beberapa baris kode, klik kanan, lalu pilih **Ask KVASIR Tentang Seleksi…**. Belum ada yang disiapkan, dan KVASIR mengatakannya. Tekan **Siapkan KVASIR…**. Jika KVASIR sudah memakai AI lain, tekan **Kunci API…** di halaman pengaturan **Rack & Awan**.
2. Pilih **Your own model (OpenAI-compatible)** dan ketik alamat dari tabel. Di **Model untuk Cepat**, ketik nama dari langkah pertama.
3. Tekan **Uji Koneksi**.
4. Tekan OK.

**Terlihat:** *Server di localhost:11434 menjawab sebagai model qwen2.5-coder:7b.*

## 3. Bertanya

Ketik pertanyaan tentang baris yang dipilih. Pertama kali, KVASIR menyebutkan apa yang dikirim dan
ke alamat mana, lalu meminta izin. Setelah itu jawabannya datang, dan Anda bisa terus bertanya.

Ketika sebuah jalannya gagal, perangkat KVASIR di rak menjawab dengan model yang sama: tekan
**EXPLAIN**.

## Jika tidak ada jawaban

| Yang Anda lihat | Artinya |
|---|---|
| *Tidak ada yang mendengarkan di localhost:11434. Apakah server model Anda sedang berjalan?* | Server tidak berjalan, atau mendengarkan di porta lain. |
| Server tidak mengenal modelnya | Namanya berbeda dari yang ditampilkan server. |
| Terlalu lama setelah **Uji Koneksi** | Pengujian menunggu 30 detik, dan model besar bisa lebih lama dimuat. Tekan OK lalu bertanya: pertanyaan menunggu lima menit. |
| Lama tidak ada apa-apa | Jawaban pertama memuat modelnya. KVASIR menunggu lima menit. |

Setiap malam, pengujian produk ini meminta jawaban dari Ollama dan server llama.cpp sungguhan.
LM Studio menjelaskan antarmuka yang sama dalam dokumentasinya; KVASIR belum pernah dijalankan
dengannya.
