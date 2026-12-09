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
    private final Set<AudioTrack> activeSfxTracks = Collections.synchronizedSet(new HashSet<>());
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
        stopAllSfx();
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
                tts = new TextToSpeech(this, this::onTtsInit);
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
                matchOn = false; stopCrowd(); stopAllSfx(); showHub();
                say("Anda keluar dari pertandingan. Hasil tidak dihitung.", true, false, null);
            } else { exitConfirmTime = n; speakAside("Pilih keluar sekali lagi dalam lima detik untuk keluar."); }
        });

        startCrowd();
        sfx("whistle", 0f, 0, 0.65f);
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
            sfx("whistle", pan, 250, 0.85f);
            return pre + p.name + " dari " + T.name + " terjebak offside. Peluit wasit dibunyikan, serangan dibatalkan.";
        }

        double pc = clamp(0.34 + (st[0] - sd[2]) / 150.0 + (tactic - 1) * 0.05, 0.12, 0.7);
        Player a = pick(T, new double[]{0.3, 2, 3, 1}), b = pick(T, new double[]{0, 1, 3, 2});
        for (int k = 0; k < 3 && b == a; k++) b = pick(T, new double[]{0, 1, 3, 2});
        Player d = pick(D, new double[]{0, 3, 2, 1});

        if (rnd.nextDouble() >= pc) {
            int v = rnd.nextInt(3);
            if (v == 0) {
                sfx("pass", pan * 0.5f, 0, 0.9f); sfx("tackle", pan, 420, 1f);
                return pre + a.name + " mengoper bola ke " + b.name + ", tapi umpan dipotong " + d.name + " dari " + D.name + ".";
            } else if (v == 1) {
                sfx("bounce", pan * 0.5f, 0, 0.95f); sfx("tackle", pan, 480, 1f);
                return pre + a.name + " menggiring bola, namun dihadang tekel bersih " + d.name + ".";
            } else {
                sfx("pass", pan * 0.6f, 0, 0.9f); sfx("bounce", pan * 0.3f, 380, 0.85f);
                return pre + "Serangan " + T.name + " kandas. Bola jatuh ke kaki " + d.name + ".";
            }
        }
        sfx("pass", pan * 0.4f, 0, 0.9f); sfx("pass", pan * 0.8f, 450, 0.95f);
        crowdBoost(0.28f, 2500);
        String s = pre + a.name + " mengoper ke " + b.name + ". " + pickOf(BUILD) + " ";
        return s + shot(T, D, pan);
    }

    private String shot(Team T, Team D, float pan) {
        Player sh = pick(T, new double[]{0, 0.3, 1.5, 3});
        Player gk = keeper(D);
        int gkr = gk != null ? gk.rating : 20;
        String st = pickOf(SHOT);
        sfx("kick", pan, 650, 1f);
        String s = sh.name + " melepaskan " + st + "! ";
        double onT = clamp(0.45 + (sh.rating - 60) / 150.0, 0.25, 0.75);
        if (rnd.nextDouble() > onT) {
            double q = rnd.nextDouble();
            sfx("groan", 0f, 1100, 0.65f);
            if (q < 0.25) { sfx("post", pan, 950, 1f); return s + "Membentur tiang gawang! Hampir saja!"; }
            if (q < 0.65) return s + "Bola melebar tipis di sisi gawang.";
            return s + "Bola melambung di atas mistar.";
        }
        double pg = clamp(0.32 + (sh.rating - gkr) / 160.0, 0.12, 0.65);
        if (rnd.nextDouble() < pg) {
            Player as = rnd.nextDouble() < 0.6 ? pickOther(T, sh) : null;
            return s + goal(T, sh, as, "mencetak gol lewat " + st, pan, 900);
        }
        sfx("save", pan, 1000, 1f);
        s += gkName(D) + " menepis bola dengan gemilang! ";
        if (rnd.nextDouble() < 0.35) {
            s += "Bola hasil tepisan menjadi tendangan sudut. ";
            sfx("whistle", pan, 2400, 0.55f);
            if (rnd.nextDouble() < 0.15) {
                Player hd = pick(T, new double[]{0, 2, 1, 2});
                return s + goal(T, hd, null, "menyundul bola hasil tendangan sudut masuk ke gawang", pan, 3100);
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
        sfx("goal", pan, delay + 150, 1f);
        if (u) { crowdBoost(0.6f, 5000); }
        else { sfx("groan", 0f, delay + 450, 0.85f); crowdBoost(0.3f, 3500); }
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

    // ====================================================== AUDIO: SINTESIS EFEK SUARA (REALISTIS)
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

    private float[] hp(float[] x, float a) {
        float y = 0, prevX = 0;
        for (int i = 0; i < x.length; i++) {
            y = a * (y + x[i] - prevX);
            prevX = x[i];
            x[i] = y;
        }
        return x;
    }

    /** Bandpass sederhana lewat kombinasi lowpass + highpass. */
    private float[] bp(float[] x, float lpAlpha, float hpAlpha) {
        float[] copy = Arrays.copyOf(x, x.length);
        lp(copy, lpAlpha);
        return hp(copy, hpAlpha);
    }

    private float[] sil(double sec) { return new float[n(sec)]; }

    private float[] cat(float[]... parts) {
        int tot = 0; for (float[] p : parts) tot += p.length;
        float[] o = new float[tot]; int k = 0;
        for (float[] p : parts) { System.arraycopy(p, 0, o, k, p.length); k += p.length; }
        return o;
    }

    private float[] mixAdd(float[] base, float[] add, int offset, float gain) {
        for (int i = 0; i < add.length && offset + i < base.length; i++) {
            if (offset + i >= 0) base[offset + i] += add[i] * gain;
        }
        return base;
    }

    private short[] pcm(float[] x, float gain) {
        short[] s = new short[x.length];
        for (int i = 0; i < x.length; i++) {
            float v = Math.max(-1f, Math.min(1f, x[i] * gain));
            s[i] = (short) (v * 32767);
        }
        return s;
    }

    /** Peluit wasit realistis: getaran pea (35 Hz), harmonik ganda, dan aliran udara. */
    private float[] whistleF(double dur) {
        int N = n(dur);
        float[] x = new float[N];
        float[] air = bp(noise(N), 0.45f, 0.78f);
        double ph1 = 0, ph2 = 0;
        for (int i = 0; i < N; i++) {
            double t = i / (double) SR;
            double pea = 1.0 + 0.035 * Math.sin(2 * Math.PI * 35.5 * t + 0.4 * Math.sin(2 * Math.PI * 4.2 * t));
            double f1 = 2780 * pea;
            double f2 = 4190 * pea;
            ph1 += 2 * Math.PI * f1 / SR;
            ph2 += 2 * Math.PI * f2 / SR;
            double atk = Math.min(1.0, t / 0.015);
            double rel = Math.min(1.0, (dur - t) / 0.055);
            double env = Math.max(0.0, atk * rel);
            double tone = 0.62 * Math.sin(ph1) + 0.16 * Math.sin(ph2) + 0.08 * Math.sin(2 * ph1);
            x[i] = (float) ((tone + 0.14 * air[i]) * env);
        }
        return x;
    }

    /** Tendangan bola: dentuman sub-bass, sentakan kulit bola, dan desis udara. */
    private float[] kickF(double dur, double startFreq, double endFreq, double snapGain) {
        int N = n(dur);
        float[] x = new float[N];
        float[] whoosh = bp(noise(N), 0.35f, 0.75f);
        double ph = 0;
        for (int i = 0; i < N; i++) {
            double t = i / (double) SR;
            double f = endFreq + (startFreq - endFreq) * Math.exp(-t * 28.0);
            ph += 2 * Math.PI * f / SR;
            double body = Math.sin(ph) * Math.exp(-t * 17.0);
            double snap = Math.sin(2 * Math.PI * (950 + 400 * Math.exp(-t * 90)) * t) * Math.exp(-t * 85.0) * snapGain;
            double airEnv = Math.sin(Math.min(Math.PI, t / (dur * 0.65) * Math.PI)) * Math.exp(-t * 12.0) * 0.45;
            x[i] = (float) (0.85 * body + snap + whoosh[i] * airEnv);
        }
        return x;
    }

    /** Suara bola memantul di rumput/lapangan: beberapa pantulan makin pelan & cepat. */
    private float[] ballBounceF() {
        int N = n(0.48);
        float[] out = new float[N];
        float[] turf = bp(noise(N), 0.25f, 0.65f);
        double[] times = {0.0, 0.15, 0.27, 0.36, 0.42};
        double[] amps = {0.95, 0.58, 0.34, 0.19, 0.10};
        double[] baseF = {145.0, 175.0, 210.0, 250.0, 290.0};

        for (int b = 0; b < times.length; b++) {
            int startIdx = n(times[b]);
            int win = n(0.11);
            double ph = 0;
            for (int i = 0; i < win && startIdx + i < N; i++) {
                double t = i / (double) SR;
                double freq = baseF[b] + 65.0 * Math.exp(-t * 55.0);
                ph += 2 * Math.PI * freq / SR;
                double thud = Math.sin(ph) * Math.exp(-t * 42.0);
                double grass = turf[startIdx + i] * Math.exp(-t * 55.0) * 0.35;
                out[startIdx + i] += (float) ((thud + grass) * amps[b]);
            }
        }
        return out;
    }

    /** Suara jatuh / tekel ke lapangan: benturan badan + gesekan rumput/tanah. */
    private float[] fallF(double dur, double impactGain, double slideGain) {
        int N = n(dur);
        float[] out = new float[N];
        float[] rawNoise = noise(N);
        float[] grassSlide = bp(rawNoise, 0.22f, 0.72f);
        float[] lowBody = lp(Arrays.copyOf(rawNoise, N), 0.08f);
        double ph = 0;

        for (int i = 0; i < N; i++) {
            double t = i / (double) SR;
            double f = 52.0 + 68.0 * Math.exp(-t * 24.0);
            ph += 2 * Math.PI * f / SR;
            double thump = Math.sin(ph) * Math.exp(-t * 14.0) * impactGain;
            double body = lowBody[i] * Math.exp(-t * 10.0) * 1.4 * impactGain;

            double slideEnv = 0.0;
            if (t > 0.03) {
                double st = t - 0.03;
                slideEnv = Math.min(1.0, st / 0.04) * Math.exp(-st * 7.5) * slideGain;
            }
            out[i] = (float) (thump + body + grassSlide[i] * slideEnv * 2.2);
        }
        return out;
    }

    /** Desiran jaring gawang saat bola bersarang. */
    private float[] netRippleF(double dur) {
        int N = n(dur);
        float[] out = new float[N];
        float[] meshNoise = bp(noise(N), 0.32f, 0.80f);
        for (int i = 0; i < N; i++) {
            double t = i / (double) SR;
            double flutter = 0.55 + 0.45 * Math.sin(2 * Math.PI * 22.0 * t + 1.5 * Math.sin(2 * Math.PI * 6.5 * t));
            double env = Math.min(1.0, t / 0.025) * Math.exp(-t * 3.8);
            double cordTone = 0.14 * Math.sin(2 * Math.PI * (240 + 45 * Math.sin(2 * Math.PI * 11 * t)) * t) * Math.exp(-t * 7.0);
            out[i] = (float) ((meshNoise[i] * 1.8 * flutter + cordTone) * env);
        }
        return out;
    }

    /** Sorak penonton stadion yang hidup (suara ramai berlapis & dinamika gelombang). */
    private float[] crowdRoarF(double dur, boolean goalCheer) {
        int N = n(dur);
        float[] out = new float[N];
        float[] baseNoise = noise(N);

        float[] lowRoar = lp(Arrays.copyOf(baseNoise, N), goalCheer ? 0.09f : 0.06f);
        float[] midCrowd = bp(baseNoise, goalCheer ? 0.20f : 0.14f, 0.88f);
        float[] highChatter = bp(noise(N), 0.34f, 0.94f);

        for (int i = 0; i < N; i++) {
            double t = i / (double) SR;
            double waveSlow = 0.72 + 0.28 * Math.sin(2 * Math.PI * 0.45 * t + 0.6 * Math.sin(2 * Math.PI * 0.13 * t));
            double waveFast = 0.80 + 0.20 * Math.sin(2 * Math.PI * (goalCheer ? 5.2 : 2.1) * t);

            double env;
            if (goalCheer) {
                double atk = Math.min(1.0, t / 0.22);
                double rel = t < 1.8 ? 1.0 : Math.exp(-(t - 1.8) * 0.75);
                env = atk * rel;
            } else {
                env = 1.0;
            }

            double chant = 0.0;
            if (goalCheer) {
                chant = 0.07 * Math.sin(2 * Math.PI * (310 + 35 * Math.sin(2 * Math.PI * 3.8 * t)) * t)
                      + 0.05 * Math.sin(2 * Math.PI * (495 + 50 * Math.sin(2 * Math.PI * 4.5 * t)) * t);
            }

            double sample = (lowRoar[i] * 2.6 + midCrowd[i] * 2.1 + highChatter[i] * 1.1 + chant) * waveSlow * waveFast * env;
            out[i] = (float) sample;
        }
        return out;
    }

    private void initSounds() {
        sfxMap.clear();

        // Peluit wasit
        sfxMap.put("kickoff", pcm(whistleF(0.85), 0.85f));
        sfxMap.put("whistle", pcm(whistleF(0.45), 0.85f));
        sfxMap.put("half", pcm(cat(whistleF(0.48), sil(0.14), whistleF(0.52)), 0.85f));
        sfxMap.put("full", pcm(cat(whistleF(0.45), sil(0.14), whistleF(0.45), sil(0.14), whistleF(0.95)), 0.85f));

        // Tendangan, operan, pantulan bola, jatuh/tekel
        sfxMap.put("kick", pcm(kickF(0.32, 165.0, 48.0, 0.75), 0.95f));
        sfxMap.put("pass", pcm(kickF(0.20, 195.0, 72.0, 0.55), 0.80f));
        sfxMap.put("bounce", pcm(ballBounceF(), 0.88f));
        sfxMap.put("tackle", pcm(fallF(0.45, 0.95, 0.85), 0.95f));

        // Gol (tendangan + desiran jaring + sorak penonton)
        int goalLen = n(4.6);
        float[] goalMix = new float[goalLen];
        mixAdd(goalMix, kickF(0.28, 150.0, 45.0, 0.7), 0, 0.85f);
        mixAdd(goalMix, netRippleF(1.25), n(0.10), 0.95f);
        mixAdd(goalMix, crowdRoarF(4.4, true), n(0.15), 0.95f);
        sfxMap.put("goal", pcm(goalMix, 1.0f));

        sfxMap.put("net", pcm(netRippleF(0.95), 0.92f));

        // Tiang gawang & tepisan kiper
        int postN = n(1.05);
        float[] ps = new float[postN];
        for (int i = 0; i < postN; i++) {
            double t = i / (double) SR;
            double clang = 0.55 * Math.sin(2 * Math.PI * 785 * t)
                         + 0.32 * Math.sin(2 * Math.PI * 1580 * t)
                         + 0.18 * Math.sin(2 * Math.PI * 2410 * t);
            ps[i] = (float) (clang * Math.exp(-t * 5.8));
        }
        sfxMap.put("post", pcm(ps, 0.92f));
        sfxMap.put("save", pcm(fallF(0.36, 0.80, 0.65), 0.90f));

        // Kartu & drum penalti
        float[] beep = new float[n(0.15)];
        for (int i = 0; i < beep.length; i++) {
            double t = i / (double) SR;
            beep[i] = (float) (Math.sin(2 * Math.PI * 1240 * t) * Math.min(1, Math.min(t / 0.01, (0.15 - t) / 0.02)));
        }
        sfxMap.put("card", pcm(cat(beep, sil(0.08), beep), 0.65f));

        int drN = n(1.6);
        float[] dr = new float[drN];
        for (int k = 0; k < 4; k++) {
            int off = n(0.4 * k);
            for (int i = 0; off + i < drN && i < n(0.35); i++) {
                double t = i / (double) SR;
                dr[off + i] += (float) (Math.sin(2 * Math.PI * 64 * t) * Math.exp(-t * 8.5));
            }
        }
        sfxMap.put("drum", pcm(dr, 0.90f));

        // Sorak gol, reaksi kecewa, dan suasana penonton (loop mulus)
        sfxMap.put("cheer", pcm(crowdRoarF(4.5, true), 1.0f));

        int grN = n(1.35);
        float[] grRaw = bp(noise(grN), 0.14f, 0.72f);
        float[] gr = new float[grN];
        double phGr = 0;
        for (int i = 0; i < grN; i++) {
            double t = i / (double) SR;
            phGr += 2 * Math.PI * (245 - 85 * (t / 1.35)) / SR;
            double env = Math.min(1.0, t / 0.18) * Math.exp(-t * 1.35);
            gr[i] = (float) ((grRaw[i] * 2.6 + 0.22 * Math.sin(phGr)) * env);
        }
        sfxMap.put("groan", pcm(gr, 0.90f));

        int L = n(5.0), M = n(0.5);
        float[] fullCrowd = crowdRoarF(L + M, false);
        float[] cr = new float[L];
        for (int i = 0; i < L; i++) {
            if (i < M) {
                float w = i / (float) M;
                cr[i] = fullCrowd[i] * w + fullCrowd[L + i] * (1f - w);
            } else {
                cr[i] = fullCrowd[i];
            }
        }
        sfxMap.put("crowd", pcm(cr, 1.0f));
    }

    private AudioTrack makeTrack(short[] d, float pan, float vol, boolean loop) {
        int len = d.length;
        short[] st = new short[len * 2];
        float l = vol * (pan > 0 ? 1 - pan : 1f), r = vol * (pan < 0 ? 1 + pan : 1f);
        for (int i = 0; i < len; i++) {
            st[2 * i] = (short) Math.max(-32768, Math.min(32767, d[i] * l));
            st[2 * i + 1] = (short) Math.max(-32768, Math.min(32767, d[i] * r));
        }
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
            activeSfxTracks.add(t);
            t.play();
            h.postDelayed(() -> {
                activeSfxTracks.remove(t);
                try { t.stop(); } catch (Exception ignored) { }
                try { t.release(); } catch (Exception ignored) { }
            }, d.length * 1000L / SR + 400);
        } catch (Exception ignored) { }
    }

    private void stopAllSfx() {
        synchronized (activeSfxTracks) {
            for (AudioTrack t : new ArrayList<>(activeSfxTracks)) {
                try { t.stop(); } catch (Exception ignored) { }
                try { t.release(); } catch (Exception ignored) { }
            }
            activeSfxTracks.clear();
        }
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
