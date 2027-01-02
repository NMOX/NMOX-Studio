# Mulai cepat: lima menit sampai proyek Anda berjalan

<!-- languages -->
[English](quickstart.md) · [Español](quickstart.es.md) · [Français](quickstart.fr.md) · [Deutsch](quickstart.de.md) · [Русский](quickstart.ru.md) · [Українська](quickstart.uk.md) · [Polski](quickstart.pl.md) · [Português (Brasil)](quickstart.pt.md) · **Bahasa Indonesia** · [Filipino](quickstart.tl.md) · [Tiếng Việt](quickstart.vi.md) · [简体中文](quickstart.zh.md) · [हिन्दी](quickstart.hi.md) · [עברית](quickstart.he.md) · [العربية](quickstart.ar.md)
<!-- /languages -->

Halaman ini membuat salah satu proyek Anda sendiri berjalan di dalam NMOX
Studio. Isinya hanya apa yang Anda perlukan untuk itu.
[Panduan pengguna](user-guide.id.md) adalah manual lengkapnya. Jika Anda
memakai VS Code, baca [Beralih dari VS Code](coming-from-vscode.id.md)
sesudah ini.

<a id="1-install-one-minute"></a>
## 1. Pasang (satu menit)

**macOS, dengan Homebrew:**

```bash
brew install nmox/nmox-studio/nmox-studio
```

Homebrew bertanya sekali apakah Anda memercayai cask ini: jawab `y`. Ia
tidak akan bertanya lagi saat Anda memperbarui.

**macOS, Windows, Linux, tanpa Homebrew:** unduh rilis terbaru untuk sistem
operasi Anda dari
[halaman rilis](https://github.com/NMOX/NMOX-Studio/releases/latest):

| Sistem operasi | Berkas | Lalu |
|---|---|---|
| macOS | `NMOX-Studio-<version>-macos.dmg` | Seret aplikasinya ke Applications. |
| Windows | `NMOX-Studio-<version>-windows-setup.exe` | Jalankan pemasangnya. |
| Debian, Ubuntu | `nmox-studio_<version>_amd64.deb` | `sudo apt install ./nmox-studio_<version>_amd64.deb` |
| Linux lainnya | `NMOX-Studio-<version>-linux.tar.gz` | Buka arsipnya dan jalankan `bin/nmoxstudio`. |

Setiap berkas ini membawa lingkungan Java-nya sendiri, jadi tidak ada
lagi yang perlu Anda pasang. Hanya zip portabel yang memerlukan Java 21
atau lebih baru yang sudah ada di mesin. Proyek Anda tetap memerlukan
alatnya sendiri: proyek JavaScript memerlukan Node dan npm. Halaman
HTML, CSS, dan JavaScript biasa tidak memerlukan satu pun.

Berkas macOS dibuat untuk Apple silicon, berkas Windows untuk x64, dan
berkas Linux untuk x86-64. Di prosesor lain, pakai zip portabel dengan Java
21 atau lebih baru milik Anda sendiri. Ukuran, memori, dan apa yang dikirim
aplikasi lewat jaringan ada di [pertanyaan yang paling dulu
diajukan](faq.md), dalam bahasa Inggris.

Di macOS, aplikasi ini dinotarisasi oleh Apple. Saat pertama kali Anda
membukanya, macOS bertanya apakah akan membuka aplikasi yang diunduh dari
internet: klik **Buka** (*Open*).

Di Windows, pemasangnya belum ditandatangani, jadi pada kali pertama
SmartScreen menampilkan *Windows protected your PC* (Windows melindungi PC
Anda). Klik **More info** (info selengkapnya), lalu **Run anyway** (tetap
jalankan).

<a id="2-open-your-project-one-minute"></a>
## 2. Buka proyek Anda (satu menit)

Jalankan **NMOX Studio**. Ia membuka tiga tab: **Selamat Datang**, **Rak
Tugas**, dan **Peramban**.

Untuk membuka proyek Anda, pilih **Berkas ▸ Buka Folder…** (⌥⌘O di macOS,
Ctrl+Alt+O di Windows dan Linux) lalu pilih foldernya. Anda juga bisa
melakukannya dari terminal, seperti dengan `code .`:

```bash
cd ~/code/my-app
nmox .
```

Perintah itu langsung kembali. Jika NMOX Studio sudah berjalan, ia menerima
foldernya; jika belum, ia dijalankan. Homebrew, pemasang Windows, dan paket
Linux memasukkan `nmox` ke PATH Anda. Untuk pemasangan dari DMG, lihat
[cara memasukkan `nmox` ke PATH Anda](user-guide.id.md#2-first-launch).

Sebuah folder dihitung sebagai proyek jika memuat `package.json`,
`Cargo.toml`, `go.mod`, `pom.xml`, `composer.json`, `pyproject.toml`, atau
salah satu dari 57 berkas proyek lainnya. Folder berisi berkas HTML biasa
juga dihitung.

Tiga hal terjadi ketika Anda membuka sebuah proyek:

- **Studio Proyek**, di sebelah kiri, menampilkan berkas Anda.
- Baris status, di bagian bawah, menampilkan cabang git Anda. Jumlah berkas
  yang berubah ikut tampil setelah folder itu dipercaya, karena
  menghitungnya menjalankan git.
- **Rak Tugas** disiapkan sesuai jenis proyeknya. Proyek Vite mendapat
  konsol Vite, proyek Cargo mendapat jalur jalankan, debug, dan uji, dan
  seterusnya. Folder yang belum menjadi proyek tetapi berisi satu skrip —
  `hello.py`, `app.js`, `main.go` — mendapat perangkat **SOLDER** yang
  sudah disetel untuk menjalankan berkas itu: buka tab **Rak Tugas** dan
  tekan **GO**.

Jika folder itu adalah repositori git yang belum Anda percayai, sebuah
pemberitahuan mengatakan apa saja yang menunggu sampai Anda memercayainya:
jumlah berkas yang berubah, serta hover, pelengkapan kode, dan ke-definisi
untuk bahasa-bahasa yang servernya menjalankan kode proyek. Klik
pemberitahuan itu untuk memutuskan.

Hover, pelengkapan kode, dan ke-definisi datang dari server bahasa. Server
untuk TypeScript dan JavaScript disertakan dalam pemasang untuk macOS,
Windows, dan Linux: berkas `.ts` atau `.js` sudah memilikinya sejak pertama
kali Anda membukanya, tanpa memasang apa pun lagi. Proyek yang sudah
memasang TypeScript 7 memakai kompilernya sendiri begitu Anda memercayainya.

Bila proyek memasang TypeScript 5 atau 6, server bawaan memberi hover dan
pelengkapan kode, dan sebuah pemberitahuan menyebut
`typescript-language-server` untuk sisanya: galat dari versi yang dipakai
proyek Anda. Satu klik memasangnya dengan npm, bersama server ESLint bila
proyek punya konfigurasi ESLint. (Tanpa npm di PATH Anda, klik itu menyalin
perintahnya.) Berkas yang sedang terbuka mendapat kecerdasannya begitu
pemasangan selesai; Anda tidak perlu membukanya lagi. Zip portabel tidak
membawa TypeScript: di sana sebuah pemberitahuan menawarkan pemasangan yang kurang.

<a id="3-run-it-one-minute"></a>
## 3. Jalankan (satu menit)

Tekan **▶** di bilah alat, atau F6. Ia menjalankan proyek Anda sebagaimana
perkakasnya menjalankannya: skrip `dev`, `start`, atau `serve` dari
`package.json`, `cargo run`, `go run`. Ia memakai pengelola paket proyek Anda
sendiri: npm, pnpm, atau yarn, atau bun untuk proyek Bun.

NMOX Studio bertanya apakah Anda memercayai sebuah folder ketika Anda
mengeklik pemberitahuan itu, atau pertama kali Anda menjalankan apa pun di
dalamnya. Proyek yang belum Anda percayai tidak menjalankan kodenya sendiri
sama sekali: tidak ada skrip, build, atau uji, dan juga tidak ada git maupun
server bahasa, karena keduanya menjalankan apa yang disebut proyek itu. Klik
**Percayai Ruang Kerja** untuk kode Anda sendiri.

Jika proyek Anda adalah server pengembangan, alamatnya muncul di baris status
di samping simbol **⇄**, dan halamannya terbuka di tab **Peramban**. Sunting
sebuah berkas lalu simpan, dan halamannya dimuat ulang.

Untuk menghentikan semua yang sedang berjalan, tekan **■** di samping ▶, atau
⌥⌘. (Option, Command, dan titik).

Jika tidak terjadi apa-apa, lihat tab **Keluaran** di bagian bawah. Tab itu
menjelaskan mengapa jalannya tidak bisa dimulai, misalnya karena sebuah
perkakas belum terpasang atau dependensinya belum dipasang, dan menawarkan
untuk memperbaikinya. **Alat ▸ Dokter Lingkungan…** mendaftar setiap perkakas
yang bisa dipakai NMOX Studio dan menunjukkan mana yang sudah terpasang.

<a id="4-find-anything-thirty-seconds"></a>
## 4. Temukan apa saja (tiga puluh detik)

Tekan **⌘I** (Ctrl+I di Windows dan Linux) lalu mengetiklah. Pencarian Cepat
menemukan berkas, tindakan menu, simbol, perangkat rak, server dan perintah
yang sedang berjalan, serta skrip `package.json` Anda. Tekan Enter untuk
membuka atau menjalankan hasilnya.

Tekan **⌘P** untuk membuka berkas menurut namanya.

<a id="5-test-it-thirty-seconds"></a>
## 5. Uji (tiga puluh detik)

Tekan **⌃F6** (Alt+F6 di Windows dan Linux) untuk menjalankan uji proyek
Anda. Untuk melihat setiap uji di proyek sebelum Anda menjalankan satu pun,
buka jendela **Pengujian** dengan ⌥⌘2.

<a id="6-plug-a-cable-one-minute"></a>
## 6. Pasang kabel (satu menit)

Dengan kabel, satu alat menjalankan alat lain. Di sini uji Anda
menjalankan server Anda.

1. Buka tab **Rak Tugas**. Anda butuh dua perangkat: **VERITAS**
   menjalankan uji dan **SURGE** menjalankan server. Jika salah satunya
   tidak ada, klik dua kali di rak perangkat di sebelah kiri.
2. Tekan **Tab**. Rak berbalik dan Anda melihat colokannya. Klik **OK**
   pada VERITAS, lalu **RUN** pada SURGE: itulah kabel Anda.
3. Tekan **Tab** lagi, lalu **TEST** pada VERITAS. Jika uji lolos, server
   berjalan. Jika satu saja gagal, tidak.

Tidak punya proyek dengan uji? Klon repositori NMOX Studio dan buka
[`examples/demo-shop`](../examples/demo-shop/README.md): raknya sudah
dikabeli, dan salah satu ujinya sengaja gagal.

<a id="if-you-have-no-project-handy"></a>
## Jika Anda tidak punya proyek di tangan

- **Berkas ▸ Proyek Baru…** membuat proyek sungguhan dari sebuah templat
  (Angular, Vue, Svelte, React dengan Vite, JavaScript polos, PHP, Elixir
  dengan Mix, dan lainnya). Ia membuat berkasnya, menyiapkan git, dan
  memasang dependensinya.
- **Berkas ▸ Ruang Belajar Baru…** membuka tutorial yang dituntun. *Halaman
  web pertama Anda* ada paling atas di daftar.

<a id="where-to-go-next"></a>
## Ke mana sesudah ini

- **[Rak Tugas](user-guide.id.md#4-the-task-rack)**. Setiap perkakas yang
  Anda jalankan adalah sebuah perangkat di rak, dan kabel di antara perangkat
  merangkainya: misalnya, jalankan uji setiap kali build berhasil.
- **[Penyunting](user-guide.id.md#5-the-editor)**. Termasuk Emmet, contoh
  warna, debugging dengan titik henti untuk Node dan Chrome, dan templat
  Angular.
- **[Studio-studio](user-guide.id.md#6-the-studios)**. Studio API, Studio
  Basis Data, Studio Kontrak dan Studio Blok, serta Papan Tugas.
- **[Glosarium](glossary.id.md)** menjelaskan kata-kata khas produk ini: rak,
  patch, jack, jalur, mengarahkan, KVASIR.
