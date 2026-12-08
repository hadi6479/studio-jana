# Studio Jana — app Android untuk jana video & gambar AI

## Fungsi
- **Jana Video (Omni 1.2 melalui API KZMart)** — image to video, 1 hingga 4 video sekali tekan.
  - Mod *Frame pertama* (`sfv`): 1 gambar dijadikan frame pertama video.
  - Mod *Ingredients* (`i2v`): sehingga 4 gambar dijadikan bahan.
  - Nisbah 9:16 / 16:9, resolusi 720p / 1080p.
- **Jana Gambar (Gemini Nano Banana)** — 4 gambar sekali tekan, berdasarkan gambar rujukan.
- **Auto Prompt** — AI (Gemini, free tier) tulis prompt daripada gambar rujukan. Prompt juga boleh ditulis sendiri.
- **Latar belakang** — generate tetap berjalan walaupun app ditutup (WorkManager + notifikasi).
- **Auto simpan** — setiap video dan gambar disimpan dalam app (Galeri). Ia hanya hilang bila anda tekan **Padam**.
- Galeri boleh main video, lihat gambar, salin prompt, kongsi, padam dan cuba semula yang gagal.

## Cara dapatkan APK tanpa PC (GitHub)
1. Buat akaun di github.com, kemudian buat repo baharu (contoh `studio-jana`).
2. Muat naik semua fail dalam folder ini ke repo tu (Add file → Upload files). Pastikan folder `.github` turut dimuat naik.
3. Pergi ke tab **Actions**. Build akan berjalan sendiri (~5–8 minit).
4. Bila build siap (tanda hijau), buka build tu dan muat turun **StudioJana-apk** di bahagian Artifacts.
5. Extract zip tu dan install `app-debug.apk` di telefon (benarkan "Install unknown apps").

## Cara build dengan PC
Buka folder ini dengan Android Studio, kemudian tekan **Run**. Atau guna arahan `gradle assembleDebug`.

## Tetapan dalam app
- **KZMart**: API key (`kzm_live_…`), email dan kata laluan. Ikut dokumentasi KZMart, status dan muat turun video perlukan login (JWT).
- **Gemini**: key dari aistudio.google.com.
  - Model auto prompt lalai: `gemini-2.5-flash-lite` (free tier).
  - Model gambar lalai: `gemini-2.5-flash-image` (perlu billing aktif). Boleh tukar ke model lain dalam Tetapan.

## Nota
- KZMart benarkan 1 job aktif pada satu masa, jadi kalau jana 4 video, video tu akan dijana satu persatu secara automatik.
- Nama medan untuk login KZMart diandaikan `email` + `password`. Kalau "Uji login" gagal, semak format yang betul dengan KZMart.
- Fail disimpan dalam storan dalaman app. Kalau app di-uninstall, semua fail akan terpadam. Guna butang Kongsi untuk simpan ke tempat lain.
