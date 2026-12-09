package com.aplikasihardi;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * AUDIO GAME SEPAK BOLA UNTUK TUNANETRA - mode karier.
 * Semua UI dibuat lewat kode (tanpa layout XML).
 * Narator: Google TTS (com.google.android.tts), efek suara disintesis lewat kode (tanpa file audio).
 *
 * Kiri-kanan stereo: serangan Anda terdengar dari KANAN, serangan lawan dari KIRI.
 */
public class MainActivity extends Activity {

    // ====================================================== MODEL
    static class Player {
        String name; int pos; int rating; int goals; boolean off;
        Player(String n, int p, int r) { name = n; pos = p; rating = r; }
    }

    static class Team {
        String name; List<Player> pl = new ArrayList<>();
        Team(String n) { name = n; }
    }

    static final String[] POS = {"Kiper", "Bek", "Gelandang", "Penyerang"};
    static final String[] FIRST = {"Andi", "Budi", "Rizky", "Fajar", "Dimas", "Bayu", "Yoga", "Agus", "Eko", "Rendi",
            "Arif", "Hendra", "Galih", "Wahyu", "Taufik", "Ilham", "Reza", "Dani", "Joko", "Candra", "Bagas", "Farhan",
            "Gilang", "Hafiz", "Irfan", "Krisna", "Lutfi", "Mario", "Nanda", "Oki", "Pandu", "Rama", "Satria", "Tegar"};
    static final String[] LAST = {"Pratama", "Saputra", "Wijaya", "Kusuma", "Hidayat", "Nugroho", "Santoso", "Permana",
            "Ramadhan", "Firmansyah", "Setiawan", "Maulana", "Prasetyo", "Utomo", "Siregar", "Lubis"};
    static final String[] CLUBS = {"Macan Kemayoran", "Banteng Perkasa", "Elang Timur", "Badak Hitam", "Naga Laut",
            "Rajawali FC", "Harimau Putih"};
    static final String[] SHOT = {"tembakan keras", "tendangan voli", "sundulan", "tembakan jarak jauh",
            "sepakan mendatar", "tendangan melengkung"};
    static final String[] BUILD = {"Bola terus bergulir ke depan kotak penalti.", "Serangan yang berbahaya!",
            "Ruang terbuka di depan gawang!", "Pertahanan lawan mulai goyah."};
    static final int TEAMS = 8, ROUNDS = 7;

    // ====================================================== FIELDS
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Random rnd = new Random();
    private SharedPreferences prefs;

    // TTS
    private TextToSpeech tts;
    private boolean ttsReady = false, triedFallback = false;
    private int speechToken = 0, asideCount = 0;
    private Runnable afterSpeech;
    private String pendingText;

    // UI
    private LinearLayout content;
    private TextView scoreTv;
    private Button pauseBtn;
    private Runnable backAction;
    private View lastTap; private long lastTapTime;
    private long exitConfirmTime;

    // Karier
    private Team[] teams = new Team[TEAMS];
    private int season = 1, round = 0;
    private int[] pts = new int[TEAMS], gf = new int[TEAMS], ga = new int[TEAMS], pld = new int[TEAMS];
    private int[][][] fixtures = new int[ROUNDS][TEAMS / 2][2];

    // Pertandingan
    private boolean matchOn, paused, pausedAtStep, secondHalf, evExcited;
    private int minute, hs, ag, tactic = 1, oppIdx;
    private Team home, away;
    private final Set<Player> scorersThisMatch = new HashSet<>();

    // Audio SFX
    static final int SR = 22050;
    private final Map<String, short[]> sfxMap = new HashMap<>();
    private AudioTrack crowdTrack;
    private float crowdBase = 0.16f;

    // ====================================================== LIFECYCLE
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        prefs = getSharedPreferences("karier_sepakbola", MODE_PRIVATE);
        initSounds();
        initTts();
        loadCareer();
        showMenu();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (matchOn) { paused = true; if (pauseBtn != null) pauseBtn.setText("Lanjutkan"); }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        matchOn = false;
        h.removeCallbacksAndMessages(null);
        stopCrowd();
        if (tts != null) { tts.stop(); tts.shutdown(); }
    }

    @Override
    public void onBackPressed() {
        if (backAction != null) backAction.run(); else super.onBackPressed();
    }

    // ====================================================== TTS (GOOGLE)
    private void initTts() {
        try {
            tts = new TextToSpeech(this, this::onTtsInit, "com.google.android.tts");
        } catch (Exception e) {
            tts = new TextToSpeech(this, this::onTtsInit);
        }
    }

    private void onTtsInit(int status) {
        if (status != TextToSpeech.SUCCESS) {
            if (!triedFallback) {
                triedFallback = true;
                try { tts.shutdown(); } catch (Exception ignored) { }
                tts = new TextToSpeech(this, this::onTtsInit); // mesin TTS bawaan perangkat
            }
            return;
        }
        int r = tts.setLanguage(new Locale("id", "ID"));
        if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED)
            tts.setLanguage(Locale.getDefault());
        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override public void onStart(String id) { }
            @Override public void onDone(String id) { speechDone(id); }
            @Override public void onError(String id) { speechDone(id); }
            @Override public void onStop(String id, boolean interrupted) { if (!interrupted) speechDone(id); }
        });
        ttsReady = true;
        if (pendingText != null) { String t = pendingText; pendingText = null; speakAside(t); }
    }

    private void speechDone(final String id) {
        h.post(() -> {
            if (id != null && id.equals("u" + speechToken) && afterSpeech != null) {
                Runnable r = afterSpeech; afterSpeech = null; r.run();
            }
        });
    }

    /** Bicara. 'after' dijalankan setelah selesai (dengan pengaman waktu). */
    private void say(String text, boolean flush, boolean excited, final Runnable after) {
        final int tok = ++speechToken;
        afterSpeech = after;
        long guard = 6000 + text.length() * 90L;
        if (!ttsReady) {
            pendingText = text;
            if (after != null) h.postDelayed(() -> fire(tok, after), 2500);
            return;
        }
        tts.setPitch(excited ? 1.2f : 1.0f);
        tts.setSpeechRate(excited ? 1.1f : 1.0f);
        tts.speak(text, flush ? TextToSpeech.QUEUE_FLUSH : TextToSpeech.QUEUE_ADD, null, "u" + tok);
        if (after != null) h.postDelayed(() -> fire(tok, after), guard);
    }

    private void fire(int tok, Runnable after) {
        if (tok == speechToken && afterSpeech == after) { afterSpeech = null; after.run(); }
    }

    /** Bicara sampingan (tidak mengganggu alur narasi pertandingan). */
    private void speakAside(String text) {
        if (!ttsReady) { pendingText = text; return; }
        tts.setPitch(1.0f); tts.setSpeechRate(1.0f);
        tts.speak(text, TextToSpeech.QUEUE_ADD, null, "a" + (asideCount++));
    }

    /** Suara menu - dimatikan bila TalkBack aktif agar tidak dobel. */
    private void uiSay(String text) {
        if (!touchExplore()) say(text, true, false, null);
    }

    private boolean touchExplore() {
        AccessibilityManager am = (AccessibilityManager) getSystemService(Context.ACCESSIBILITY_SERVICE);
        return am != null && am.isEnabled() && am.isTouchExplorationEnabled();
    }

    // ====================================================== UI HELPERS
    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    private void screen(String title) {
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Color.BLACK);
        LinearLayout ll = new LinearLayout(this);
        ll.setOrientation(LinearLayout.VERTICAL);
        ll.setPadding(dp(16), dp(24), dp(16), dp(24));
        sv.addView(ll, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(sv);
        content = ll; scoreTv = null; pauseBtn = null;
        TextView t = text(title, 30, Color.YELLOW);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        if (Build.VERSION.SDK_INT >= 28) t.setAccessibilityHeading(true);
    }

    private TextView text(String s, int sp, int color) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(sp); t.setTextColor(color);
        t.setPadding(0, dp(8), 0, dp(8));
        content.addView(t);
        return t;
    }

    private Button btn(String label, final Runnable action) {
        final Button b = new Button(this);
        b.setText(label); b.setTextSize(22); b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setBackgroundColor(Color.rgb(25, 70, 170));
        b.setMinHeight(dp(84));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(8), 0, dp(8));
        b.setLayoutParams(lp);
        b.setOnClickListener(v -> {
            if (touchExplore() || doubleTapOk(b)) action.run();
            else speakAside(label + ". Ketuk dua kali untuk memilih.");
        });
        content.addView(b);
        return b;
    }

    /** Tanpa TalkBack: ketukan pertama membacakan tombol, ketukan kedua memilih. */
    private boolean doubleTapOk(View v) {
        long n = System.currentTimeMillis();
        if (v == lastTap && n - lastTapTime < 4000) { lastTap = null; return true; }
        lastTap = v; lastTapTime = n;
        return false;
    }

    // ====================================================== MENU
    private void showMenu() {
        backAction = null;
        screen("Sepak Bola Audio");
        text("Game sepak bola audio untuk tunanetra. Tanpa TalkBack: ketuk satu kali untuk mendengar tombol, "
                + "ketuk dua kali untuk memilih.", 18, Color.WHITE);
        if (teams[0] != null) btn("Lanjutkan Karier", this::showHub);
        btn("Karier Baru", this::newCareerScreen);
        btn("Cara Bermain", this::showHelp);
        btn("Keluar", this::finish);
        uiSay("Sepak Bola Audio. Menu utama. Ketuk satu kali untuk mendengar tombol, ketuk dua kali untuk memilih.");
    }

    private void showHelp() {
        backAction = this::showMenu;
        screen("Cara Bermain");
        String help = "Ini game karier sepak bola. Satu musim terdiri dari tujuh pertandingan melawan tujuh klub. "
                + "Di menu atur skuad, Anda bisa mengganti nama klub, nama setiap pemain, dan posisinya: "
                + "kiper, bek, gelandang, atau penyerang. Ada juga formasi cepat. "
                + "Saat pertandingan, narator membacakan jalannya laga. Suara stereo membantu: "
                + "serangan Anda terdengar dari kanan, serangan lawan dari kiri. "
                + "Gunakan tombol taktik menyerang, seimbang, atau bertahan kapan saja, dan tombol skor untuk "
                + "mendengar menit dan skor. Pemain yang sering bermain dan mencetak gol akan naik rating. "
                + "Gunakan headphone untuk pengalaman terbaik.";
        text(help, 20, Color.WHITE);
        btn("Kembali", this::showMenu);
        say(help, true, false, null);
    }

    // ====================================================== KARIER
    private void newCareerScreen() {
        backAction = this::showMenu;
        screen("Karier Baru");
        text("Ketik nama klub Anda:", 20, Color.WHITE);
        final EditText et = new EditText(this);
        et.setText("Garuda Muda"); et.setTextSize(24);
        et.setTextColor(Color.WHITE); et.setBackgroundColor(Color.rgb(45, 45, 45));
        et.setContentDescription("Nama klub");
        et.setSingleLine(true);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        content.addView(et);
        btn("Mulai Karier", () -> {
            String n = et.getText().toString().trim();
            createCareer(n.isEmpty() ? "Garuda Muda" : n);
            showHub();
            say("Karier dimulai. Buka atur skuad untuk mengganti nama dan posisi pemain.", false, false, null);
        });
        btn("Kembali", this::showMenu);
        uiSay("Karier baru. Isi nama klub, lalu pilih mulai karier.");
    }

    private void createCareer(String clubName) {
        teams[0] = genTeam(clubName, 52, true);
        for (int i = 1; i < TEAMS; i++) teams[i] = genTeam(CLUBS[i - 1], 46 + i * 3 + rnd.nextInt(4), false);
        season = 1; round = 0;
        resetTable(); buildFixtures(); save();
    }

    private Team genTeam(String name, int level, boolean user) {
        Team t = new Team(name);
        Set<String> used = new HashSet<>();
        for (int i = 0; i < 11; i++) {
            String n;
            do { n = FIRST[rnd.nextInt(FIRST.length)]; if (rnd.nextBoolean()) n += " " + LAST[rnd.nextInt(LAST.length)]; }
            while (!used.add(n));
            t.pl.add(new Player(n, 0, clamp(level + rnd.nextInt(11) - 5, 35, 95)));
        }
        int[][] forms = {{4, 4, 2}, {4, 3, 3}, {3, 5, 2}, {5, 3, 2}};
        int[] f = user ? forms[0] : forms[rnd.nextInt(forms.length)];
        setFormation(t, f[0], f[1], f[2]);
        return t;
    }

    private void setFormation(Team t, int d, int m, int f) {
        for (int i = 0; i < t.pl.size(); i++) {
            int pos;
            if (i == 0) pos = 0; else if (i <= d) pos = 1; else if (i <= d + m) pos = 2; else pos = 3;
            t.pl.get(i).pos = pos;
        }
    }

    private void resetTable() {
        Arrays.fill(pts, 0); Arrays.fill(gf, 0); Arrays.fill(ga, 0); Arrays.fill(pld, 0);
    }

    private void buildFixtures() {
        int[] arr = new int[TEAMS];
        for (int i = 0; i < TEAMS; i++) arr[i] = i;
        for (int r = 0; r < ROUNDS; r++) {
            for (int i = 0; i < TEAMS / 2; i++) { fixtures[r][i][0] = arr[i]; fixtures[r][i][1] = arr[TEAMS - 1 - i]; }
            int last = arr[TEAMS - 1];
            for (int i = TEAMS - 1; i > 1; i--) arr[i] = arr[i - 1];
            arr[1] = last;
        }
    }

    private int oppOf(int r) {
        for (int[] p : fixtures[r]) { if (p[0] == 0) return p[1]; if (p[1] == 0) return p[0]; }
        return 1;
    }

    private Integer[] ranking() {
        Integer[] idx = new Integer[TEAMS];
        for (int i = 0; i < TEAMS; i++) idx[i] = i;
        Arrays.sort(idx, new Comparator<Integer>() {
            @Override public int compare(Integer a, Integer b) {
                if (pts[b] != pts[a]) return pts[b] - pts[a];
                int gdA = gf[a] - ga[a], gdB = gf[b] - ga[b];
                if (gdB != gdA) return gdB - gdA;
                return gf[b] - gf[a];
            }
        });
        return idx;
    }

    private int rankOf(int team) {
        Integer[] r = ranking();
        for (int i = 0; i < r.length; i++) if (r[i] == team) return i;
        return 0;
    }

    private int avgRating(Team t) {
        int s = 0; for (Player p : t.pl) s += p.rating; return s / t.pl.size();
    }

    private String statusText() {
        Team o = teams[oppOf(round)];
        return "Musim " + season + ", pekan " + (round + 1) + " dari " + ROUNDS + ". " + teams[0].name
                + " peringkat " + (rankOf(0) + 1) + " dengan " + pts[0] + " poin. Lawan berikutnya " + o.name
                + ", rata-rata rating " + avgRating(o) + ", sedangkan rata-rata rating tim Anda " + avgRating(teams[0]) + ".";
    }

    private void showHub() {
        backAction = this::showMenu;
        screen("Pusat Karier");
        String st = statusText();
        text(st, 20, Color.WHITE);
        btn("Main pertandingan lawan " + teams[oppOf(round)].name, this::startMatch);
        btn("Atur skuad, nama, dan posisi pemain", this::showSquad);
        btn("Klasemen", this::showTable);
        btn("Bacakan status", () -> say(st, true, false, null));
        btn("Menu utama", this::showMenu);
        uiSay("Pusat karier. " + st);
    }

    private void showTable() {
        backAction = this::showHub;
        screen("Klasemen");
        StringBuilder sb = new StringBuilder();
        Integer[] r = ranking();
        for (int i = 0; i < r.length; i++) {
            int t = r[i];
            String line = "Peringkat " + (i + 1) + ", " + teams[t].name + (t == 0 ? " (Anda)" : "") + ", main " + pld[t]
                    + ", " + pts[t] + " poin, selisih gol " + (gf[t] - ga[t]) + ".";
            text(line, 18, t == 0 ? Color.YELLOW : Color.WHITE);
            sb.append(line).append(" ");
        }
        final String all = sb.toString();
        btn("Bacakan klasemen", () -> say(all, true, false, null));
        btn("Kembali", this::showHub);
        uiSay("Klasemen musim " + season + ".");
    }

    // ---------------------------------------------------- Atur skuad
    private String playerLine(int i) {
        Player p = teams[0].pl.get(i);
        return (i + 1) + ". " + p.name + ", " + POS[p.pos] + ", rating " + p.rating + ", gol " + p.goals;
    }

    private void showSquad() {
        backAction = this::showHub;
        screen("Atur Skuad");
        text("Klub: " + teams[0].name, 20, Color.WHITE);
        btn("Ubah nama klub", this::editClub);
        btn("Formasi cepat 4-4-2", () -> quickForm(4, 4, 2));
        btn("Formasi cepat 4-3-3", () -> quickForm(4, 3, 3));
        btn("Formasi cepat 3-5-2", () -> quickForm(3, 5, 2));
        btn("Bacakan susunan pemain", () -> say(lineupText(teams[0]), true, false, null));
        for (int i = 0; i < teams[0].pl.size(); i++) {
            final int idx = i;
            btn(playerLine(i), () -> editPlayer(idx));
        }
        btn("Kembali", this::showHub);
        uiSay("Atur skuad. Pilih pemain untuk mengubah nama dan posisinya.");
    }

    private void quickForm(int d, int m, int f) {
        setFormation(teams[0], d, m, f); save();
        showSquad();
        say("Formasi " + d + "-" + m + "-" + f + " diterapkan.", true, false, null);
    }

    private void editClub() {
        backAction = this::showSquad;
        screen("Ubah Nama Klub");
        final EditText et = new EditText(this);
        et.setText(teams[0].name); et.setTextSize(24);
        et.setTextColor(Color.WHITE); et.setBackgroundColor(Color.rgb(45, 45, 45));
        et.setContentDescription("Nama klub"); et.setSingleLine(true);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        content.addView(et);
        btn("Simpan", () -> {
            String n = et.getText().toString().trim();
            if (!n.isEmpty()) teams[0].name = n;
            save(); showSquad();
            say("Nama klub menjadi " + teams[0].name, true, false, null);
        });
        btn("Batal", this::showSquad);
        uiSay("Ubah nama klub.");
    }

    private void editPlayer(final int i) {
        backAction = this::showSquad;
        final Player p = teams[0].pl.get(i);
        screen("Pemain nomor " + (i + 1));
        text("Rating " + p.rating + ", gol musim ini dan seterusnya " + p.goals, 18, Color.WHITE);
        final EditText et = new EditText(this);
        et.setText(p.name); et.setTextSize(24);
        et.setTextColor(Color.WHITE); et.setBackgroundColor(Color.rgb(45, 45, 45));
        et.setContentDescription("Nama pemain nomor " + (i + 1)); et.setSingleLine(true);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        content.addView(et);
        final Button posBtn = btn("Posisi: " + POS[p.pos] + ". Ketuk untuk ganti posisi", null);
        posBtn.setOnClickListener(v -> {
            if (touchExplore() || doubleTapOk(posBtn)) {
                p.pos = (p.pos + 1) % 4;
                posBtn.setText("Posisi: " + POS[p.pos] + ". Ketuk untuk ganti posisi");
                speakAside("Posisi sekarang " + POS[p.pos]);
            } else speakAside("Ganti posisi. Ketuk dua kali untuk memilih.");
        });
        btn("Simpan dan kembali", () -> {
            String n = et.getText().toString().trim();
            if (!n.isEmpty()) p.name = n;
            save(); showSquad();
            say(p.name + ", " + POS[p.pos] + ", disimpan.", true, false, null);
        });
        btn("Batal", this::showSquad);
        uiSay("Ubah pemain nomor " + (i + 1) + ". Nama saat ini " + p.name + ", posisi " + POS[p.pos] + ".");
    }

    private String lineupText(Team t) {
        StringBuilder sb = new StringBuilder("Susunan pemain " + t.name + ". ");
        for (int pos = 0; pos < 4; pos++) {
            List<String> names = new ArrayList<>();
            for (Player p : t.pl) if (p.pos == pos) names.add(p.name);
            if (!names.isEmpty()) sb.append(POS[pos]).append(": ").append(join(names)).append(". ");
        }
        return sb.toString();
    }

    private String join(List<String> l) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < l.size(); i++) { if (i > 0) sb.append(i == l.size() - 1 ? " dan " : ", "); sb.append(l.get(i)); }
        return sb.toString();
    }

    // ====================================================== PERTANDINGAN
    private void startMatch() {
        oppIdx = oppOf(round);
        home = teams[0]; away = teams[oppIdx];
        for (Player p : home.pl) p.off = false;
        for (Player p : away.pl) p.off = false;
        scorersThisMatch.clear();
        minute = 0; hs = 0; ag = 0; tactic = 1;
        matchOn = true; paused = false; pausedAtStep = false; secondHalf = false;

        backAction = () -> speakAside("Gunakan tombol keluar pertandingan.");
        screen("Pertandingan");
        scoreTv = text(scoreLine(), 24, Color.WHITE);
        btn("Taktik menyerang", () -> setTactic(2));
        btn("Taktik seimbang", () -> setTactic(1));
        btn("Taktik bertahan", () -> setTactic(0));
        btn("Dengar menit dan skor", () -> speakAside(scoreLine()));
        pauseBtn = btn("Jeda", () -> {
            paused = !paused;
            pauseBtn.setText(paused ? "Lanjutkan" : "Jeda");
            if (paused) speakAside("Pertandingan dijeda.");
            else { speakAside("Pertandingan dilanjutkan."); if (pausedAtStep) { pausedAtStep = false; scheduleStep(); } }
        });
        btn("Keluar pertandingan", () -> {
            long n = System.currentTimeMillis();
            if (n - exitConfirmTime < 5000) {
                matchOn = false; stopCrowd(); showHub();
                say("Anda keluar dari pertandingan. Hasil tidak dihitung.", true, false, null);
            } else { exitConfirmTime = n; speakAside("Pilih keluar sekali lagi dalam lima detik untuk keluar."); }
        });

        startCrowd();
        sfx("whistle", 0f, 0, 0.6f);
        String intro = "Selamat datang di stadion! " + home.name + " menjamu " + away.name + ". "
                + lineupText(home) + " Pertandingan akan segera dimulai.";
        say(intro, true, false, () -> {
            sfx("kickoff", 0f, 0, 1f);
            say("Peluit kickoff dibunyikan! Pertandingan dimulai!", false, true, this::scheduleStep);
        });
    }

    private void setTactic(int t) {
        tactic = t;
        speakAside(t == 2 ? "Taktik menyerang." : t == 0 ? "Taktik bertahan." : "Taktik seimbang.");
    }

    private String scoreLine() {
        return "Menit " + minute + ". " + (home != null ? home.name : "") + " " + hs + ", "
                + (away != null ? away.name : "") + " " + ag + ".";
    }

    private void updateScore() { if (scoreTv != null) scoreTv.setText(scoreLine()); }

    private void scheduleStep() { h.postDelayed(this::step, 500); }

    private void step() {
        if (!matchOn) return;
        if (paused) { pausedAtStep = true; return; }
        minute += 1 + rnd.nextInt(3);
        if (!secondHalf && minute >= 45) { minute = 45; updateScore(); halftime(); return; }
        if (minute >= 90) { minute = 90; updateScore(); fulltime(); return; }
        updateScore();
        String text = nextEvent();
        say(text, false, evExcited, this::scheduleStep);
    }

    private void halftime() {
        sfx("half", 0f, 0, 1f);
        crowdBoost(0.4f, 3000);
        String t = "Peluit babak pertama berakhir. Skor " + home.name + " " + hs + ", " + away.name + " " + ag
                + ". Anda punya beberapa detik untuk mengubah taktik.";
        say(t, false, false, () -> h.postDelayed(() -> {
            if (!matchOn) return;
            secondHalf = true;
            sfx("kickoff", 0f, 0, 1f);
            say("Babak kedua dimulai!", false, true, this::scheduleStep);
        }, 6000));
    }

    private void fulltime() {
        matchOn = false;
        sfx("full", 0f, 0, 1f);
        crowdBoost(0.45f, 5000);
        String res = hs > ag ? "Kemenangan untuk " + home.name + "!" : hs < ag ? "Kekalahan. " + away.name + " menang."
                : "Hasil imbang.";
        String t = "Peluit panjang! Pertandingan selesai. " + home.name + " " + hs + ", " + away.name + " " + ag + ". " + res;
        say(t, false, hs > ag, this::finishMatch);
    }

    // ---------------------------------------------------- Mesin kejadian
    private double[] str(Team t) {
        double sg = 0, sd = 0, sm = 0, sf = 0; int ng = 0, nd = 0, nm = 0, nf = 0, off = 0;
        for (Player p : t.pl) {
            if (p.off) { off++; continue; }
            switch (p.pos) {
                case 0: sg += p.rating; ng++; break;
                case 1: sd += p.rating; nd++; break;
                case 2: sm += p.rating; nm++; break;
                default: sf += p.rating; nf++;
            }
        }
        double atk = (nf + nm * 0.5 > 0) ? (sf + sm * 0.5) / (nf + nm * 0.5) : 30;
        double mid = (nm + 0.3 * (nf + nd) > 0) ? (sm + 0.3 * (sf + sd)) / (nm + 0.3 * (nf + nd)) : 30;
        double def = (nd + nm * 0.5 > 0) ? (sd + sm * 0.5) / (nd + nm * 0.5) : 30;
        double gk = ng > 0 ? sg / ng : 20;
        if (nf == 0) atk *= 0.6;
        if (nd == 0) def *= 0.6;
        if (nm == 0) mid *= 0.7;
        double f = Math.pow(0.9, off);
        return new double[]{atk * f, mid * f, def * f, gk};
    }

    private Player pick(Team t, double[] w) {
        double tot = 0;
        for (Player p : t.pl) if (!p.off) tot += w[p.pos] * p.rating;
        if (tot <= 0) { for (Player p : t.pl) if (!p.off) return p; return t.pl.get(0); }
        double r = rnd.nextDouble() * tot; Player last = t.pl.get(0);
        for (Player p : t.pl) {
            if (p.off) continue;
            last = p; r -= w[p.pos] * p.rating;
            if (r <= 0) return p;
        }
        return last;
    }

    private Player keeper(Team t) {
        for (Player p : t.pl) if (!p.off && p.pos == 0) return p;
        return null;
    }

    private String gkName(Team t) {
        Player k = keeper(t);
        return k != null ? "Kiper " + k.name : "Gawang tanpa kiper";
    }

    private int onField(Team t) { int c = 0; for (Player p : t.pl) if (!p.off) c++; return c; }

    private String pickOf(String[] a) { return a[rnd.nextInt(a.length)]; }

    private String nextEvent() {
        evExcited = false;
        double[] su = str(home), so = str(away);
        double pu = clamp(su[1] / (su[1] + so[1]) + (tactic - 1) * 0.07, 0.2, 0.8);
        boolean ua = rnd.nextDouble() < pu;
        Team T = ua ? home : away, D = ua ? away : home;
        double[] st = ua ? su : so, sd = ua ? so : su;
        float pan = ua ? 0.7f : -0.7f;
        String pre = "Menit " + minute + ". ";
        double r = rnd.nextDouble();

        if (r < 0.09) return pre + foul(T, D, pan);
        if (r < 0.15) {
            Player p = pick(T, new double[]{0, 0.2, 1, 3});
            sfx("whistle", pan, 250, 0.8f);
            return pre + p.name + " dari " + T.name + " terjebak offside. Peluit wasit dibunyikan, serangan dibatalkan.";
        }

        double pc = clamp(0.34 + (st[0] - sd[2]) / 150.0 + (tactic - 1) * 0.05, 0.12, 0.7);
        Player a = pick(T, new double[]{0.3, 2, 3, 1}), b = pick(T, new double[]{0, 1, 3, 2});
        for (int k = 0; k < 3 && b == a; k++) b = pick(T, new double[]{0, 1, 3, 2});
        Player d = pick(D, new double[]{0, 3, 2, 1});

        if (rnd.nextDouble() >= pc) {
            int v = rnd.nextInt(3);
            if (v == 0) {
                sfx("pass", pan * 0.5f, 0, 1f); sfx("tackle", pan, 450, 1f);
                return pre + a.name + " mengoper bola ke " + b.name + ", tapi umpan dipotong " + d.name + " dari " + D.name + ".";
            } else if (v == 1) {
                sfx("bounce", pan * 0.5f, 0, 1f); sfx("tackle", pan, 500, 1f);
                return pre + a.name + " menggiring bola, namun dihadang tekel bersih " + d.name + ".";
            } else {
                sfx("pass", pan * 0.6f, 0, 1f); sfx("pass", pan * 0.3f, 450, 1f);
                return pre + "Serangan " + T.name + " kandas. Bola jatuh ke kaki " + d.name + ".";
            }
        }
        sfx("pass", pan * 0.4f, 0, 1f); sfx("pass", pan * 0.8f, 500, 1f);
        crowdBoost(0.28f, 2500);
        String s = pre + a.name + " mengoper ke " + b.name + ". " + pickOf(BUILD) + " ";
        return s + shot(T, D, pan);
    }

    private String shot(Team T, Team D, float pan) {
        Player sh = pick(T, new double[]{0, 0.3, 1.5, 3});
        Player gk = keeper(D);
        int gkr = gk != null ? gk.rating : 20;
        String st = pickOf(SHOT);
        sfx("kick", pan, 700, 1f);
        String s = sh.name + " melepaskan " + st + "! ";
        double onT = clamp(0.45 + (sh.rating - 60) / 150.0, 0.25, 0.75);
        if (rnd.nextDouble() > onT) {
            double q = rnd.nextDouble();
            sfx("groan", 0f, 1100, 0.6f);
            if (q < 0.25) { sfx("post", pan, 1000, 1f); return s + "Membentur tiang gawang! Hampir saja!"; }
            if (q < 0.65) return s + "Bola melebar tipis di sisi gawang.";
            return s + "Bola melambung di atas mistar.";
        }
        double pg = clamp(0.32 + (sh.rating - gkr) / 160.0, 0.12, 0.65);
        if (rnd.nextDouble() < pg) {
            Player as = rnd.nextDouble() < 0.6 ? pickOther(T, sh) : null;
            return s + goal(T, sh, as, "mencetak gol lewat " + st, pan, 1000);
        }
        sfx("save", pan, 1050, 1f);
        s += gkName(D) + " menepis bola dengan gemilang! ";
        if (rnd.nextDouble() < 0.35) {
            s += "Bola hasil tepisan menjadi tendangan sudut. ";
            sfx("whistle", pan, 2500, 0.5f);
            if (rnd.nextDouble() < 0.15) {
                Player hd = pick(T, new double[]{0, 2, 1, 2});
                return s + goal(T, hd, null, "menyundul bola hasil tendangan sudut masuk ke gawang", pan, 3200);
            }
            s += "Tendangan sudut berhasil dihalau pemain bertahan.";
        }
        return s;
    }

    private Player pickOther(Team T, Player not) {
        Player p = pick(T, new double[]{0, 1, 3, 2});
        for (int k = 0; k < 4 && p == not; k++) p = pick(T, new double[]{0, 1, 3, 2});
        return p == not ? null : p;
    }

    private String goal(Team T, Player sc, Player as, String how, float pan, long delay) {
        boolean u = (T == home);
        if (u) hs++; else ag++;
        sc.goals++;
        if (u) scorersThisMatch.add(sc);
        evExcited = true;
        sfx("net", pan, delay + 250, 1f);
        if (u) { sfx("cheer", 0f, delay + 400, 1f); crowdBoost(0.6f, 5000); }
        else { sfx("groan", 0f, delay + 400, 0.9f); crowdBoost(0.3f, 3500); }
        updateScore();
        return (u ? "GOOOOL! GOOOOL untuk " + T.name + "! " : "Gol. " + T.name + " mencetak gol. ")
                + sc.name + " " + how + ". "
                + (as != null ? "Assist dari " + as.name + ". " : "")
                + "Skor sekarang " + home.name + " " + hs + ", " + away.name + " " + ag + ".";
    }

    private String foul(Team T, Team D, float pan) {
        Player fo = pick(D, new double[]{0, 3, 2, 1});
        Player vi = pick(T, new double[]{0, 1, 2, 3});
        sfx("tackle", pan, 0, 1f); sfx("whistle", pan, 350, 0.9f);
        String s = fo.name + " dari " + D.name + " menjatuhkan " + vi.name + ". ";
        double c = rnd.nextDouble();
        if (c < 0.03) {
            fo.off = true;
            sfx("card", pan, 1000, 1f);
            s += "Kartu merah! " + fo.name + " harus keluar lapangan. " + D.name + " bermain dengan " + onField(D) + " pemain. ";
        } else if (c < 0.25) {
            sfx("card", pan, 1000, 1f);
            s += "Kartu kuning untuk " + fo.name + ". ";
        }
        double p = rnd.nextDouble();
        if (p < 0.18) {
            Player tk = pick(T, new double[]{0, 0.1, 1, 3});
            Player gk = keeper(D);
            s += "Wasit menunjuk titik putih! Penalti untuk " + T.name + "! " + tk.name + " maju sebagai eksekutor. ";
            sfx("drum", 0f, 1500, 0.8f);
            sfx("kick", pan, 3800, 1f);
            double pg = clamp(0.78 + (tk.rating - (gk != null ? gk.rating : 20)) / 400.0, 0.5, 0.92);
            if (rnd.nextDouble() < pg) {
                s += goal(T, tk, null, "menaklukkan kiper dari titik penalti", pan, 3800);
            } else if (rnd.nextBoolean()) {
                sfx("save", pan, 3900, 1f); sfx("groan", 0f, 4000, 0.8f);
                s += tk.name + " gagal! Penalti ditepis kiper!";
            } else {
                sfx("post", pan, 3900, 1f); sfx("groan", 0f, 4000, 0.8f);
                s += tk.name + " gagal! Tendangannya membentur mistar!";
            }
        } else if (p < 0.5) {
            Player ft = pick(T, new double[]{0, 0.3, 2, 2});
            sfx("kick", pan, 2000, 1f);
            if (rnd.nextDouble() < 0.10 + (ft.rating - 60) / 400.0) {
                s += goal(T, ft, null, "mencetak gol indah lewat tendangan bebas", pan, 2000);
            } else {
                sfx("groan", 0f, 2300, 0.6f);
                s += "Tendangan bebas " + ft.name + (rnd.nextBoolean() ? " diblok pagar betis." : " melambung tinggi di atas gawang.");
            }
        } else {
            s += "Tendangan bebas dilakukan, tapi tidak membahayakan.";
        }
        return s;
    }

    // ---------------------------------------------------- Akhir pertandingan
    private void finishMatch() {
        stopCrowd();
        StringBuilder sb = new StringBuilder();
        applyResult(0, oppIdx, hs, ag);
        for (int[] p : fixtures[round]) {
            if (p[0] == 0 || p[1] == 0) continue;
            int[] sc = quickScore(teams[p[0]], teams[p[1]]);
            applyResult(p[0], p[1], sc[0], sc[1]);
        }
        boolean win = hs > ag;
        List<String> up = new ArrayList<>();
        for (Player p : teams[0].pl) {
            double ch = 0.30 + (win ? 0.15 : 0) + (scorersThisMatch.contains(p) ? 0.25 : 0);
            if (rnd.nextDouble() < ch && p.rating < 99) { p.rating++; up.add(p.name); }
        }
        sb.append(hs > ag ? "Tiga poin untuk Anda. " : hs == ag ? "Satu poin dibagi. " : "Tidak ada poin kali ini. ");
        if (!up.isEmpty()) {
            List<String> shown = up.size() > 4 ? up.subList(0, 4) : up;
            sb.append("Rating naik: ").append(join(shown)).append(up.size() > 4 ? " dan beberapa pemain lain. " : ". ");
        }
        round++;
        if (round >= ROUNDS) {
            int rank = rankOf(0) + 1;
            sb.append("Musim ").append(season).append(" selesai. ");
            sb.append(rank == 1 ? "Selamat, Anda juara liga! " : "Anda finis di peringkat " + rank + ". ");
            season++; round = 0;
            resetTable();
            for (int i = 1; i < TEAMS; i++) for (Player p : teams[i].pl) p.rating = Math.min(95, p.rating + 2);
            buildFixtures();
            sb.append("Musim ").append(season).append(" dimulai, lawan makin kuat.");
        }
        save();
        say(sb.toString(), false, false, this::showHub);
    }

    private void applyResult(int a, int b, int ga1, int gb1) {
        pld[a]++; pld[b]++;
        gf[a] += ga1; ga[a] += gb1; gf[b] += gb1; ga[b] += ga1;
        if (ga1 > gb1) pts[a] += 3; else if (ga1 < gb1) pts[b] += 3; else { pts[a]++; pts[b]++; }
    }

    private int[] quickScore(Team a, Team b) {
        double[] sa = str(a), sb = str(b);
        double ea = 1.3 * Math.exp(((sa[0] - sb[2]) * 0.6 + (sa[1] - sb[1]) * 0.3 - (sb[3] - 60) * 0.1) / 50.0);
        double eb = 1.3 * Math.exp(((sb[0] - sa[2]) * 0.6 + (sb[1] - sa[1]) * 0.3 - (sa[3] - 60) * 0.1) / 50.0);
        return new int[]{poisson(clamp(ea, 0.2, 4)), poisson(clamp(eb, 0.2, 4))};
    }

    private int poisson(double lambda) {
        double L = Math.exp(-lambda), p = 1; int k = 0;
        do { k++; p *= rnd.nextDouble(); } while (p > L);
        return k - 1;
    }

    private static double clamp(double v, double lo, double hi) { return Math.max(lo, Math.min(hi, v)); }
    private static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }

    // ====================================================== SIMPAN / MUAT
    private JSONArray arr(int[] a) { JSONArray j = new JSONArray(); for (int v : a) j.put(v); return j; }
    private int[] unarr(JSONArray j) { int[] a = new int[j.length()]; for (int i = 0; i < a.length; i++) a[i] = j.optInt(i); return a; }

    private void save() {
        try {
            JSONObject o = new JSONObject();
            o.put("season", season); o.put("round", round);
            o.put("pts", arr(pts)); o.put("gf", arr(gf)); o.put("ga", arr(ga)); o.put("pld", arr(pld));
            JSONArray ts = new JSONArray();
            for (Team t : teams) {
                JSONObject to = new JSONObject();
                to.put("name", t.name);
                JSONArray ps = new JSONArray();
                for (Player p : t.pl) {
                    JSONArray pa = new JSONArray();
                    pa.put(p.name); pa.put(p.pos); pa.put(p.rating); pa.put(p.goals);
                    ps.put(pa);
                }
                to.put("players", ps);
                ts.put(to);
            }
            o.put("teams", ts);
            prefs.edit().putString("career", o.toString()).apply();
        } catch (Exception ignored) { }
    }

    private void loadCareer() {
        String s = prefs.getString("career", null);
        if (s == null) return;
        try {
            JSONObject o = new JSONObject(s);
            season = o.getInt("season"); round = o.getInt("round");
            pts = unarr(o.getJSONArray("pts")); gf = unarr(o.getJSONArray("gf"));
            ga = unarr(o.getJSONArray("ga")); pld = unarr(o.getJSONArray("pld"));
            JSONArray ts = o.getJSONArray("teams");
            Team[] loaded = new Team[TEAMS];
            for (int i = 0; i < TEAMS; i++) {
                JSONObject to = ts.getJSONObject(i);
                Team t = new Team(to.getString("name"));
                JSONArray ps = to.getJSONArray("players");
                for (int k = 0; k < ps.length(); k++) {
                    JSONArray pa = ps.getJSONArray(k);
                    Player p = new Player(pa.getString(0), pa.getInt(1), pa.getInt(2));
                    p.goals = pa.getInt(3);
                    t.pl.add(p);
                }
                loaded[i] = t;
            }
            teams = loaded;
            buildFixtures();
        } catch (Exception e) {
            teams = new Team[TEAMS];
        }
    }

    // ====================================================== AUDIO: SINTESIS EFEK SUARA
    private int n(double sec) { return (int) (sec * SR); }

    private float[] noise(int len) {
        float[] x = new float[len];
        for (int i = 0; i < len; i++) x[i] = rnd.nextFloat() * 2f - 1f;
        return x;
    }

    private float[] lp(float[] x, float a) {
        float y = 0;
        for (int i = 0; i < x.length; i++) { y += a * (x[i] - y); x[i] = y; }
        return x;
    }

    private float[] sil(double sec) { return new float[n(sec)]; }

    private float[] cat(float[]... parts) {
        int tot = 0; for (float[] p : parts) tot += p.length;
        float[] o = new float[tot]; int k = 0;
        for (float[] p : parts) { System.arraycopy(p, 0, o, k, p.length); k += p.length; }
        return o;
    }

    private short[] pcm(float[] x, float gain) {
        short[] s = new short[x.length];
        for (int i = 0; i < x.length; i++) {
            float v = Math.max(-1f, Math.min(1f, x[i] * gain));
            s[i] = (short) (v * 32767);
        }
        return s;
    }

    private float[] whistleF(double dur) {
        int N = n(dur); float[] x = new float[N]; double ph = 0;
        for (int i = 0; i < N; i++) {
            double t = i / (double) SR;
            double f = 2850 * (1 + 0.025 * Math.sin(2 * Math.PI * 28 * t));
            ph += 2 * Math.PI * f / SR;
            double e = Math.min(1, t / 0.02) * Math.min(1, (dur - t) / 0.06);
            x[i] = (float) ((0.55 * Math.sin(ph) + 0.2 * Math.sin(2 * ph) + 0.08 * (rnd.nextDouble() * 2 - 1)) * e);
        }
        return x;
    }

    private float[] thump(double dur, double f0, double f1, double decay) {
        int N = n(dur); float[] x = new float[N]; double ph = 0;
        for (int i = 0; i < N; i++) {
            double t = i / (double) SR;
            double f = f0 * Math.exp(-t * 20) + f1;
            ph += 2 * Math.PI * f / SR;
            x[i] = (float) (0.9 * Math.sin(ph) * Math.exp(-t * decay) + 0.35 * (rnd.nextDouble() * 2 - 1) * Math.exp(-t * 70));
        }
        return x;
    }

    private void initSounds() {
        // peluit
        sfxMap.put("kickoff", pcm(whistleF(0.8), 0.8f));
        sfxMap.put("whistle", pcm(whistleF(0.45), 0.8f));
        sfxMap.put("half", pcm(cat(whistleF(0.5), sil(0.15), whistleF(0.5)), 0.8f));
        sfxMap.put("full", pcm(cat(whistleF(0.5), sil(0.15), whistleF(0.5), sil(0.15), whistleF(0.9)), 0.8f));

        // tendangan, operan, tekel
        sfxMap.put("kick", pcm(thump(0.25, 140, 55, 16), 0.9f));

        int N = n(0.14); float[] p = lp(noise(N), 0.35f);
        for (int i = 0; i < N; i++) { double t = i / (double) SR;
            p[i] = (float) (p[i] * 2.0 * Math.exp(-t * 45) + 0.4 * Math.sin(2 * Math.PI * 220 * t) * Math.exp(-t * 40)); }
        sfxMap.put("pass", pcm(p, 0.7f));

        N = n(0.22); float[] tk = lp(noise(N), 0.3f);
        for (int i = 0; i < N; i++) { double t = i / (double) SR;
            tk[i] = (float) (tk[i] * 2.5 * Math.exp(-t * 22) + 0.6 * Math.sin(2 * Math.PI * 90 * t) * Math.exp(-t * 18)); }
        sfxMap.put("tackle", pcm(tk, 0.9f));

        N = n(0.25); float[] bn = new float[N];
        double[] bt = {0, 0.09, 0.16}, ba = {0.8, 0.5, 0.25};
        for (int i = 0; i < N; i++) { double t = i / (double) SR; double v = 0;
            for (int k = 0; k < 3; k++) if (t >= bt[k]) v += ba[k] * Math.sin(2 * Math.PI * 180 * (t - bt[k])) * Math.exp(-(t - bt[k]) * 45);
            bn[i] = (float) v; }
        sfxMap.put("bounce", pcm(bn, 0.7f));

        // jaring, tiang, tepisan kiper
        N = n(0.7); float[] r = noise(N); float[] nt = new float[N];
        for (int i = 1; i < N; i++) { double t = i / (double) SR;
            double e = t < 0.04 ? t / 0.04 : Math.exp(-(t - 0.04) * 6);
            nt[i] = (float) ((r[i] - r[i - 1]) * 0.5 * e); }
        sfxMap.put("net", pcm(nt, 0.9f));

        N = n(1.0); float[] ps = new float[N];
        for (int i = 0; i < N; i++) { double t = i / (double) SR;
            ps[i] = (float) ((Math.sin(2 * Math.PI * 820 * t) + 0.5 * Math.sin(2 * Math.PI * 1640 * t)
                    + 0.3 * Math.sin(2 * Math.PI * 2460 * t)) * Math.exp(-t * 6) * 0.6
                    + (rnd.nextDouble() * 2 - 1) * Math.exp(-t * 200) * 0.5); }
        sfxMap.put("post", pcm(ps, 0.9f));

        N = n(0.2); float[] sv = lp(noise(N), 0.5f);
        for (int i = 0; i < N; i++) { double t = i / (double) SR;
            sv[i] = (float) (sv[i] * 2.5 * Math.exp(-t * 30) + 0.5 * Math.sin(2 * Math.PI * 300 * t) * Math.exp(-t * 35)); }
        sfxMap.put("save", pcm(sv, 0.9f));

        // kartu & drum penalti
        float[] beep = new float[n(0.15)];
        for (int i = 0; i < beep.length; i++) { double t = i / (double) SR;
            beep[i] = (float) (Math.sin(2 * Math.PI * 1200 * t) * Math.min(1, Math.min(t / 0.01, (0.15 - t) / 0.02))); }
        sfxMap.put("card", pcm(cat(beep, sil(0.08), beep), 0.6f));

        N = n(1.6); float[] dr = new float[N];
        for (int k = 0; k < 4; k++) { int off = n(0.4 * k);
            for (int i = 0; off + i < N && i < n(0.35); i++) { double t = i / (double) SR;
                dr[off + i] += (float) (Math.sin(2 * Math.PI * 65 * t) * Math.exp(-t * 9)); } }
        sfxMap.put("drum", pcm(dr, 0.9f));

        // sorak gol
        N = n(4.5); float[] ch = lp(noise(N), 0.18f);
        for (int i = 0; i < N; i++) { double t = i / (double) SR;
            double env = Math.min(t / 0.5, 1) * (t < 1.5 ? 1 : Math.exp(-(t - 1.5) * 0.9));
            double mod = 0.7 + 0.3 * Math.sin(2 * Math.PI * 7 * t);
            double voice = 0.10 * Math.sin(2 * Math.PI * (330 + 40 * Math.sin(2 * Math.PI * 5 * t)) * t)
                    + 0.07 * Math.sin(2 * Math.PI * (520 + 60 * Math.sin(2 * Math.PI * 4 * t)) * t);
            ch[i] = (float) ((ch[i] * 3.0 + voice) * env * mod); }
        sfxMap.put("cheer", pcm(ch, 1.0f));

        // "uuuh" kecewa
        N = n(1.3); float[] gr = lp(noise(N), 0.12f); double ph = 0;
        for (int i = 0; i < N; i++) { double t = i / (double) SR;
            ph += 2 * Math.PI * (260 - 90 * t / 1.3) / SR;
            double env = Math.min(t / 0.2, 1) * Math.exp(-t * 1.4);
            gr[i] = (float) ((gr[i] * 2.5 + 0.25 * Math.sin(ph)) * env); }
        sfxMap.put("groan", pcm(gr, 0.9f));

        // suasana penonton (loop mulus)
        int L = n(4.0), M = n(0.4);
        float[] raw = lp(noise(L + M), 0.10f); float[] cr = new float[L];
        for (int i = 0; i < L + M; i++) { double t = i / (double) SR;
            raw[i] = (float) (raw[i] * 3.0 * (0.65 + 0.35 * Math.sin(2 * Math.PI * 0.5 * t))); }
        for (int i = 0; i < L; i++) {
            if (i < M) { float w = i / (float) M; cr[i] = raw[i] * w + raw[L + i] * (1 - w); } else cr[i] = raw[i];
        }
        sfxMap.put("crowd", pcm(cr, 1.0f));
    }

    private AudioTrack makeTrack(short[] d, float pan, float vol, boolean loop) {
        int len = d.length;
        short[] st = new short[len * 2];
        float l = vol * (pan > 0 ? 1 - pan : 1f), r = vol * (pan < 0 ? 1 + pan : 1f);
        for (int i = 0; i < len; i++) { st[2 * i] = (short) (d[i] * l); st[2 * i + 1] = (short) (d[i] * r); }
        AudioTrack t = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                .setAudioFormat(new AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(SR)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
                .setBufferSizeInBytes(st.length * 2)
                .setTransferMode(AudioTrack.MODE_STATIC).build();
        t.write(st, 0, st.length);
        if (loop) t.setLoopPoints(0, len, -1);
        return t;
    }

    private void sfx(final String name, final float pan, long delay, final float vol) {
        if (delay <= 0) playNow(name, pan, vol);
        else h.postDelayed(() -> { if (matchOn || name.equals("full")) playNow(name, pan, vol); }, delay);
    }

    private void sfx(String name, float pan, long delay) { sfx(name, pan, delay, 1f); }

    private void playNow(String name, float pan, float vol) {
        final short[] d = sfxMap.get(name);
        if (d == null) return;
        try {
            final AudioTrack t = makeTrack(d, pan, vol, false);
            t.play();
            h.postDelayed(() -> { try { t.release(); } catch (Exception ignored) { } }, d.length * 1000L / SR + 400);
        } catch (Exception ignored) { }
    }

    private void startCrowd() {
        stopCrowd();
        try {
            crowdTrack = makeTrack(sfxMap.get("crowd"), 0f, 1f, true);
            crowdTrack.setVolume(crowdBase);
            crowdTrack.play();
        } catch (Exception ignored) { }
    }

    private void crowdBoost(float level, long ms) {
        if (crowdTrack == null) return;
        try { crowdTrack.setVolume(level); } catch (Exception ignored) { }
        h.postDelayed(() -> { try { if (crowdTrack != null) crowdTrack.setVolume(crowdBase); } catch (Exception ignored) { } }, ms);
    }

    private void stopCrowd() {
        if (crowdTrack != null) {
            try { crowdTrack.stop(); crowdTrack.release(); } catch (Exception ignored) { }
            crowdTrack = null;
        }
    }
}
