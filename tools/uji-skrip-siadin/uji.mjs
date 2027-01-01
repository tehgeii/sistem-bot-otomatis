// Uji skrip pembaca halaman SiAdin (launch/SiadinScripts.kt) di Chromium sungguhan dengan halaman tiruan.
// Skrip diambil LANGSUNG dari file Kotlin, jadi yang diuji sama persis dengan yang dipakai aplikasi.
//
//   node tools/uji-skrip-siadin/uji.mjs
//
// Butuh paket "playwright" (atau "playwright-core") + Chromium. Bila Chromium ada di lokasi lain:
//   CHROMIUM=/jalur/ke/chrome node tools/uji-skrip-siadin/uji.mjs
import { readFileSync } from 'node:fs';
import { createRequire } from 'node:module';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const require = createRequire(import.meta.url);
const here = dirname(fileURLToPath(import.meta.url));
const KT = join(here, '../../app/src/main/java/com/pengingatabsen/launch/SiadinScripts.kt');
const src = readFileSync(KT, 'utf8');

function raw(re) {
  const m = src.match(re);
  if (!m) throw new Error('tidak ketemu di SiadinScripts.kt: ' + re);
  return m[1];
}
const CARDS = raw(/const val CARDS_JS = """([\s\S]*?)"""/);
const LOGIN = raw(/const val FIND_LOGIN_JS = """([\s\S]*?)"""/);
const TPL = {
  probe: raw(/fun probeScript\(courseName: String\): String = """([\s\S]*?)"""/),
  summary: raw(/fun cardsSummaryScript\(courseName: String\): String = """([\s\S]*?)"""/),
  highlight: raw(/fun highlightScript\(courseName: String\): String = """([\s\S]*?)"""/),
  texts: raw(/val CARD_TEXTS_SCRIPT = """([\s\S]*?)"""/),
  isi: raw(/val PAGE_TEXT_SCRIPT = """([\s\S]*?)"""/),
};
// Meniru template string Kotlin ($CARDS_JS, $FIND_LOGIN_JS, ${JSONObject.quote(courseName)}).
const render = (tpl, course = '') => tpl
  .replace(/\$CARDS_JS/g, () => CARDS)
  .replace(/\$FIND_LOGIN_JS/g, () => LOGIN)
  .replace(/\$\{JSONObject\.quote\(courseName\)\}/g, () => JSON.stringify(course));

// ---------- Halaman tiruan ----------
const STUDI = '<div class="masa">Masa studi: 4 th 1 bl 9 hr</div>';
const NAVBAR = (tag = 'nav') =>
  `<${tag} class="navbar"><b>SiAdin</b> <span>Sistem Informasi Akademik</span> <span>BUDI DATA PRATAMA</span>${STUDI}</${tag}>`;
const FOOTER = (tag = 'footer') => `<${tag} class="foot">SiAdin | Copyright © Udinus 2008 - 2026 All rights reserved</${tag}>`;
const STATUS = {
  waiting: '<button class="btn" disabled>Belum Jadwalnya</button>',
  open: '<button class="btn btn-primary" id="tombol">Presensi Sekarang</button>',
  done: '<div class="alert-success">Berhasil Presensi</div>',
};
// Kartu gaya bootstrap: judul di card-body.
const card = (name, klpk, pct, st) => `
  <div class="col"><div class="card"><div class="card-body">
    <h6>${name}</h6><p>KDMK: A11.64501</p><p>KLPK: A11.${klpk}</p><p>09 October 2026</p>
    <div>${pct} %</div>${STATUS[st]}<small>Realisasi RPS: Belum Dikonfirmasi</small>
  </div></div></div>`;
// Kartu dengan judul di card-header terpisah dari body.
const cardSplit = (name, klpk, pct, st) => `
  <div class="card"><div class="card-header">${name}</div><div class="card-body">
    <span>KDMK:</span> <b>A11.64501</b><br><span>KLPK:</span> <b>A11.${klpk}</b><br>09 October 2026<br>${pct} %<br>${STATUS[st]}
  </div></div>`;
const page = (cards, { nav = 'nav', foot = 'footer', heading = true } = {}) => `<!doctype html><html><body>
  <div id="app">${NAVBAR(nav)}
    <div class="container">${heading ? '<h4>Presensi Kuliah Online</h4>' : ''}<div class="row">${cards}</div></div>
    ${FOOTER(foot)}
  </div></body></html>`;

const one = (st) => page(card('KRIPTOGRAFI', '4502', '21.43', st));
const oneNoSemantic = (st) => page(card('KRIPTOGRAFI', '4502', '21.43', st), { nav: 'div', foot: 'div' });
const two = page(card('SISTEM INFORMASI', '4507', '28.57', 'open') + card('KRIPTOGRAFI', '4502', '21.43', 'waiting'));
const splitOne = page(cardSplit('KRIPTOGRAFI', '4502', '21.43', 'open'), { nav: 'div', foot: 'div' });
// Terburuk: isi halaman dalam satu elemen (tanpa pembungkus kartu), navbar di elemen lain.
const flat = `<!doctype html><html><body><div>${NAVBAR('div')}<div class="content">Presensi Kuliah Online<br>KRIPTOGRAFI<br>
  KDMK: A11.64501<br>KLPK: A11.4502<br>09 October 2026<br>21.43 %<br>Berhasil Presensi<br>Realisasi RPS: Belum Dikonfirmasi</div>
  ${FOOTER('div')}</div></body></html>`;
const krsOne = `<!doctype html><html><body><div>${NAVBAR('div')}
  <div class="tabs"><a>KRS</a> <a>KHS</a> <a>Jadwal Ujian</a> <a>Presensi Online</a> <a>Daftar Nilai</a> <a>Matrikulasi</a> <a>Semester Antara</a></div>
  <div class="grid"><div class="krs"><div>TECHNOPRENEURSHIP 2 SKS</div><div>KDMK: AF201703 —— KLPK: A11.4502</div>
  <div>SENIN 12.30-14.10 H.5.9</div><div>-</div><div>-</div><div>28.57 %</div></div></div>${FOOTER('div')}</div></body></html>`;
const empty = `<!doctype html><html><body>${NAVBAR()}<h4>Presensi Kuliah Online</h4><p>Belum Ada Presensi</p>${FOOTER()}</body></html>`;
const login = `<!doctype html><html><body><form><input name="nim" type="text"><input type="password"><button type="submit">Masuk</button></form></body></html>`;

// SiAdin baru (1 Jan 2027): form login meniru halaman depannya (tombol SSO di luar form, tombol lihat password).
const loginBaru = (busy = false) => `<!doctype html><html lang="id"><body><main><h1>SiAdin Mahasiswa</h1>
  <button type="button">Masuk dengan SANTUN (SSO UDINUS)</button><p>atau login lama (NIM & Password)</p>
  <form><label for="username">Nomor Induk Mahasiswa (NIM)</label><input id="username" name="username" type="text" placeholder="Masukkan NIM Anda">
  <label for="password">Password</label><input id="password" name="password" type="password" placeholder="Masukkan Password Anda">
  <button type="button" aria-label="Tampilkan password">visibility</button>
  <button type="submit" aria-busy="${busy}">${busy ? '<svg width="20" height="20"></svg>' : 'Masuk ke SiAdin'}</button></form>
  <h2>Visi, Misi, dan Tujuan</h2><p>Menjadi Universitas Unggul, Berdampak dan Berdaya Saing Internasional dalam Bidang Pendidikan.</p></main></body></html>`;
// Halaman sesudah login dengan tampilan yang BELUM dikenal: contoh karangan, hanya untuk menguji "tidak dikenali".
const asing = (isi = '', akun = false) => `<!doctype html><html><body><aside>Beranda Akademik Keuangan Layanan</aside><main><h1>Presensi</h1>
  ${akun ? '<p>BUDI DATA PRATAMA</p><p>A11.2023.12345</p><p>budi@contoh.ac.id</p>' : ''}<p>Daftar kelas yang kamu ikuti pada semester ini beserta jadwal dan ruangannya ada di bawah.</p>
  ${isi}<button>Hadir di kelas</button><a href="/akademik/presensi-baru">Presensi</a></main></body></html>`;
// Halaman sesudah login menurut log HP 1 Jan 2027: menu samping berikon teks, nama/NIM/email, kotak masa studi TANPA angka.
const baru = (isi, { akun = true, main = 'div' } = {}) => `<!doctype html><html lang="id"><body><div>
  <div><b>SiAdin</b>${akun ? '<p>BUDI DATA PRATAMA</p><p>A11.2023.12345</p><p>111202312345@mhs.dinus.ac.id</p>' : ''}
    <ul><li><i>dashboard</i> Dashboard</li><li><i>school</i> Akademik</li><li><i>badge</i> Biodata</li><li><i>payments</i> Keuangan</li>
    <li><i>folder_open</i> Dokumen</li><li><i>receipt_long</i> Tugas Akhir</li><li><i>other_admission</i> Lainnya</li><li><i>logout</i> Keluar</li></ul></div>
  <${main}><div><p>Akademik</p><p>th</p><p>bl</p><p>hr</p></div><button>arrow_back</button><button>menu</button>${isi}</${main}>
  <div>SiAdin | Copyright © Udinus 2008 - 2027 All rights reserved</div></div></body></html>`;
const KOSONG = '<div><i>person_check</i><p>Belum Ada Presensi Hari Ini!</p></div>';
// Kartu karangan tanpa label KDMK (susunan kartu baru belum pernah terlihat).
const kartuBaru = (nama, kode, teks) => `<section><h3>${nama}</h3><p>Kelompok ${kode}</p><p>04 Januari 2027</p><button>${teks}</button></section>`;
const kerangka = '<!doctype html><html><body><main><p>Memuat…</p></main></body></html>';

// ---------- Kasus uji ----------
const SI = 'Sistem Informasi 4507';
const KR = 'Kriptografi 4502';
const cases = [
  // Satu kartu MATKUL LAIN di halaman; kata "Sistem Informasi" ada di navbar. Tidak boleh dikira kartu SI.
  ['satu kartu lain (waiting) → bukan kartu SI', one('waiting'), 'probe', SI, 'NO_CARD'],
  ['satu kartu lain (dibuka) → bukan kartu SI', one('open'), 'probe', SI, 'NO_CARD'],
  ['satu kartu lain (berhasil) → BUKAN berhasil SI', one('done'), 'probe', SI, 'NO_CARD'],
  ['tanpa tag semantik: kartu lain berhasil → bukan SI', oneNoSemantic('done'), 'probe', SI, 'NO_CARD'],
  ['halaman datar: kartu lain berhasil → bukan SI', flat, 'probe', SI, 'NO_CARD'],
  // Kartu matkul ini tetap dikenali (tidak boleh terlewat).
  ['satu kartu sendiri: waiting', one('waiting'), 'probe', KR, 'WAITING'],
  ['satu kartu sendiri: dibuka', one('open'), 'probe', KR, 'BUTTON'],
  ['satu kartu sendiri: berhasil', one('done'), 'probe', KR, 'DONE'],
  ['tanpa tag semantik: kartu sendiri dibuka', oneNoSemantic('open'), 'probe', KR, 'BUTTON'],
  ['judul di header terpisah: dibuka', splitOne, 'probe', KR, 'BUTTON'],
  ['halaman datar: kartu sendiri berhasil', flat, 'probe', KR, 'DONE'],
  ['nama tanpa kode: kartu sendiri', one('open'), 'probe', 'Kriptografi', 'BUTTON'],
  ['nama tanpa kode, kartu lain dibuka → cadangan dibuka', one('open'), 'probe', 'Pemrograman Game', 'BUTTON'],
  ['dua kartu: SI dibuka', two, 'probe', SI, 'BUTTON'],
  ['dua kartu: Kriptografi menunggu', two, 'probe', KR, 'WAITING'],
  ['dua kartu: matkul lain berkode → NO_CARD', two, 'probe', 'Pemrograman Game 4703', 'NO_CARD'],
  // 23 Okt: KLPK 4502 dipakai 3 matkul. Kartu Kriptografi tidak boleh dianggap milik matkul 4502 lainnya.
  ['kode sama, nama lain (Penambangan Data) → bukan kartunya', one('open'), 'probe', 'Penambangan Data 4502', 'NO_CARD'],
  ['kode sama, nama lain (Technopreneurship) → bukan kartunya', one('done'), 'probe', 'Technopreneurship 4502', 'NO_CARD'],
  ['nama salah ketik + kode sama → tetap kartunya', one('open'), 'probe', 'Kriptograpi 4502', 'BUTTON'],
  ['sorotan: kode sama nama lain → tidak disorot', one('open'), 'highlight', 'Penambangan Data 4502', (r, st) => r === 'WAITING' && st.outlined === 0],
  ['tanpa kartu, Belum Ada Presensi', empty, 'probe', KR, 'EMPTY'],
  ['form login', login, 'probe', KR, 'LOGIN_FORM'],
  // SiAdin berganti tampilan: login tetap dikenali; halaman asing dilaporkan, bukan dikira "memuat"/"belum dibuka".
  ['SiAdin baru: form login', loginBaru(), 'probe', KR, 'LOGIN_FORM'],
  ['SiAdin baru: login sedang diproses', loginBaru(true), 'probe', KR, 'LOGGING_IN'],
  ['tampilan asing → tidak dikenali', asing(), 'probe', KR, 'UNRECOGNIZED'],
  ['tampilan asing + "Belum Ada Presensi" → tetap bukan "belum dibuka"', asing('<p>Belum Ada Presensi</p>'), 'probe', KR, 'UNRECOGNIZED'],
  ['tampilan asing + data akun → termuat tanpa kartu', asing('', true), 'probe', KR, 'NO_TEXT'],
  ['tampilan asing + masa studi → termuat tanpa kartu', asing('<p>3 th 4 bl 2 hr</p>'), 'probe', KR, 'NO_TEXT'],
  ['kerangka halaman → masih memuat', kerangka, 'probe', KR, 'LOADING'],
  ['sorotan: tampilan asing → tidak dikenali', asing(), 'highlight', KR, (r, st) => r === 'UNRECOGNIZED' && st.outlined === 0],
  ['sorotan: kerangka halaman → masih memuat', kerangka, 'highlight', KR, 'LOADING'],
  ['isi halaman untuk log: NIM & email disamarkan', asing('', true), 'isi', '', (r) =>
    !/12345|budi@|BUDI/.test(r) && r.includes('(NIM)') && r.includes('Hadir di kelas') && r.includes('Daftar kelas')],
  // Kejadian 1 Jan 2027: sudah login + "Belum Ada Presensi" sempat dikira belum login, lalu login ulang terus.
  ['tampilan baru: login + Belum Ada Presensi', baru(KOSONG), 'probe', KR, 'EMPTY'],
  ['tampilan baru: sorotan Belum Ada Presensi', baru(KOSONG), 'highlight', KR, 'EMPTY'],
  ['tampilan baru tanpa data akun → belum login', baru('<p>Belum Ada Presensi</p>', { akun: false }), 'probe', KR, 'NOT_LOGGED_EMPTY'],
  ['tampilan baru, kartu KDMK dibuka', baru(card('KRIPTOGRAFI', '4502', '21.43', 'open')), 'probe', KR, 'BUTTON'],
  ['tampilan baru, satu kartu lain → bukan SI', baru(card('KRIPTOGRAFI', '4502', '21.43', 'done')), 'probe', SI, 'NO_CARD'],
  ['tampilan baru: teks kartu tanpa kepala halaman', baru(card('KRIPTOGRAFI', '4502', '21.43', 'open')), 'texts', '', (r) => {
    const t = JSON.parse(r); return t.length === 1 && /^KRIPTOGRAFI/.test(t[0].trim()) && /Presensi Sekarang/.test(t[0]) && !/arrow_back|Akademik|Copyright/.test(t[0]);
  }],
  ['tampilan baru: kartu tanpa pembungkus tetap bersih', baru('<p>KRIPTOGRAFI</p><p>KDMK: A11.64501</p><p>KLPK: A11.4502</p><button>Presensi Sekarang</button>'), 'probe', KR, 'BUTTON'],
  ['dua kartu tanpa pembungkus: nama tidak terbaca → dilaporkan, bukan "belum dibuka"', baru(['KRIPTOGRAFI', 'SISTEM INFORMASI'].map((n) =>
    `<p>${n}</p><p>KDMK: A11.64501</p><button>Presensi Sekarang</button>`).join('')), 'probe', KR, 'UNRECOGNIZED'],
  ['kartu tanpa KDMK: dibuka', baru(kartuBaru('Kriptografi', 'A11.4502', 'Presensi Sekarang')), 'probe', KR, 'BUTTON'],
  ['kartu tanpa KDMK: disorot', baru(kartuBaru('Kriptografi', 'A11.4502', 'Presensi Sekarang')), 'highlight', KR, (r, st) => r === 'OPEN' && st.outlined === 1],
  ['kartu tanpa KDMK: dua matkul tidak tertukar', baru(kartuBaru('Sistem Informasi', 'A11.4507', 'Presensi Sekarang') + kartuBaru('Kriptografi', 'A11.4502', 'Belum Jadwalnya')), 'probe', KR, 'WAITING'],
  ['kartu tanpa KDMK: kode sama nama lain → tidak dikenali', baru(kartuBaru('Kriptografi', 'A11.4502', 'Presensi Sekarang')), 'probe', 'Penambangan Data 4502', 'UNRECOGNIZED'],
  ['kartu tanpa KDMK: tidak ikut ke kehadiran resmi', baru(kartuBaru('Kriptografi', 'A11.4502', 'Presensi Sekarang')), 'texts', '', '[]'],
  ['ringkasan tampilan baru: login terbaca, data pribadi disamarkan', baru('<p>Belum Ada Presensi</p>'), 'summary', KR, (r) =>
    r.includes('login✓') && r.includes('Belum Ada Presensi') && !/BUDI|12345/.test(r)],
  ['isi halaman tampilan baru: hanya isi utama', baru(KOSONG, { main: 'main' }), 'isi', '', (r) =>
    r.includes('person_check / Belum Ada Presensi Hari Ini!') && !/BUDI|12345|Keuangan/.test(r)],
  ['isi halaman tanpa <main>: nama disamarkan', baru(KOSONG), 'isi', '', (r) =>
    r.includes('(nama)') && r.includes('(NIM)') && !/BUDI|12345/.test(r)],
  // Log diagnosis: nama kartu = judul kartu, bukan "SiAdin".
  ['ringkasan: nama kartu satu kartu', one('waiting'), 'summary', SI, (r) => r.includes('KRIPTOGRAFI=waiting') && !/SiAdin=/.test(r)],
  ['ringkasan: halaman datar', flat, 'summary', KR, (r) => r.includes('KRIPTOGRAFI=done*')],
  ['ringkasan: dua kartu', two, 'summary', SI, (r) => r.includes('SISTEM INFORMASI=open*') && r.includes('KRIPTOGRAFI=waiting')],
  // Teks kartu (persentase resmi & impor KRS): hanya isi kartu.
  ['teks kartu satu kartu', one('waiting'), 'texts', '', (r) => {
    const t = JSON.parse(r); return t.length === 1 && /^KRIPTOGRAFI/.test(t[0].trim()) && !/copyright|siadin|informasi akademik|\bth\b/i.test(t[0]);
  }],
  ['teks kartu halaman datar', flat, 'texts', '', (r) => {
    const t = JSON.parse(r); return t.length === 1 && /^KRIPTOGRAFI/.test(t[0].trim()) && !/copyright|kuliah online|siadin/i.test(t[0]) && /21\.43 %/.test(t[0]);
  }],
  ['teks kartu KRS satu kartu', krsOne, 'texts', '', (r) => {
    const t = JSON.parse(r); return t.length === 1 && /^TECHNOPRENEURSHIP 2 SKS/.test(t[0].trim()) && !/KHS|Daftar Nilai|copyright/i.test(t[0]) && /28\.57 %/.test(t[0]);
  }],
  ['teks kartu dua kartu', two, 'texts', '', (r) => {
    const t = JSON.parse(r); return t.length === 2 && /^SISTEM INFORMASI/.test(t[0].trim()) && /^KRIPTOGRAFI/.test(t[1].trim());
  }],
  // Sorotan: hanya untuk kartu sendiri; kartu lain tidak disorot sebagai milik SI.
  ['sorotan: kartu sendiri dibuka', one('open'), 'highlight', KR, (r, st) => r === 'OPEN' && st.outlined === 1],
  ['sorotan: kartu lain dibuka, nama berkode → tidak disorot', one('open'), 'highlight', SI, (r, st) => r === 'WAITING' && st.outlined === 0],
  ['sorotan: dua kartu, kartu lain diredupkan', two, 'highlight', SI, (r, st) => r === 'OPEN' && st.outlined === 1 && st.dimmed === 1],
];

// Penanda "di luar kartu": daftar yang sama dengan SiadinPresensiRulesTest.outsideMarkers (aturan JS = Kotlin).
const OUTSIDE_YES = ['Presensi Kuliah Online', 'Masa studi: 4 th 1 bl', 'Belum Ada Presensi', 'SiAdin | Copyright © Udinus',
  'KHS', 'Jadwal Ujian', 'KRS KHS Jadwal Ujian Presensi Online', 'A11.2023.12345', 'contoh@mhs.dinus.ac.id',
  'th', ' hr ', 'arrow_back', 'menu', 'Akademik\nth\nbl\nhr\narrow_back'];
const OUTSIDE_NO = ['KRIPTOGRAFI', 'KDMK: A11.64501', 'Belum Jadwalnya', 'Realisasi RPS: Belum Dikonfirmasi', '09 October 2026',
  '21.43 %', '3 SKS', 'SENIN 12.30-14.10 H.5.9', 'Presensi Sekarang', 'Berhasil Presensi', 'TECHNOPRENEURSHIP 2 SKS',
  '• KAMIS 12.30-15.00 Kulino', 'person_check', 'Menu Digital'];
const outsideScript = `(function(){ ${CARDS}
  var yes = ${JSON.stringify(OUTSIDE_YES)}, no = ${JSON.stringify(OUTSIDE_NO)};
  return yes.filter(function(t){ return !__outside(t); }).concat(no.filter(function(t){ return __outside(t); })).join(' | ') || 'OK';
})()`;
cases.push(['penanda luar kartu sama dengan aturan Kotlin', empty, 'raw:' + outsideScript, '', 'OK']);

// ---------- Jalankan ----------
let pw;
try { pw = require('playwright'); } catch { pw = require('playwright-core'); }
const browser = await pw.chromium.launch(process.env.CHROMIUM ? { executablePath: process.env.CHROMIUM } : {});
const pg = await browser.newPage({ viewport: { width: 412, height: 915 } });
let failed = 0;
for (const [name, html, kind, course, expect] of cases) {
  await pg.setContent(html, { waitUntil: 'load' });
  let result;
  try {
    result = await pg.evaluate(kind.startsWith('raw:') ? kind.slice(4) : render(TPL[kind], course));
  } catch (e) {
    result = 'ERROR ' + e.message.split('\n')[0];
  }
  const st = await pg.evaluate(() => ({
    outlined: [...document.querySelectorAll('*')].filter((e) => e.style.outline).length,
    dimmed: [...document.querySelectorAll('*')].filter((e) => e.style.opacity === '0.4').length,
  }));
  const ok = typeof expect === 'function' ? !!expect(String(result), st) : result === expect;
  if (!ok) failed++;
  console.log(`${ok ? 'LULUS' : 'GAGAL'}  ${name}` + (ok ? '' : `\n       hasil: ${String(result).slice(0, 300)}`));
}
await browser.close();
console.log(failed ? `\n${failed} dari ${cases.length} GAGAL` : `\nSemua ${cases.length} lulus`);
process.exit(failed ? 1 : 0);
