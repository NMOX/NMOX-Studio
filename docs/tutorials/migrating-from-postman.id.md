# Tutorial: Pindah dari Postman (juga Insomnia, dan peramban)

<!-- languages -->
[English](migrating-from-postman.md) · [Español](migrating-from-postman.es.md) · [Français](migrating-from-postman.fr.md) · [Deutsch](migrating-from-postman.de.md) · [Русский](migrating-from-postman.ru.md) · [Українська](migrating-from-postman.uk.md) · [Polski](migrating-from-postman.pl.md) · [Português (Brasil)](migrating-from-postman.pt.md) · **Bahasa Indonesia** · [Filipino](migrating-from-postman.tl.md) · [Tiếng Việt](migrating-from-postman.vi.md) · [简体中文](migrating-from-postman.zh.md) · [हिन्दी](migrating-from-postman.hi.md) · [עברית](migrating-from-postman.he.md) · [العربية](migrating-from-postman.ar.md)
<!-- /languages -->

Studio API membaca berkas yang sudah Anda punya: koleksi atau lingkungan Postman,
ekspor Insomnia v4 (struktur ruang kerja dan `{{ _.templates }}` diterjemahkan),
tangkapan HAR dari devtools, perintah curl, berkas `.http`, spesifikasi OpenAPI.
Panduan ini membawa ekspor Postman sungguhan dari awal sampai akhir, dan
mengatakan terus terang apa yang ikut menyeberang dan apa yang tidak. Satu hal
yang sengaja dilakukan NMOX Studio secara berbeda: **kredensial yang dikenali
impor masuk ke gantungan kunci sistem operasi Anda, bukan ke berkas yang Anda
komit** — dan apa pun yang tidak menyeberang utuh didaftar dalam laporan impor
yang tetap terbuka sampai Anda menutupnya.

![Studio API, tempat hasil impor mendarat: pohon koleksi, permintaan yang terkirim, dan nilai tajuk keamanannya](../images/id/api-studio.png)

## Sebelum mulai

[Pasang NMOX Studio](../quickstart.id.md#1-install-one-minute) bila belum: satu
menit, di macOS, Windows, atau Linux.

Ekspor koleksi Anda dari Postman: collection ▸ … ▸ Export ▸ **Collection v2.1**.
(Ekspor v1 ditolak dengan perbaikannya dijelaskan — ekspor ulang sebagai v2.1.)
Lingkungan diekspor terpisah dan diimpor lewat **Impor… ▸ Lingkungan Postman…**
— nilai biasa ikut masuk, lingkungan itu langsung dipilih begitu masuk, impor
dengan nama yang sama digabung tanpa menimpa apa yang sudah Anda setel, dan
nilai yang ditandai Postman sebagai *secret*, atau yang namanya tampak seperti
kredensial, menjadi variabel rahasia: nilainya masuk ke gantungan kunci sistem
Anda, dan `.nmoxapi.json` yang bisa dikomit hanya menyimpan namanya.

## Langkah-langkah

1. **Buka repositori Anda lebih dulu** ([caranya](../quickstart.id.md#2-open-your-project-one-minute)).
   Studio API menyimpan ruang kerjanya dalam satu berkas, `.nmoxapi.json`, di
   tingkat teratas proyek yang sedang terbuka, sehingga ia ikut bersama
   repositori. Bila tidak ada proyek yang terbuka, berkasnya adalah
   `.nmoxapi.json` di folder beranda Anda — ruang kerja yang berbeda dari yang
   Anda lihat setelah sebuah proyek terbuka. Jadi, lakukan impor setelah Anda
   membuka repositori, bukan sebelumnya.

2. **Buka Studio API** (⌥⌘8 di macOS, Ctrl+Alt+8 di Windows dan Linux) dan tekan
   **Impor… ▸ Koleksi Postman…**. Pilih `.json` hasil ekspor Anda.

3. **Baca laporan impor.** Bila ada yang tidak menyeberang utuh, sebuah dialog
   mendaftarnya, satu baris untuk tiap hal, dan tetap ada sampai Anda
   menutupnya; **Salin** menaruh daftar itu di papan klip Anda.

4. **Periksa apa yang masuk.** Folder mempertahankan identitasnya sebagai nama
   “Folder / Permintaan”, sepanjang apa pun. `{{variables}}` Postman diimpor
   *apa adanya* — itu memang sintaks Studio API sendiri. Variabel koleksi
   bergabung ke lingkungan aktif Anda. Bila lingkungan itu sudah memberi nilai
   lain untuk salah satu nama tersebut (ruang kerja baru dimulai dengan
   `base_url` disetel ke `http://localhost:3000`), tidak ada yang ditimpa:
   variabel koleksi masuk ke lingkungannya sendiri, yang dinamai menurut
   koleksinya dan langsung dipilih, dan laporan mengatakannya. Variabel jalur
   `:id` menjadi `{{id}}`, dengan nilai yang dipegang Postman untuknya.

5. **Lihat tab Auth pada permintaan yang tadinya punya token bearer.** Tokennya
   *ada* — tetapi ia masuk lewat medan Auth yang didukung gantungan kunci, bukan
   baris tajuk, entah Postman menyimpannya di tab Authorization miliknya atau
   sebagai tajuk `Authorization: Bearer …` atau `Basic …`. Token itu tidak ada
   di `.nmoxapi.json`. Kunci API pun tidak ada di sana: auth kunci API dari
   Postman masuk sebagai baris tajuk atau kueri yang mengirim variabel rahasia,
   sedangkan kuncinya sendiri ada di gantungan kunci. Satu jenis kredensial
   tetap ada di berkas, dan laporan menyebutnya: tajuk `Authorization` dengan
   skema selain Bearer atau Basic tetap menjadi baris biasa. Variabel yang
   namanya tampak seperti kredensial (`api_key`, `authToken`) tidak tinggal di
   berkas: ia menjadi variabel rahasia, nilainya di gantungan kunci dan hanya
   namanya di `.nmoxapi.json`, dan laporan mendaftar yang ini juga.
   **Variabel…** menampilkannya tersamar, dengan kotak centang **Rahasia** di
   setiap baris. Baca laporan itu sebelum Anda mengomit berkasnya. Saat sebuah
   permintaan untuk pertama kalinya akan mengirim variabel rahasia ke suatu
   host, Studio API bertanya apakah memang ke sana tempatnya, lalu mengingat
   jawaban ya untuk host itu.

6. **Lihat tab Pengujian.** Pemeriksaan bawaan Postman — kode status
   adalah N, waktu tanggapan di bawah N, sebuah tajuk ada, badan memuat
   sebuah string — menjadi baris di sana, dan dijalankan pada setiap
   pengiriman. Tidak ada skrip lain yang dijalankan: tidak ada sandbox
   Postman di sini. Laporan mengatakan berapa pemeriksaan yang
   diterjemahkan dan menyebut setiap permintaan yang skripnya tidak
   diterjemahkan. Baris yang menyimpan nilai sederhana dari jawaban
   untuk permintaan berikutnya, misalnya
   `pm.environment.set("token", json.token)`, menjadi baris di tab
   **Simpan**.

7. **Impor tangkapan peramban.** Di tab Network devtools, “Save all as HAR”, lalu
   **Impor… ▸ Tangkapan HAR…**. Hanya lalu lintas XHR/fetch Anda yang diimpor (aset
   halaman dihitung dan disebutkan), cookie sesi dibuang — cookie yang tertangkap
   adalah kredensial — dan `Authorization` yang terekam entah dipindah ke gantungan
   kunci (Bearer/Basic) atau dibuang dan dihitung (apa pun yang buram).

8. **Kirim satu.** Pilih permintaan hasil impor dan tekan **Kirim** — dan
   sekalian baca nilai tajuk keamanannya di tab Standar. Untuk mengarahkan
   permintaan yang sama ke server lain, **Lingkungan… ▸ Lingkungan baru…**
   menambahkan sebuah lingkungan, dan pemilih di sebelahnya berpindah di antara
   lingkungan-lingkungan itu.

9. **Ke arah sebaliknya.** **Impor… ▸ Ekspor koleksi ke .http…** menulis seluruh
   koleksi dalam dialek REST Client untuk penyunting atau runner CI mana pun.
   Autentikasi sengaja tidak dimasukkan ke berkas; setiap permintaan yang
   berautentikasi membawa komentar yang menyebut apa yang perlu ditambahkan lagi.

## Yang baru saja Anda pelajari

- Pindah cukup lewat satu menu: curl / `.http` / OpenAPI / Postman / Insomnia /
  HAR masuk, `.http` keluar.
- Kredensial Bearer atau Basic masuk ke gantungan kunci saat impor, begitu juga
  nilai variabel yang namanya tampak seperti kredensial. Kunci API juga menjadi
  variabel rahasia. Tajuk `Authorization` dengan skema lain apa pun tetap
  menjadi baris di `.nmoxapi.json`, dan laporan impor menyebutnya, sehingga Anda
  memutuskan sebelum mengomit.
- OAuth 2 menjadi satu permintaan, yang pertama di koleksi, untuk masuk. Kirim sekali, lalu permintaan yang memerlukan tokennya mengirimkannya.
- Ditolak, dan dikatakan: setiap tipe auth selain Bearer, Basic, kunci API, dan OAuth 2; skrip apa pun di luar pemeriksaan bawaan dan nilai yang disimpan. Contoh tanggapan tersimpan dan deskripsi tidak diimpor, dan
  laporan menghitungnya.
- Laporan impor mendaftar apa yang tidak
  menyeberang, dan tetap ada sampai Anda menutupnya.
