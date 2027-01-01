package com.pengingatabsen.launch

import android.net.Uri
import org.json.JSONObject

/**
 * Skrip & aturan bersama untuk SiAdin web, dipakai browser mini dan pengecek presensi di latar.
 * Semua skrip hanya membaca halaman atau mengisi form LOGIN; tidak ada yang menekan tombol presensi.
 */
object SiadinScripts {
    /** Kredensial hanya untuk halaman HTTPS di domain yang sama dengan URL tujuan (mis. *.dinus.ac.id). */
    fun isTrusted(url: String, targetUrl: String): Boolean {
        val uri = Uri.parse(url)
        val host = uri.host?.lowercase() ?: return false
        val targetHost = Uri.parse(targetUrl).host?.lowercase() ?: return false
        if (!uri.scheme.equals("https", ignoreCase = true)) return false
        // NIM/password SiAdin hanya boleh diisikan di domain kampus, apa pun tautan tujuan yang diatur.
        if (!com.pengingatabsen.logic.SiadinUrls.isCampusHost(host)) return false
        if (host == targetHost) return true
        val labels = targetHost.split('.')
        // mhs.dinus.ac.id → izinkan juga *.dinus.ac.id (mis. halaman SSO kampus).
        val parent = if (labels.size >= 4) labels.drop(1).joinToString(".") else targetHost
        return host == parent || host.endsWith(".$parent")
    }

    /**
     * Apakah [url] adalah halaman tujuan ([targetUrl]) — host sama, path diawali path tujuan tanpa
     * peduli huruf besar/kecil & garis miring di akhir (mis. ".../presensionline/" tetap cocok).
     */
    fun isTargetPage(url: String, targetUrl: String): Boolean {
        val u = Uri.parse(url)
        val t = Uri.parse(targetUrl)
        if (!u.host.equals(t.host, ignoreCase = true)) return false
        val path = (u.path ?: "").trimEnd('/').lowercase()
        val target = (t.path ?: "").trimEnd('/').lowercase()
        return path == target || path.startsWith("$target/")
    }

    fun siteRoot(targetUrl: String): String {
        val uri = Uri.parse(targetUrl)
        return "${uri.scheme}://${uri.host}/"
    }

    /**
     * Membaca kartu "Presensi Kuliah Online" (hanya membaca). Bentuk asli halaman SiAdin:
     * setiap kartu berisi NAMA MATKUL, "KDMK: …", "KLPK: …", tanggal, dan satu status:
     * - "Belum Jadwalnya"   → 'waiting' (belum dibuka dosen)
     * - "Presensi Sekarang" → 'open'    (tombol biru; ditekan → kotak konfirmasi Tidak/Ya)
     * - "Berhasil Presensi" → 'done'    (kotak hijau setelah "Ya")
     *
     * Kartu dicari dari SETIAP teks yang memuat "KDMK" (bentuk HTML apa pun: `<span>KDMK:</span>`,
     * `KDMK: <b>A11…</b>`, atau teks langsung di dalam kotak), lalu naik ke pembungkus terbesar yang hanya
     * memuat satu KDMK — TETAPI berhenti sebelum pembungkus yang memuat isi halaman di luar kartu (judul
     * "Presensi Kuliah Online", kotak masa studi, menu KRS/KHS/…, "Copyright", tag nav/header/footer/main/aside,
     * atau teks >1500 huruf). Sisa teks luar yang masih ikut (halaman tanpa pembungkus kartu) dipotong per baris
     * ([SiadinPresensiRules.cleanCardText] = aturan yang sama, teruji).
     * (7 Okt: aturan lama hanya menerima elemen tanpa anak yang diawali "KDMK", sehingga di halaman asli tidak
     * ada satu kartu pun yang ditemukan. 9 Okt: bila hanya ADA SATU kartu, pembungkusnya naik sampai seluruh
     * halaman — navbar & footer ikut terbaca, kata di header bisa membuat kartu matkul lain dikira milik matkul ini.)
     *
     * Kartu dicocokkan ke matkul jadwal (lihat juga SiadinPresensiRules.matches, aturan yang sama & teruji):
     * 1. kode kelas di nama jadwal (deret ≥4 angka, mis. "MPTI 4515") sama dengan angka di kartu (KLPK A11.4515);
     * 2. atau setiap kata (≥2 huruf) ada di kartu ATAU sama dengan singkatan nama matkul di kartu
     *    ("MPTI" = Manajemen Proyek Teknologi Informasi).
     */
    private const val CARDS_JS = """
        function __norm(s){ return (s || '').toLowerCase().replace(/[^a-z0-9]+/g, ' ').trim(); }
        // Jangkar kartu: label "KDMK". Bila halaman tidak memakainya (tampilan baru), kata statusnya (lihat __pick).
        var __KDMK = /kdmk/i, __STATUS = /presensi\s*sekarang|belum\s*jadwal|berhasil\s*presensi|sudah\s*presensi/i, __anchor = __KDMK;
        function __count(s){ return ((s || '').match(new RegExp(__anchor.source, 'gi')) || []).length; }
        // Data akun tampil = sudah login: angka di kotak masa studi, atau NIM/email mahasiswa. Sejak 1 Jan 2027 kotak masa
        // studi tampil TANPA angka ("th bl hr") walau sudah login, jadi tidak bisa jadi satu-satunya tanda.
        function __logged(t){ return /\d+\s*(th|bl|hr)\b|@mhs\.dinus\.ac\.id|\b[A-Z]\d{2}\.\d{4}\.\d{4,}/i.test(t || ''); }
        // Untuk log diagnosis: nama (baris di atas NIM), NIM, email, dan deret angka disamarkan.
        function __mask(s){
          return (s || '').replace(/[^\n]+\n(?=\s*[A-Z]\d{2}\.\d{4}\.\d{3,})/gi, '(nama)\n')
            .replace(/[A-Z]\d{2}\.\d{4}\.\d{3,}/gi, '(NIM)').replace(/[^\s@]+@[^\s@]+/g, '(email)')
            .replace(/\d{5,}/g, '#####').replace(/[A-Za-z0-9_\-.]{40,}/g, '(kode)');
        }
        // Isi halaman yang PASTI di luar kartu: judul halaman, data akun (masa studi, NIM, email), "Belum Ada Presensi",
        // footer, atau menu akademik (≥2 dari KRS/KHS/Jadwal Ujian/…). Sama dengan SiadinPresensiRules.isOutsideCard.
        var __MENU = ['krs', 'khs', 'jadwal ujian', 'daftar nilai', 'matrikulasi', 'semester antara', 'presensi online'];
        function __outside(t){
          if (/presensi\s*kuliah\s*online|copyright|belum\s*ada\s*presensi|\bth\s+bl\s+hr\b|^\s*(th|bl|hr|arrow_back|menu)\s*$/i.test(t || '') || __logged(t)) return true;
          var s = ' ' + __norm(t) + ' ', n = 0;
          for (var i = 0; i < __MENU.length; i++) if (s.indexOf(' ' + __MENU[i] + ' ') >= 0) n++;
          return n >= 2 || (n === 1 && __MENU.indexOf(__norm(t)) >= 0);
        }
        // Kartu tanpa nama matkul di atas label dan tanpa status = potongan yang tidak bisa dipakai.
        function __bare(t){ return !(t || '').split(__anchor)[0].trim() && !__STATUS.test(t || ''); }
        // Naik dari label KDMK ke pembungkus kartu, berhenti sebelum isi halaman di luar kartu ikut.
        function __card(label){
          var card = label;
          while (true) {
            var par = card.parentElement;
            if (!par || par === document.body || par === document.documentElement) break;
            if (/^(main|header|footer|nav|aside)$/i.test(par.tagName)) break;
            var pt = par.innerText || par.textContent || '';
            if (__count(pt) !== 1 || pt.replace(/\s+/g, ' ').length > 1500) break;
            if (__outside(pt)) {
              // Kartu tanpa pembungkus: naik satu tingkat lagi supaya namanya ikut; sisa luarnya dipotong __clean.
              if (__bare(card.innerText || card.textContent)) card = par;
              break;
            }
            card = par;
          }
          return card;
        }
        // Potong baris di luar kartu yang masih ikut (halaman tanpa pembungkus kartu): sebelum KDMK sampai penanda
        // luar TERAKHIR, sesudah KDMK mulai penanda luar PERTAMA. Sama dengan SiadinPresensiRules.cleanCardText.
        function __clean(t){
          var lines = (t || '').split('\n'), k = -1, i;
          for (i = 0; i < lines.length; i++) if (__anchor.test(lines[i])) { k = i; break; }
          if (k < 0) return t || '';
          var from = 0, to = lines.length;
          for (i = 0; i < k; i++) if (__outside(lines[i])) from = i + 1;
          for (i = k + 1; i < lines.length; i++) if (__outside(lines[i])) { to = i; break; }
          return lines.slice(from, to).join('\n');
        }
        // Elemen terdalam yang teksnya cocok (tahan terhadap <br>/<span> di dalam tombol).
        function __leaf(card, re){
          var all = card.querySelectorAll('*');
          for (var i = 0; i < all.length; i++) {
            var e = all[i];
            if (!re.test(e.textContent || '')) continue;
            var deeper = false;
            for (var j = 0; j < e.children.length; j++) {
              if (re.test(e.children[j].textContent || '')) { deeper = true; break; }
            }
            if (!deeper) return e;
          }
          return null;
        }
        // Elemen pembungkus langsung dari setiap teks yang memuat jangkar ("KDMK").
        function __labels(){
          var out = [];
          if (!document.body) return out;
          var w = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT, null);
          var n;
          while ((n = w.nextNode())) {
            var el = n.parentElement;
            if (el && !/^(script|style|noscript)$/i.test(el.tagName) && __anchor.test(n.nodeValue || '') && out.indexOf(el) < 0) out.push(el);
          }
          return out;
        }
        function __codes(course){ return (course || '').match(/\d{4,}/g) || []; }
        function __initials(title){
          return __norm(title).split(' ').filter(function(w){ return /^[a-z]/.test(w) && ['dan','di','ke','of','and'].indexOf(w) < 0; })
            .map(function(w){ return w.charAt(0); }).join('');
        }
        function __codeMatch(cardText, course){
          var codes = __codes(course);
          for (var i = 0; i < codes.length; i++) {
            if (new RegExp('(^|[^0-9])' + codes[i] + '([^0-9]|$)').test(cardText)) return true;
          }
          return false;
        }
        function __wordMatch(cardText, course){
          var tokens = __norm(course).split(' ').filter(function(t){ return t.length >= 2 && !/^\d+$/.test(t); });
          if (!tokens.length) return false;
          var ct = __norm(cardText);
          var ini = __initials(cardText.split(/kdmk/i)[0] || '');
          return tokens.every(function(k){
            // Kata ≥3 huruf cukup termuat; kata 2 huruf (mis. "II") harus kata utuh; atau bagian singkatan nama.
            if (k.length >= 3 ? ct.indexOf(k) >= 0 : (' ' + ct + ' ').indexOf(' ' + k + ' ') >= 0) return true;
            return /^[a-z]+$/.test(k) && ini.indexOf(k) >= 0;
          });
        }
        // Nama MIRIP (salah ketik): kata ≥6 huruf cukup 5 huruf depannya. Hanya dipakai bersama kode yang sama.
        // Sama dengan SiadinPresensiRules.looseWordMatches.
        function __looseWord(cardText, course){
          var tokens = __norm(course).split(' ').filter(function(t){ return t.length >= 2 && !/^\d+$/.test(t); });
          if (!tokens.length) return false;
          var ct = __norm(cardText);
          var ini = __initials(cardText.split(/kdmk/i)[0] || '');
          return tokens.every(function(k){
            if (k.length >= 3 ? ct.indexOf(k) >= 0 : (' ' + ct + ' ').indexOf(' ' + k + ' ') >= 0) return true;
            if (/^[a-z]+$/.test(k) && ini.indexOf(k) >= 0) return true;
            return k.length >= 6 && ct.indexOf(k.substr(0, 5)) >= 0;
          });
        }
        function __cards(course){
          var cards = [];
          __labels().forEach(function(l){
            var card = __card(l);
            if (cards.indexOf(card) < 0) cards.push(card);
          });
          return cards.map(function(card){
            var t = __clean(card.innerText || card.textContent || '');
            var state = /berhasil\s*presensi|sudah\s*presensi/i.test(t) ? 'done'
              : /presensi\s*sekarang/i.test(t) ? 'open'
              : /belum\s*jadwal/i.test(t) ? 'waiting' : 'unknown';
            var btn = __leaf(card, /presensi\s*sekarang/i);
            if (btn && btn.closest) btn = btn.closest('button,a,[role=button]') || btn;
            return { card: card, text: t, el: btn, doneEl: __leaf(card, /berhasil\s*presensi|sudah\s*presensi/i), state: state,
              bare: __bare(t), code: __codeMatch(t, course), word: __wordMatch(t, course), loose: __looseWord(t, course), match: false };
          });
        }
        // Kartu lain hanya dipakai sebagai cadangan "dibuka" bila nama jadwal TANPA kode kelas tidak cocok
        // dengan kartu mana pun. Nama jadwal dengan kode kelas (mis. "MPTI 4515") tidak pernah memakai
        // kartu matkul lain, supaya presensi matkul lain yang masih dibuka tidak dikira matkul ini.
        // weak: kartu ditemukan lewat kata statusnya karena halaman tidak memakai label KDMK. Susunannya belum pernah
        // terlihat, jadi hanya dipercaya bila nama matkulnya cocok; selain itu halaman dianggap "tidak dikenali".
        function __pick(course){
          __anchor = __KDMK;
          var all = __cards(course), weak = false;
          if (!all.length) {
            __anchor = __STATUS;
            all = __cards(course);
            weak = all.length > 0;
            __anchor = __KDMK;
          }
          // Urutan: kode + nama cocok → nama saja (kode salah ketik) → kode + nama MIRIP (nama salah ketik).
          // Kode SAJA tidak pernah cukup: KLPK bukan kode unik per matkul (mis. 4502 dipakai Technopreneurship,
          // Penambangan Data, Kriptografi). 23 Okt: kartu Kriptografi sempat dikira milik dua matkul 4502 lainnya.
          var both = all.filter(function(c){ return c.code && c.word; });
          var words = all.filter(function(c){ return c.word; });
          var loose = all.filter(function(c){ return c.code && c.loose; });
          var matched = both.length ? both : (words.length ? words : loose);
          matched.forEach(function(c){ c.match = true; });
          var fallback = matched.length === 0 && __codes(course).length === 0 && !weak;
          return { all: all, weak: weak, matched: matched.length > 0, cand: matched.length ? matched : (fallback ? all : []) };
        }
        function __has(list, st){ return list.some(function(c){ return c.state === st; }); }
        // Halaman sudah berisi tulisan (bukan kerangka kosong/"Memuat…").
        function __filled(t){ return document.readyState === 'complete' && (t || '').replace(/\s+/g, '').length >= 120; }
    """

    /**
     * Satu kali baca halaman untuk OTAK pengecek ([com.pengingatabsen.logic.CheckerBrain]); hanya membaca.
     * Hasil = nama [com.pengingatabsen.logic.Probe]:
     * - LOGIN_FORM        = form login (NIM + password + tombol Masuk) benar-benar tampil
     * - LOGGING_IN        = form login sudah dikirim, SiAdin masih memproses (tombolnya aria-busy)
     * - LOADING           = halaman/kartu belum selesai dimuat
     * - WAITING / BUTTON / DONE = kartu matkul ini "Belum Jadwalnya" / "Presensi Sekarang" / "Berhasil Presensi"
     * - NO_CARD           = ada kartu matkul lain, tapi belum ada kartu untuk matkul ini
     * - EMPTY             = sudah login (data akun tampil), tanpa kartu, tertulis "Belum Ada Presensi"
     * - NOT_LOGGED(_EMPTY) = halaman termuat tapi data akun tidak tampil (belum login; SiAdin tidak selalu
     *                       menampilkan form login saat sesi habis, dan tetap menulis "Belum Ada Presensi")
     * - NO_TEXT           = sudah login & termuat, tanpa kartu maupun tulisan yang dikenali
     * - UNRECOGNIZED      = halaman penuh tulisan tapi tanpa penanda SiAdin yang dikenal (tampilan SiAdin berganti);
     *                       tidak pernah dianggap "belum dibuka", walau tertulis "Belum Ada Presensi"
     *
     * KARTU didahulukan daripada tulisan "Belum Ada Presensi" (tulisan itu bisa tampil sesaat saat memuat).
     * Bila tidak ada kartu yang cocok dengan nama matkul, kartu lain hanya dipakai untuk "dibuka"
     * (cadangan bila nama di jadwal berbeda), tidak pernah untuk "berhasil".
     */
    fun probeScript(courseName: String): String = """
        (function(course){
          $CARDS_JS
          $FIND_LOGIN_JS
          var body = document.body;
          if (!body) return 'LOADING';
          // Penanda diagnosis: apakah halaman benar-benar digambar (requestAnimationFrame berjalan).
          if (window.__ngRaf === undefined) {
            window.__ngRaf = 0;
            try { requestAnimationFrame(function(){ window.__ngRaf = 1; }); } catch (e) {}
          }
          var lf = __findLogin();
          if (typeof lf !== 'string') return lf.btn.getAttribute('aria-busy') === 'true' ? 'LOGGING_IN' : 'LOGIN_FORM';
          if (document.readyState !== 'complete') return 'LOADING';
          var text = body.innerText || '';
          var p = __pick(course);
          if (p.all.length) {
            if (p.matched) {
              if (__has(p.cand, 'done')) return 'DONE';
              if (__has(p.cand, 'open')) return 'BUTTON';
              if (__has(p.cand, 'waiting')) return 'WAITING';
              return 'NO_TEXT';
            }
            // Ada kartu yang namanya tidak terbaca: bisa jadi milik matkul ini, jangan disimpulkan "belum ada".
            if (p.weak || p.all.some(function(c){ return c.bare; })) return 'UNRECOGNIZED';
            // Tidak ada kartu untuk matkul ini (kartu matkul lain ada): belum dibuat/dibuka dosen.
            return __has(p.cand, 'open') ? 'BUTTON' : 'NO_CARD';
          }
          var rendered = /copyright/i.test(text);
          var empty = /belum ada presensi/i.test(text);
          if (!__logged(text)) {
            if (!rendered) return __filled(text) ? 'UNRECOGNIZED' : 'LOADING';
            return empty ? 'NOT_LOGGED_EMPTY' : 'NOT_LOGGED';
          }
          if (empty) return 'EMPTY';
          return rendered || __filled(text) ? 'NO_TEXT' : 'LOADING';
        })(${JSONObject.quote(courseName)});
    """

    /** Teks setiap kartu (berlabel KDMK) di halaman, sebagai JSON array — untuk impor jadwal dari KRS (hanya membaca). */
    val CARD_TEXTS_SCRIPT = """
        (function(){
          $CARDS_JS
          return JSON.stringify(__cards('').map(function(c){ return c.text; }));
        })();
    """

    /**
     * Ringkasan isi halaman untuk LOG DIAGNOSIS (hanya membaca), mis.
     * "login✓ · MANAJEMEN PROYEK TEKNOLOGI INFORMASI=waiting, PEMROGRAMAN SISI KLIEN=open* · KDMK dom=2 tampil=2 ·
     * judul✓ · visible · gambar✓ · teks: \"Presensi Kuliah Online …\"" (* = cocok jadwal).
     * "KDMK dom" vs "tampil" dan "gambar✓/✗" membedakan "halaman memang kosong" dari "halaman tidak digambar".
     * Deret angka panjang (mis. NIM) disamarkan.
     */
    fun cardsSummaryScript(courseName: String): String = """
        (function(course){
          $CARDS_JS
          var t = document.body ? (document.body.innerText || '') : '';
          var dom = document.body ? (document.body.textContent || '') : '';
          var p = __pick(course);
          var parts = p.all.map(function(c){
            var name = (c.text.split(/\n|kdmk/i)[0] || '').trim().slice(0, 40);
            return name + '=' + c.state + (c.match ? '*' : '');
          });
          var logged = __logged(t) ? 'login✓' : 'login✗';
          if (p.weak) parts.push('(tanpa label KDMK)');
          var rest = parts.length ? parts.join(', ') : (/belum ada presensi/i.test(t) ? 'tanpa kartu: Belum Ada Presensi' : 'tanpa kartu');
          var kd = 'KDMK dom=' + (dom.match(/kdmk/gi) || []).length + ' tampil=' + (t.match(/kdmk/gi) || []).length;
          var head = /presensi kuliah online/i.test(t) ? 'judul✓' : (/presensi kuliah online/i.test(dom) ? 'judul(tersembunyi)' : 'judul✗');
          var raf = window.__ngRaf === 1 ? 'gambar✓' : (window.__ngRaf === 0 ? 'gambar✗' : 'gambar?');
          var m = __mask(t), i = m.search(/presensi kuliah online/i), j = m.search(/belum ada presensi/i);
          var snip = m.substr(i >= 0 ? i : Math.max(0, j - 150), 200).replace(/\s+/g, ' ');
          return logged + ' · ' + rest + ' · ' + kd + ' · ' + head + ' · ' + document.visibilityState + ' · ' + raf +
            ' · ' + location.pathname + ' · teks: "' + snip + '"';
        })(${JSONObject.quote(courseName)});
    """

    /**
     * Isi halaman untuk log diagnosis (hanya membaca), supaya pengecek bisa disesuaikan dengan tampilan baru: alamat,
     * permintaan data halaman, tombol, tautan presensi, dan tulisan halaman (isi utamanya saja bila ada). Data pribadi disamarkan (`__mask`).
     */
    val PAGE_TEXT_SCRIPT = """
        (function(){
          $CARDS_JS
          function mask(s){ return __mask(s).replace(/\s*\n\s*/g, ' / ').replace(/\s+/g, ' ').trim(); }
          function list(sel, f){
            return Array.prototype.slice.call(document.querySelectorAll(sel)).map(f).filter(Boolean)
              .filter(function(v, i, a){ return a.indexOf(v) === i; }).slice(0, 25).join(' | ');
          }
          var main = document.querySelector('main'), body = document.body ? document.body.innerText : '';
          var text = mask(main && (main.innerText || '').trim().length >= 20 ? main.innerText : body).slice(0, 2500);
          var buttons = list('button,[role=button]', function(b){ return mask(b.innerText || b.getAttribute('aria-label')).slice(0, 40); });
          var links = list('a[href*="resensi" i]', function(a){ return mask(a.pathname); });
          // Permintaan data yang dikirim halaman itu sendiri: alamat (tanpa isi/parameter) & status jawabannya.
          var data = performance.getEntriesByType('resource').filter(function(r){ return /fetch|xmlhttprequest/.test(r.initiatorType); })
            .map(function(r){ return mask(r.name.split('?')[0].replace(/^https:\/\//, '')) + ' ' + (r.responseStatus || '?'); })
            .filter(function(v, i, a){ return a.indexOf(v) === i; }).slice(-20).join(' | ');
          return 'alamat ' + mask(location.pathname) + ' · data: ' + data + ' · tombol: ' + buttons + ' · tautan presensi: ' + links + ' · teks: ' + text;
        })();
    """

    /**
     * Untuk browser mini (hanya tampilan): sorot & perbesar tombol "Presensi Sekarang" matkul ini (bingkai
     * kuning, digulir ke tengah sekali, kartu matkul lain diredupkan) dan pasang listener klik yang hanya MEMBERI TAHU aplikasi saat PENGGUNA menekannya.
     * Tidak pernah memanggil click(). Saat "Berhasil Presensi", kotak hijaunya digulir ke tengah layar.
     * Hasil: WAITING (kartu "Belum Jadwalnya") / EMPTY ("Belum Ada Presensi" tanpa kartu) / OPEN / DONE /
     * NOT_LOGGED (halaman termuat tapi belum login) / UNRECOGNIZED (tampilan tidak dikenal) / LOADING (kartu belum termuat — panggil lagi sebentar lagi).
     * Kartu didahulukan daripada tulisan.
     */
    fun highlightScript(courseName: String): String = """
        (function(course){
          $CARDS_JS
          var text = document.body ? (document.body.innerText || '') : '';
          var p = __pick(course);
          if (p.matched) {
            var done = p.cand.filter(function(c){ return c.state === 'done'; })[0];
            if (done) {
              (done.doneEl || done.card).scrollIntoView({block: 'center', inline: 'center'});
              return 'DONE';
            }
          }
          var open = p.cand.filter(function(c){ return c.state === 'open' && c.el; })[0];
          if (open) {
            var b = open.el;
            if (!b.__pengingat) {
              b.__pengingat = true;
              // Sorot & perbesar (hanya tampilan) supaya tombol langsung terlihat dan mudah dipencet.
              b.style.outline = '4px solid #F2B705';
              b.style.outlineOffset = '3px';
              b.style.boxShadow = '0 0 0 8px rgba(242,183,5,.35)';
              b.style.fontSize = '1.2em';
              b.style.fontWeight = 'bold';
              b.style.padding = '14px 24px';
              b.style.minHeight = '56px';
              b.addEventListener('click', function(){
                try { PengingatAbsen.onPresensiClicked(); } catch (e) {}
              }, true);
              // Kartu matkul lain diredupkan agar tidak salah pencet (hanya bila kartu matkul ini ketemu).
              if (p.matched) {
                p.all.forEach(function(c){ if (c.card !== open.card) c.card.style.opacity = '0.4'; });
              }
              // Gulir ke tengah sekali saja saat pertama disorot; pengecekan berikutnya tidak menggulir
              // lagi supaya tidak mengganggu bila pengguna sedang menggulir.
              b.scrollIntoView({block: 'center', inline: 'center', behavior: 'smooth'});
            }
            return 'OPEN';
          }
          if (p.all.length) {
            return !p.matched && (p.weak || p.all.some(function(c){ return c.bare; })) ? 'UNRECOGNIZED' : 'WAITING';
          }
          // Tanpa kartu: halaman yang belum login (data akun tidak tampil) juga menulis "Belum Ada Presensi".
          var rendered = /copyright/i.test(text);
          if (rendered && !__logged(text)) return 'NOT_LOGGED';
          if (/belum ada presensi/i.test(text)) return 'EMPTY';
          return __filled(text) ? 'UNRECOGNIZED' : 'LOADING';
        })(${JSONObject.quote(courseName)});
    """

    /**
     * Kode JS bersama: mencari form login yang BENAR-BENAR tampil di layar.
     * Syarat: tepat satu kolom password terlihat (form ganti password / menu tersembunyi diabaikan),
     * ada kolom NIM/username, dan tombol Masuk/Login. Hasil: objek {pw, user, btn, form} atau string status.
     */
    private const val FIND_LOGIN_JS = """
        function __shown(e){
          var r = e.getBoundingClientRect(), s = window.getComputedStyle(e);
          return r.width > 0 && r.height > 0 && s.visibility !== 'hidden' && s.display !== 'none' &&
            r.right > 0 && r.bottom > 0 && r.left < window.innerWidth && r.top < Math.max(window.innerHeight, document.documentElement.scrollHeight);
        }
        function __findLogin(){
          var pws = Array.prototype.slice.call(document.querySelectorAll('input[type=password]')).filter(__shown);
          if (pws.length === 0) return 'NO_FORM';
          if (pws.length !== 1) return 'NOT_LOGIN';
          var pw = pws[0], scope = pw.form || document;
          var texts = Array.prototype.slice.call(scope.querySelectorAll('input')).filter(function(e){
            var t = (e.getAttribute('type') || 'text').toLowerCase();
            return __shown(e) && ['text','email','number','tel'].indexOf(t) >= 0;
          });
          var user = texts.filter(function(e){
            return /nim|user|login|email|npm|induk/i.test((e.name||'') + ' ' + (e.id||'') + ' ' + (e.placeholder||'') + ' ' + (e.getAttribute('aria-label')||''));
          })[0] || (texts.length === 1 ? texts[0] : null);
          if (!user) return 'NOT_LOGIN';
          var btns = Array.prototype.slice.call(scope.querySelectorAll('button,input[type=submit],input[type=button],a')).filter(__shown);
          var btn = btns.filter(function(b){ return /masuk|login|log in|sign\s*in/i.test(b.innerText || b.value || ''); })[0] ||
            btns.filter(function(b){ return (b.getAttribute('type') || '').toLowerCase() === 'submit'; })[0];
          if (!btn) return 'NOT_LOGIN';
          return { pw: pw, user: user, btn: btn };
        }
    """

    /** Hanya mendeteksi apakah halaman login sedang tampil. */
    val DETECT_LOGIN_SCRIPT = """
        (function(){
          $FIND_LOGIN_JS
          var f = __findLogin();
          return typeof f === 'string' ? f : 'LOGIN_PAGE';
        })();
    """

    /** Isi NIM & password pada form login yang tampil, lalu tekan tombol Masuk/Login. */
    fun fillLoginScript(nim: String, password: String): String = """
        (function(nim, pw){
          $FIND_LOGIN_JS
          var f = __findLogin();
          if (typeof f === 'string') return f;
          var setter = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value').set;
          function put(el, v){
            el.focus();
            setter.call(el, v);
            el.dispatchEvent(new Event('input', {bubbles:true}));
            el.dispatchEvent(new Event('change', {bubbles:true}));
            el.blur();
          }
          put(f.user, nim);
          put(f.pw, pw);
          setTimeout(function(){ f.btn.click(); }, 300);
          return 'SUBMITTED';
        })(${JSONObject.quote(nim)}, ${JSONObject.quote(password)});
    """
}
