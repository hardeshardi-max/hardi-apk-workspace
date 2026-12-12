package com.gameangkotsimulator;

```java
package com.nusantara.angkotsimulator;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.os.Build;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.media.MediaPlayer;
import android.media.SoundPool;
import android.media.ToneGenerator;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Angkot Simulator Nusantara - Single-file MainActivity.java (Tanpa Layout XML)
 *
 * Pembaruan Efisiensi Bensin & Fitur Lengkap:
 * 1. Konsumsi bensin irit & realistis (presisi desimal 0.0 - 100.0%):
 *    - Gas Maju hanya memakai 0.25%, Mundur 0.15%, Trip Mengemudi 1.2%,
 *      dan Narik Cepat 1.5% sehingga tahan 55-65+ kali tarikan sebelum peringatan bensin.
 * 2. Simulasi Mengemudi Interaktif: Gas (Maju), Rem, Mundur (R), Belok Kiri, Belok Kanan,
 *    dan Perpindahan Gigi Otomatis (P, R, N, D1, D2, D3) sesuai kecepatan.
 * 3. Sistem Bahaya Lalu Lintas & Tabrakan: jika ada angkot lain di sebelah kiri, wajib
 *    belok kanan (dan sebaliknya); jika terlambat menghindar maka terjadi tabrakan.
 * 4. Pemandu & Narator TTS Lengkap: ganti Mesin TTS (Google TTS, Vocalizer, dll)
 *    sekaligus memilih Voice/Suara spesifik yang terpasang di ponsel (tts.getVoices()).
 * 5. Pemutar Sound Full (res/raw + Fallback Sintetis) via SoundPool & MediaPlayer.
 * 6. Save/Load State otomatis (SharedPreferences + JSON) termasuk checkpoint audio.
 */
@SuppressLint({"NewApi", "DiscouragedApi", "SetTextI18n"})
public class MainActivity extends Activity {

    private static final String PREFS_NAME = "AngkotSimulatorNusantaraPrefs";
    private static final String KEY_STATE_JSON = "game_state_json";

    // Nama-nama file di res/raw/ (huruf kecil & underscore saja)
    private static final String SFX_STARTER = "suara_mesin_starter";
    private static final String SFX_KLAKSON = "suara_klakson";
    private static final String SFX_REM = "suara_rem";
    private static final String SFX_PENUMPANG_NAIK = "suara_penumpang_naik";
    private static final String SFX_KIRI_BANG = "suara_kiri_bang";
    private static final String SFX_KOIN = "suara_koin_ongkos";
    private static final String SFX_ISI_BENSIN = "suara_isi_bensin";
    private static final String SFX_SERVIS = "suara_servis_bengkel";
    private static final String SFX_MOGOK = "suara_mogok_peringatan";
    private static final String SFX_NAIK_LEVEL = "suara_naik_level";
    private static final String SFX_BUKA_TRAYEK = "suara_buka_trayek";
    private static final String SFX_SETORAN_JURAGAN = "suara_setoran_juragan";

    private static final String BGM_MESIN_JALAN = "suara_mesin_jalan";
    private static final String BGM_SUASANA_JALAN = "suara_suasana_jalan";
    private static final String BGM_RADIO = "suara_musik_radio";

    private static final String[] ALL_SFX_KEYS = {
            SFX_STARTER, SFX_KLAKSON, SFX_REM, SFX_PENUMPANG_NAIK,
            SFX_KIRI_BANG, SFX_KOIN, SFX_ISI_BENSIN, SFX_SERVIS,
            SFX_MOGOK, SFX_NAIK_LEVEL, SFX_BUKA_TRAYEK, SFX_SETORAN_JURAGAN
    };

    private static final String[] ALL_BGM_KEYS = {
            BGM_MESIN_JALAN, BGM_SUASANA_JALAN, BGM_RADIO
    };

    // Level & Profesi
    private static final String[] CAREER_TITLES = {
            "Pengemudi Angkot Pemula",
            "Sopir Angkot Senior",
            "Mandor Trayek Kota",
            "Bos Angkot Daerah",
            "Juragan Angkot Provinsi",
            "Juragan Angkot Nusantara"
    };
    private static final long[] CAREER_XP_THRESHOLDS = {0, 150, 400, 900, 1800, 3500};
    private static final int JURAGAN_UNLOCK_LEVEL = 3;

    // Status Bahaya Lalu Lintas
    private static final int HAZARD_NONE = 0;
    private static final int HAZARD_ANGKOT_LEFT = 1;
    private static final int HAZARD_ANGKOT_RIGHT = 2;

    private static class RouteInfo {
        String id;
        String name;
        String region;
        long unlockCost;
        long baseFare;
        int minLevel;

        RouteInfo(String id, String name, String region, long unlockCost, long baseFare, int minLevel) {
            this.id = id;
            this.name = name;
            this.region = region;
            this.unlockCost = unlockCost;
            this.baseFare = baseFare;
            this.minLevel = minLevel;
        }
    }

    private static class FleetUnit {
        String unitName;
        String driverName;
        String routeId;
        int condition;

        FleetUnit(String unitName, String driverName, String routeId, int condition) {
            this.unitName = unitName;
            this.driverName = driverName;
            this.routeId = routeId;
            this.condition = condition;
        }

        JSONObject toJson() throws JSONException {
            JSONObject obj = new JSONObject();
            obj.put("unitName", unitName);
            obj.put("driverName", driverName);
            obj.put("routeId", routeId);
            obj.put("condition", condition);
            return obj;
        }

        static FleetUnit fromJson(JSONObject obj) {
            return new FleetUnit(
                    obj.optString("unitName", "Angkot Nusantara"),
                    obj.optString("driverName", "Belum ada sopir"),
                    obj.optString("routeId", "tangerang_cikokol"),
                    obj.optInt("condition", 100)
            );
        }
    }

    private final List<RouteInfo> allRoutes = new ArrayList<>();
    private final List<String> unlockedRouteIds = new ArrayList<>();
    private final List<FleetUnit> fleetUnits = new ArrayList<>();

    // Game State
    private long money = 50000;
    private long xp = 0;
    private int levelIndex = 0;
    private double fuel = 100.0; // Presisi desimal agar konsumsi bensin irit & akurat
    private int engineHealth = 100;
    private int tireHealth = 100;
    private int brakeHealth = 100;
    private int oilHealth = 100;
    private int electricalHealth = 100;
    private int totalTrips = 0;
    private int passengersInCar = 0;
    private String currentRouteId = "tangerang_cikokol";

    // State Mengemudi, Gigi Otomatis & Bahaya Jalan
    private int currentSpeedKmh = 0;
    private boolean isReversing = false;
    private String currentGear = "P";
    private int activeHazard = HAZARD_NONE;
    private int hazardCountdownSec = 0;
    private int distanceProgress = 0;

    // Audio & TTS State
    private String selectedTtsEngine = "";
    private String selectedTtsVoiceName = "";
    private boolean ttsEnabled = true;
    private boolean sfxEnabled = true;
    private boolean bgmEnabled = true;
    private boolean introAudioPlayed = false;
    private int lastNarratedCheckpoint = 0;
    private String lastAudioMessage = "Selamat datang di Angkot Simulator Nusantara.";

    // Pemutar Sound Full
    private SoundPool soundPool;
    private final Map<String, Integer> loadedSfxIds = new HashMap<>();
    private final Map<String, MediaPlayer> bgmPlayers = new HashMap<>();
    private TextToSpeech tts;
    private boolean ttsReady = false;
    private ToneGenerator toneGenerator;

    private Handler mainHandler;
    private Runnable passiveIncomeRunnable;
    private Runnable drivingTickRunnable;
    private final Random random = new Random();

    // UI Components
    private TextView tvTitle, tvCareer, tvMoney, tvFuel, tvCondition, tvRoute, tvLog,
            tvTtsStatus, tvFleetSummary, tvRawSoundStatus, tvDrivingHud, tvHazardAlert;
    private ProgressBar pbXp, pbFuel, pbCondition, pbTripProgress;
    private Button btnGasMaju, btnRem, btnMundur, btnBelokKiri, btnBelokKanan,
            btnNarik, btnKlakson, btnBensin, btnServis, btnTrayek, btnJuragan,
            btnPilihMesinTts, btnPilihSuaraVoice, btnToggleAudio, btnCekRaw;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        mainHandler = new Handler(Looper.getMainLooper());
        initRoutesCatalog();
        loadGameState();
        initToneGenerator();
        initFullSoundSystem();
        buildProgrammaticUI();
        initTextToSpeech(selectedTtsEngine);
        refreshUI();
        startPassiveIncomeLoop();
        startDrivingSimulationLoop();

        if (!introAudioPlayed) {
            mainHandler.postDelayed(() -> {
                playSfxOrFallback(SFX_STARTER, () -> playToneAsync(110, 260, 220));
                speakGameEvent("Halo sopir! Selamat datang di Angkot Simulator Nusantara. "
                        + "Gunakan tombol Gas Maju, Mundur, Rem, serta Belok Kiri dan Kanan untuk menghindari angkot lain. "
                        + "Gigi otomatis akan berpindah sendiri!", true);
                introAudioPlayed = true;
                lastNarratedCheckpoint = 1;
                saveGameState();
            }, 900);
        } else {
            appendLog("Melanjutkan permainan tersimpan (Checkpoint Audio #" + lastNarratedCheckpoint + ").");
        }
    }

    private void initRoutesCatalog() {
        allRoutes.clear();
        allRoutes.add(new RouteInfo("tangerang_cikokol", "Cikokol - Pasar Anyar", "Tangerang, Banten", 0, 7000, 0));
        allRoutes.add(new RouteInfo("jakarta_senayan", "Blok M - Tanah Abang", "DKI Jakarta", 120000, 12000, 1));
        allRoutes.add(new RouteInfo("bandung_caheum", "Cicaheum - Ledeng", "Bandung, Jawa Barat", 280000, 18000, 2));
        allRoutes.add(new RouteInfo("semarang_simpang", "Simpang Lima - Johar", "Semarang, Jawa Tengah", 550000, 26000, 3));
        allRoutes.add(new RouteInfo("surabaya_joyoboyo", "Joyoboyo - Tanjung Perak", "Surabaya, Jawa Timur", 950000, 38000, 3));
        allRoutes.add(new RouteInfo("medan_amplas", "Amplas - Pusat Pasar", "Medan, Sumatera Utara", 1600000, 52000, 4));
        allRoutes.add(new RouteInfo("makassar_karebosi", "Karebosi - Panakkukang", "Makassar, Sulawesi Selatan", 2500000, 70000, 4));
        allRoutes.add(new RouteInfo("denpasar_kuta", "Denpasar - Kuta", "Bali, Nusa Tenggara", 4000000, 95000, 5));
        allRoutes.add(new RouteInfo("nusantara_ikn", "Lintas IKN - Balikpapan", "Kalimantan Timur (Nusantara)", 7500000, 150000, 5));

        if (unlockedRouteIds.isEmpty()) {
            unlockedRouteIds.add("tangerang_cikokol");
        }
    }

    private void initToneGenerator() {
        try {
            toneGenerator = new ToneGenerator(AudioManager.STREAM_MUSIC, 80);
        } catch (Exception e) {
            toneGenerator = null;
        }
    }

    // ==================== PEMUTAR SOUND FULL (RES/RAW + FALLBACK) ====================

    private void initFullSoundSystem() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            AudioAttributes attrs = new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build();

            soundPool = new SoundPool.Builder()
                    .setMaxStreams(8)
                    .setAudioAttributes(attrs)
                    .build();
        } else {
            soundPool = new SoundPool(8, AudioManager.STREAM_MUSIC, 0);
        }

        loadedSfxIds.clear();
        for (String key : ALL_SFX_KEYS) {
            int resId = getRawResId(key);
            if (resId != 0) {
                int soundId = soundPool.load(this, resId, 1);
                loadedSfxIds.put(key, soundId);
            }
        }

        initBackgroundLoopPlayers();
    }

    private void initBackgroundLoopPlayers() {
        releaseBackgroundPlayers();
        for (String bgmKey : ALL_BGM_KEYS) {
            int resId = getRawResId(bgmKey);
            if (resId != 0) {
                try {
                    MediaPlayer mp = MediaPlayer.create(this, resId);
                    if (mp != null) {
                        mp.setLooping(true);
                        float vol = bgmKey.equals(BGM_RADIO) ? 0.25f : 0.35f;
                        mp.setVolume(vol, vol);
                        bgmPlayers.put(bgmKey, mp);
                        if (bgmEnabled) {
                            mp.start();
                        }
                    }
                } catch (Exception ignored) {
                }
            }
        }
    }

    private int getRawResId(String rawName) {
        return getResources().getIdentifier(rawName, "raw", getPackageName());
    }

    private boolean playSfxOrFallback(String sfxKey, Runnable fallbackAction) {
        if (!sfxEnabled) return false;
        Integer soundId = loadedSfxIds.get(sfxKey);
        if (soundId != null && soundPool != null) {
            soundPool.play(soundId, 1.0f, 1.0f, 1, 0, 1.0f);
            return true;
        }
        if (fallbackAction != null) {
            fallbackAction.run();
        }
        return false;
    }

    private void pauseBackgroundLoops() {
        for (MediaPlayer mp : bgmPlayers.values()) {
            try {
                if (mp != null && mp.isPlaying()) mp.pause();
            } catch (Exception ignored) {
            }
        }
    }

    private void resumeBackgroundLoops() {
        if (!bgmEnabled) return;
        for (MediaPlayer mp : bgmPlayers.values()) {
            try {
                if (mp != null && !mp.isPlaying()) mp.start();
            } catch (Exception ignored) {
            }
        }
    }

    private void releaseBackgroundPlayers() {
        for (MediaPlayer mp : bgmPlayers.values()) {
            try {
                if (mp != null) {
                    if (mp.isPlaying()) mp.stop();
                    mp.release();
                }
            } catch (Exception ignored) {
            }
        }
        bgmPlayers.clear();
    }

    private void showRawAudioDiagnosticDialog() {
        StringBuilder sb = new StringBuilder();
        sb.append("Status file di folder res/raw/:\n\n");
        sb.append("--- EFEK SUARA (SoundPool) ---\n");
        for (String key : ALL_SFX_KEYS) {
            boolean found = loadedSfxIds.containsKey(key);
            sb.append(found ? "[ADA] " : "[KOSONG -> Sintetis] ").append(key).append("\n");
        }
        sb.append("\n--- AUDIO LATAR (MediaPlayer Loop) ---\n");
        for (String key : ALL_BGM_KEYS) {
            boolean found = bgmPlayers.containsKey(key);
            sb.append(found ? "[ADA & AKTIF] " : "[KOSONG] ").append(key).append("\n");
        }

        new AlertDialog.Builder(this)
                .setTitle("Status Sound Mandiri (res/raw)")
                .setMessage(sb.toString())
                .setPositiveButton("Tutup", null)
                .show();
    }

    // ==================== UI PROGRAMATIK TANPA XML ====================

    private void buildProgrammaticUI() {
        ScrollView scrollView = new ScrollView(this);
        scrollView.setBackgroundColor(Color.parseColor("#0F172A"));
        scrollView.setFillViewport(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        root.setPadding(pad, pad, pad, pad);

        // Header Card
        LinearLayout headerCard = createCardLayout("#1E293B", "#38BDF8");
        tvTitle = createTextView("ANGKOT SIMULATOR NUSANTARA", 20, Color.parseColor("#38BDF8"), true);
        tvCareer = createTextView("Profesi: " + CAREER_TITLES[levelIndex], 15, Color.parseColor("#F8FAFC"), true);
        tvMoney = createTextView("Uang: Rp 0", 18, Color.parseColor("#4ADE80"), true);
        pbXp = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        pbXp.setMax(100);

        headerCard.addView(tvTitle);
        headerCard.addView(tvCareer);
        headerCard.addView(tvMoney);
        headerCard.addView(pbXp);
        root.addView(headerCard);

        // Panel Kokpit Mengemudi
        LinearLayout cockpitCard = createCardLayout("#172554", "#60A5FA");
        tvDrivingHud = createTextView("Gigi: P | Kecepatan: 0 km/j | Jarak Trip: 0%", 15, Color.parseColor("#FDE047"), true);
        pbTripProgress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        pbTripProgress.setMax(100);
        tvHazardAlert = createTextView("Jalan Aman. Tekan GAS (MAJU) untuk melaju!", 14, Color.parseColor("#86EFAC"), true);

        cockpitCard.addView(tvDrivingHud);
        cockpitCard.addView(pbTripProgress);
        cockpitCard.addView(tvHazardAlert);

        LinearLayout steerRow = createRowLayout();
        btnBelokKiri = createStyledButton("BELOK KIRI (<-)", "#0284C7", Color.WHITE);
        btnBelokKanan = createStyledButton("BELOK KANAN (->)", "#0284C7", Color.WHITE);
        steerRow.addView(btnBelokKiri, createWeightParams(1f, dp(6)));
        steerRow.addView(btnBelokKanan, createWeightParams(1f, 0));
        cockpitCard.addView(steerRow);

        LinearLayout pedalRow = createRowLayout();
        btnGasMaju = createStyledButton("GAS (MAJU)", "#16A34A", Color.WHITE);
        btnRem = createStyledButton("REM", "#DC2626", Color.WHITE);
        btnMundur = createStyledButton("MUNDUR (R)", "#D97706", Color.WHITE);
        pedalRow.addView(btnGasMaju, createWeightParams(1.2f, dp(5)));
        pedalRow.addView(btnRem, createWeightParams(0.9f, dp(5)));
        pedalRow.addView(btnMundur, createWeightParams(1.1f, 0));
        cockpitCard.addView(pedalRow);

        root.addView(cockpitCard);

        // Status Kendaraan Card
        LinearLayout statusCard = createCardLayout("#1E293B", "#334155");
        tvRoute = createTextView("Trayek Aktif: -", 14, Color.parseColor("#E2E8F0"), true);
        tvFuel = createTextView("Bensin: 100%", 13, Color.parseColor("#FACC15"), false);
        pbFuel = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        pbFuel.setMax(100);

        tvCondition = createTextView("Kondisi Angkot & Suku Cadang: 100%", 13, Color.parseColor("#38BDF8"), false);
        pbCondition = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        pbCondition.setMax(100);

        tvFleetSummary = createTextView("Armada Juragan: 0 Angkot", 13, Color.parseColor("#CBD5E1"), false);

        statusCard.addView(tvRoute);
        statusCard.addView(tvFuel);
        statusCard.addView(pbFuel);
        statusCard.addView(tvCondition);
        statusCard.addView(pbCondition);
        statusCard.addView(tvFleetSummary);
        root.addView(statusCard);

        // Tombol Narik Cepat & Klakson
        LinearLayout driveRow = createRowLayout();
        btnNarik = createStyledButton("ANGKUT / TURUNKAN PENUMPANG", "#15803D", Color.WHITE);
        btnKlakson = createStyledButton("KLAKSON (TIN!)", "#EAB308", Color.BLACK);
        driveRow.addView(btnNarik, createWeightParams(1.5f, dp(6)));
        driveRow.addView(btnKlakson, createWeightParams(1.0f, 0));
        root.addView(driveRow);

        // Tombol Bensin & Servis
        LinearLayout maintRow = createRowLayout();
        btnBensin = createStyledButton("ISI BENSIN", "#EA580C", Color.WHITE);
        btnServis = createStyledButton("SERVIS & SUKU CADANG", "#0284C7", Color.WHITE);
        maintRow.addView(btnBensin, createWeightParams(1f, dp(6)));
        maintRow.addView(btnServis, createWeightParams(1f, 0));
        root.addView(maintRow);

        // Tombol Trayek & Juragan
        LinearLayout empireRow = createRowLayout();
        btnTrayek = createStyledButton("TRAYEK NUSANTARA", "#7C3AED", Color.WHITE);
        btnJuragan = createStyledButton("KELOLA JURAGAN", "#DB2777", Color.WHITE);
        empireRow.addView(btnTrayek, createWeightParams(1f, dp(6)));
        empireRow.addView(btnJuragan, createWeightParams(1f, 0));
        root.addView(empireRow);

        // Audio & TTS Card
        LinearLayout audioCard = createCardLayout("#1E293B", "#475569");
        tvTtsStatus = createTextView("Mesin Suara: Memuat...", 13, Color.parseColor("#E2E8F0"), true);
        tvRawSoundStatus = createTextView("Sound res/raw: Memindai...", 12, Color.parseColor("#94A3B8"), false);

        LinearLayout ttsPickerRow = createRowLayout();
        btnPilihMesinTts = createStyledButton("PILIH MESIN (Google/Vocalizer)", "#334155", Color.WHITE);
        btnPilihSuaraVoice = createStyledButton("PILIH SUARA / VOICE HP", "#0F766E", Color.WHITE);
        ttsPickerRow.addView(btnPilihMesinTts, createWeightParams(1f, dp(6)));
        ttsPickerRow.addView(btnPilihSuaraVoice, createWeightParams(1f, 0));

        LinearLayout audioCtrlRow = createRowLayout();
        btnToggleAudio = createStyledButton("AUDIO: ON", "#0D9488", Color.WHITE);
        btnCekRaw = createStyledButton("CEK SOUND RES/RAW", "#1E40AF", Color.WHITE);
        audioCtrlRow.addView(btnToggleAudio, createWeightParams(1f, dp(6)));
        audioCtrlRow.addView(btnCekRaw, createWeightParams(1f, 0));

        audioCard.addView(tvTtsStatus);
        audioCard.addView(tvRawSoundStatus);
        audioCard.addView(ttsPickerRow);
        audioCard.addView(audioCtrlRow);
        root.addView(audioCard);

        // Log Aktivitas
        LinearLayout logCard = createCardLayout("#020617", "#334155");
        TextView logHeader = createTextView("CATATAN PERJALANAN & RADIO ANGKOT", 12, Color.parseColor("#94A3B8"), true);
        tvLog = createTextView(lastAudioMessage, 13, Color.parseColor("#E2E8F0"), false);
        logCard.addView(logHeader);
        logCard.addView(tvLog);
        root.addView(logCard);

        // Tombol Reset Data
        Button btnReset = createStyledButton("RESET PERMAINAN (HAPUS SAVE)", "#7F1D1D", Color.WHITE);
        LinearLayout.LayoutParams resetParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        resetParams.topMargin = dp(8);
        root.addView(btnReset, resetParams);

        scrollView.addView(root);
        setContentView(scrollView);

        // Listeners Kontrol Mengemudi
        btnGasMaju.setOnClickListener(v -> actionGasMaju());
        btnRem.setOnClickListener(v -> actionRem());
        btnMundur.setOnClickListener(v -> actionMundur());
        btnBelokKiri.setOnClickListener(v -> actionBelok(true));
        btnBelokKanan.setOnClickListener(v -> actionBelok(false));

        // Listeners Aksi Game & Audio
        btnNarik.setOnClickListener(v -> actionNarikPenumpang());
        btnKlakson.setOnClickListener(v -> actionKlakson());
        btnBensin.setOnClickListener(v -> showRefuelDialog());
        btnServis.setOnClickListener(v -> showServiceDialog());
        btnTrayek.setOnClickListener(v -> showRoutesDialog());
        btnJuragan.setOnClickListener(v -> showJuraganDialog());
        btnPilihMesinTts.setOnClickListener(v -> showTtsEnginePickerDialog());
        btnPilihSuaraVoice.setOnClickListener(v -> showTtsVoicePickerDialog());
        btnToggleAudio.setOnClickListener(v -> toggleAudioMode());
        btnCekRaw.setOnClickListener(v -> showRawAudioDiagnosticDialog());
        btnReset.setOnClickListener(v -> confirmResetGame());
    }

    // ==================== SIMULASI MENGEMUDI, GIGI OTOMATIS & TABRAKAN ====================

    private boolean canDrive() {
        if (fuel <= 0.05) {
            fuel = 0.0;
            playSfxOrFallback(SFX_MOGOK, this::playAlertBeep);
            String msg = "Bensin habis! Tidak bisa jalan. Segera isi bensin.";
            appendLog(msg);
            speakGameEvent(msg, false);
            return false;
        }
        if (getAverageCondition() < 20) {
            playSfxOrFallback(SFX_MOGOK, this::playAlertBeep);
            String msg = "Angkot mogok! Suku cadang rusak parah. Servis dulu di bengkel.";
            appendLog(msg);
            speakGameEvent(msg, false);
            return false;
        }
        return true;
    }

    private void consumeFuel(double amount) {
        fuel = Math.max(0.0, fuel - amount);
    }

    private void actionGasMaju() {
        if (!canDrive()) return;

        String prevGear = currentGear;
        isReversing = false;
        currentSpeedKmh = Math.min(80, currentSpeedKmh + 15);
        updateAutomaticGear();

        consumeFuel(0.25); // Irit: 0.25% per injakan gas
        playSfxOrFallback(SFX_STARTER, () -> playToneAsync(120 + currentSpeedKmh * 2, 160, 180 + currentSpeedKmh * 2));

        if (!prevGear.equals(currentGear)) {
            speakGameEvent("Maju, gigi otomatis masuk ke " + currentGear + ", kecepatan " + currentSpeedKmh + " kilometer per jam.", false);
        } else {
            appendLog("Gas maju! Kecepatan " + currentSpeedKmh + " km/j (" + currentGear + ").");
        }
        refreshUI();
    }

    private void actionRem() {
        if (currentSpeedKmh == 0) {
            currentGear = "P";
            speakGameEvent("Angkot sudah berhenti di posisi Parkir.", false);
            refreshUI();
            return;
        }

        currentSpeedKmh = Math.max(0, currentSpeedKmh - 25);
        if (currentSpeedKmh == 0) {
            isReversing = false;
        }
        updateAutomaticGear();
        brakeHealth = Math.max(0, brakeHealth - 1);
        playSfxOrFallback(SFX_REM, () -> playToneAsync(500, 180, 180));

        if (currentSpeedKmh == 0) {
            speakGameEvent("Rem ditekan penuh, angkot berhenti. Gigi di " + currentGear + ".", false);
        } else {
            appendLog("Mengerem! Kecepatan turun ke " + currentSpeedKmh + " km/j.");
        }
        refreshUI();
    }

    private void actionMundur() {
        if (!canDrive()) return;
        if (currentSpeedKmh > 10 && !isReversing) {
            speakGameEvent("Rem dulu sebelum masuk gigi mundur!", false);
            Toast.makeText(this, "Pelankan / rem dulu sebelum mundur!", Toast.LENGTH_SHORT).show();
            return;
        }

        isReversing = true;
        currentSpeedKmh = Math.min(20, Math.max(10, currentSpeedKmh + 10));
        updateAutomaticGear();
        consumeFuel(0.15); // Irit: 0.15% saat mundur
        playAlertBeep();
        speakGameEvent("Gigi mundur R aktif, mundur pelan-pelan perhatikan belakang.", false);
        appendLog("Angkot mundur pelan (" + currentSpeedKmh + " km/j, Gigi R).");
        refreshUI();
    }

    private void actionBelok(boolean turnLeft) {
        String arah = turnLeft ? "kiri" : "kanan";
        playToneAsync(turnLeft ? 620 : 740, 110, turnLeft ? 620 : 740);

        if (activeHazard == HAZARD_ANGKOT_LEFT) {
            if (!turnLeft) {
                activeHazard = HAZARD_NONE;
                hazardCountdownSec = 0;
                xp += 20;
                money += 5000;
                checkLevelUp();
                saveGameState();
                String msg = "Mantap! Berhasil belok kanan menghindari angkot di sebelah kiri. Bonus Rp 5.000!";
                appendLog(msg);
                speakGameEvent(msg, false);
            } else {
                triggerCollision("Salah belok ke kiri! Angkot menabrak angkot yang ada di sebelah kiri!");
                return;
            }
        } else if (activeHazard == HAZARD_ANGKOT_RIGHT) {
            if (turnLeft) {
                activeHazard = HAZARD_NONE;
                hazardCountdownSec = 0;
                xp += 20;
                money += 5000;
                checkLevelUp();
                saveGameState();
                String msg = "Bagus! Berhasil belok kiri menghindari angkot di sebelah kanan. Bonus Rp 5.000!";
                appendLog(msg);
                speakGameEvent(msg, false);
            } else {
                triggerCollision("Salah belok ke kanan! Angkot menabrak angkot yang ada di sebelah kanan!");
                return;
            }
        } else {
            String msg = "Belok " + arah + " aman.";
            appendLog(msg);
            speakGameEvent("Belok " + arah + ".", false);
        }
        refreshUI();
    }

    private void updateAutomaticGear() {
        if (currentSpeedKmh == 0) {
            currentGear = "P";
        } else if (isReversing) {
            currentGear = "R";
        } else if (currentSpeedKmh <= 25) {
            currentGear = "D1";
        } else if (currentSpeedKmh <= 50) {
            currentGear = "D2";
        } else {
            currentGear = "D3";
        }
    }

    private void startDrivingSimulationLoop() {
        drivingTickRunnable = new Runnable() {
            @Override
            public void run() {
                if (currentSpeedKmh > 0 && !isReversing) {
                    distanceProgress += Math.max(4, currentSpeedKmh / 6);
                    if (distanceProgress >= 100) {
                        distanceProgress = 0;
                        completeTripFromDriving();
                    }

                    if (activeHazard == HAZARD_NONE) {
                        if (random.nextInt(100) < 28) {
                            spawnTrafficHazard();
                        }
                    } else {
                        hazardCountdownSec--;
                        if (hazardCountdownSec <= 0) {
                            String reason = (activeHazard == HAZARD_ANGKOT_LEFT)
                                    ? "Terlambat belok kanan! Angkot menabrak angkot di sebelah kiri!"
                                    : "Terlambat belok kiri! Angkot menabrak angkot di sebelah kanan!";
                            triggerCollision(reason);
                        }
                    }
                    refreshUI();
                }
                mainHandler.postDelayed(this, 1000);
            }
        };
        mainHandler.postDelayed(drivingTickRunnable, 1000);
    }

    private void spawnTrafficHazard() {
        activeHazard = random.nextBoolean() ? HAZARD_ANGKOT_LEFT : HAZARD_ANGKOT_RIGHT;
        hazardCountdownSec = 5;
        playSfxOrFallback(SFX_KLAKSON, this::playHornSound);

        String warning = (activeHazard == HAZARD_ANGKOT_LEFT)
                ? "Awas! Ada angkot di sebelah kiri, cepat belok kanan!"
                : "Awas! Ada angkot di sebelah kanan, cepat belok kiri!";
        appendLog(warning);
        speakGameEvent(warning, true);
    }

    private void triggerCollision(String reason) {
        activeHazard = HAZARD_NONE;
        hazardCountdownSec = 0;
        currentSpeedKmh = 0;
        isReversing = false;
        updateAutomaticGear();

        engineHealth = Math.max(0, engineHealth - 15);
        tireHealth = Math.max(0, tireHealth - 12);
        brakeHealth = Math.max(0, brakeHealth - 10);
        electricalHealth = Math.max(0, electricalHealth - 10);
        long fine = Math.min(money, 25000L);
        money -= fine;

        playSfxOrFallback(SFX_MOGOK, this::playAlertBeep);
        saveGameState();
        refreshUI();

        String fullMsg = "DUAR! TABRAKAN! " + reason + " Biaya ganti rugi " + formatRupiah(fine) + ".";
        appendLog(fullMsg);
        speakGameEvent(fullMsg, true);
    }

    private void completeTripFromDriving() {
        if (fuel <= 0.05 || getAverageCondition() < 20) return;

        RouteInfo route = getRouteById(currentRouteId);
        int newPassengers = 2 + random.nextInt(5);
        passengersInCar = Math.min(12, newPassengers);
        long tipBonus = (levelIndex * 1500L) + random.nextInt(3000);
        long earned = (route.baseFare * passengersInCar) + tipBonus;

        consumeFuel(1.2); // Irit: 1.2% per trip selesai dari mengemudi
        oilHealth = Math.max(0, oilHealth - 1);
        tireHealth = Math.max(0, tireHealth - 1);
        brakeHealth = Math.max(0, brakeHealth - 1);
        engineHealth = Math.max(0, engineHealth - 1);

        money += earned;
        xp += 30 + (passengersInCar * 5L);
        totalTrips++;
        lastNarratedCheckpoint++;

        playSfxOrFallback(SFX_KIRI_BANG, null);
        mainHandler.postDelayed(() -> playSfxOrFallback(SFX_KOIN, () -> playToneAsync(988, 120, 1318)), 300);

        checkLevelUp();
        saveGameState();

        String msg = "Sampai titik tujuan di " + route.name + "! " + passengersInCar + " penumpang turun, masuk " + formatRupiah(earned) + ".";
        if (fuel <= 12.0) {
            msg += " Peringatan: bensin mulai menipis!";
        }
        appendLog(msg);
        speakGameEvent(msg, false);
    }

    // ==================== LOGIKA NARIK CEPAT & KLAKSON ====================

    private void actionNarikPenumpang() {
        if (!canDrive()) return;

        RouteInfo route = getRouteById(currentRouteId);
        int newPassengers = 2 + random.nextInt(5);
        passengersInCar = Math.min(12, newPassengers);

        long tipBonus = (levelIndex * 1500L) + random.nextInt(3000);
        long earned = (route.baseFare * passengersInCar) + tipBonus;

        // Konsumsi bensin irit: 1.2% - 1.8% per tarikan (tahan ~60x narik dari 100%)
        double fuelUsed = 1.2 + (random.nextInt(7) * 0.1);
        consumeFuel(fuelUsed);

        oilHealth = Math.max(0, oilHealth - (1 + random.nextInt(2)));
        tireHealth = Math.max(0, tireHealth - (1 + random.nextInt(2)));
        brakeHealth = Math.max(0, brakeHealth - 1);
        electricalHealth = Math.max(0, electricalHealth - 1);
        engineHealth = Math.max(0, engineHealth - 1);

        money += earned;
        xp += 25 + (passengersInCar * 5L);
        totalTrips++;
        lastNarratedCheckpoint++;

        playSfxOrFallback(SFX_PENUMPANG_NAIK, () -> playToneAsync(110, 220, 210));
        mainHandler.postDelayed(() -> playSfxOrFallback(SFX_KIRI_BANG, null), 350);
        mainHandler.postDelayed(() -> playSfxOrFallback(SFX_REM, null), 650);
        mainHandler.postDelayed(() -> playSfxOrFallback(SFX_KOIN, () -> playToneAsync(988, 120, 1318)), 950);

        checkLevelUp();
        saveGameState();
        refreshUI();

        String[] phrases = {
                "Tarikan mantap di trayek " + route.name + "! Dapat " + passengersInCar + " penumpang, ongkos " + formatRupiah(earned) + ".",
                "Kiri bang! Penumpang turun, masuk " + formatRupiah(earned) + " dari " + passengersInCar + " penumpang.",
                "Narik lancar di " + route.region + "! Kantongi " + formatRupiah(earned) + "."
        };
        String spoken = phrases[random.nextInt(phrases.length)];
        if (fuel <= 12.0) {
            spoken += " Peringatan: bensin mulai menipis, segera isi ulang!";
        }
        appendLog(spoken);
        speakGameEvent(spoken, false);
    }

    private void actionKlakson() {
        playSfxOrFallback(SFX_KLAKSON, this::playHornSound);
        String msg = "Tin! Tin! Angkot " + getRouteById(currentRouteId).name + " siap angkut penumpang!";
        appendLog(msg);
        speakGameEvent("Minggir bos, angkot mau lewat!", false);
    }

    private void checkLevelUp() {
        int newLevel = levelIndex;
        for (int i = CAREER_XP_THRESHOLDS.length - 1; i >= 0; i--) {
            if (xp >= CAREER_XP_THRESHOLDS[i]) {
                newLevel = i;
                break;
            }
        }
        if (newLevel > levelIndex) {
            levelIndex = newLevel;
            playSfxOrFallback(SFX_NAIK_LEVEL, () -> playToneAsync(523, 250, 1046));
            String title = CAREER_TITLES[levelIndex];
            String congrats = "Selamat! Pangkat naik menjadi " + title + "!";
            if (levelIndex == JURAGAN_UNLOCK_LEVEL) {
                congrats += " Sekarang kamu sudah bisa membeli angkot dan merekrut sopir sendiri!";
            }
            if (levelIndex == CAREER_TITLES.length - 1) {
                congrats += " Kamu resmi menjadi Juragan Angkot Nusantara!";
            }
            appendLog(congrats);
            speakGameEvent(congrats, true);
        }
    }

    // ==================== BENSIN & SERVIS SUKU CADANG ====================

    private void showRefuelDialog() {
        int needed = (int) Math.ceil(100.0 - fuel);
        if (needed <= 0) {
            Toast.makeText(this, "Tangki bensin sudah penuh!", Toast.LENGTH_SHORT).show();
            return;
        }
        final long fullCost = needed * 450L;
        final long halfCost = Math.min(50, needed) * 450L;

        String[] options = {
                "Isi Penuh (+" + needed + "%) - " + formatRupiah(fullCost),
                "Isi Eceran (+50% / maks penuh) - " + formatRupiah(halfCost)
        };

        new AlertDialog.Builder(this)
                .setTitle("SPBU Angkot Nusantara (Bensin: " + Math.round(fuel) + "%)")
                .setItems(options, (dialog, which) -> {
                    long cost = (which == 0) ? fullCost : halfCost;
                    int addFuel = (which == 0) ? needed : Math.min(50, needed);
                    if (money < cost) {
                        speakGameEvent("Uang belum cukup untuk isi bensin.", false);
                        Toast.makeText(this, "Uang tidak cukup!", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    money -= cost;
                    fuel = Math.min(100.0, fuel + addFuel);
                    playSfxOrFallback(SFX_ISI_BENSIN, this::playRefuelSound);
                    saveGameState();
                    refreshUI();
                    String msg = "Berhasil isi bensin " + addFuel + "% seharga " + formatRupiah(cost) + ".";
                    appendLog(msg);
                    speakGameEvent(msg, false);
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    private void showServiceDialog() {
        long oilCost = (100 - oilHealth) * 350L;
        long tireCost = (100 - tireHealth) * 600L;
        long brakeCost = (100 - brakeHealth) * 500L;
        long elecCost = (100 - electricalHealth) * 450L;
        long engineCost = (100 - engineHealth) * 800L;
        long allCost = oilCost + tireCost + brakeCost + elecCost + engineCost;

        String[] items = {
                "Ganti Oli Mesin (" + oilHealth + "%) - " + formatRupiah(oilCost),
                "Ganti Ban & Velg (" + tireHealth + "%) - " + formatRupiah(tireCost),
                "Servis Kampas Rem (" + brakeHealth + "%) - " + formatRupiah(brakeCost),
                "Servis Aki & Kelistrikan (" + electricalHealth + "%) - " + formatRupiah(elecCost),
                "Tune Up Mesin Total (" + engineHealth + "%) - " + formatRupiah(engineCost),
                "Servis Lengkap Semua Suku Cadang - " + formatRupiah(allCost)
        };

        new AlertDialog.Builder(this)
                .setTitle("Bengkel & Suku Cadang Angkot")
                .setItems(items, (dialog, which) -> {
                    long cost = 0;
                    String partName = "";
                    switch (which) {
                        case 0: cost = oilCost; partName = "Oli Mesin"; break;
                        case 1: cost = tireCost; partName = "Ban & Velg"; break;
                        case 2: cost = brakeCost; partName = "Kampas Rem"; break;
                        case 3: cost = elecCost; partName = "Aki & Kelistrikan"; break;
                        case 4: cost = engineCost; partName = "Mesin Utama"; break;
                        case 5: cost = allCost; partName = "Semua Suku Cadang"; break;
                    }
                    if (cost == 0) {
                        Toast.makeText(this, partName + " masih dalam kondisi 100%!", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (money < cost) {
                        speakGameEvent("Uang kamu belum cukup untuk servis " + partName, false);
                        Toast.makeText(this, "Uang tidak cukup!", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    money -= cost;
                    switch (which) {
                        case 0: oilHealth = 100; break;
                        case 1: tireHealth = 100; break;
                        case 2: brakeHealth = 100; break;
                        case 3: electricalHealth = 100; break;
                        case 4: engineHealth = 100; break;
                        case 5:
                            oilHealth = 100;
                            tireHealth = 100;
                            brakeHealth = 100;
                            electricalHealth = 100;
                            engineHealth = 100;
                            break;
                    }
                    playSfxOrFallback(SFX_SERVIS, this::playServiceSound);
                    saveGameState();
                    refreshUI();
                    String msg = "Servis " + partName + " selesai! Angkot kembali prima.";
                    appendLog(msg);
                    speakGameEvent(msg, false);
                })
                .setNegativeButton("Tutup", null)
                .show();
    }

    // ==================== TRAYEK NUSANTARA & SISTEM JURAGAN ====================

    private void showRoutesDialog() {
        String[] labels = new String[allRoutes.size()];
        for (int i = 0; i < allRoutes.size(); i++) {
            RouteInfo r = allRoutes.get(i);
            boolean unlocked = unlockedRouteIds.contains(r.id);
            boolean active = r.id.equals(currentRouteId);
            String status = active ? "[AKTIF]" : (unlocked ? "[TERBUKA]" : "[Buka: " + formatRupiah(r.unlockCost) + " | Lv." + (r.minLevel + 1) + "]");
            labels[i] = r.name + " (" + r.region + ")\nOngkos/org: " + formatRupiah(r.baseFare) + " " + status;
        }

        new AlertDialog.Builder(this)
                .setTitle("Pilih atau Buka Trayek Nusantara")
                .setItems(labels, (dialog, which) -> {
                    RouteInfo r = allRoutes.get(which);
                    if (unlockedRouteIds.contains(r.id)) {
                        currentRouteId = r.id;
                        saveGameState();
                        refreshUI();
                        String msg = "Pindah narik ke trayek " + r.name + ", " + r.region + ".";
                        appendLog(msg);
                        speakGameEvent(msg, false);
                    } else {
                        if (levelIndex < r.minLevel) {
                            String err = "Level belum cukup! Butuh pangkat " + CAREER_TITLES[r.minLevel] + ".";
                            speakGameEvent(err, false);
                            Toast.makeText(this, err, Toast.LENGTH_LONG).show();
                            return;
                        }
                        if (money < r.unlockCost) {
                            String err = "Uang kurang untuk izin trayek " + r.name + ".";
                            speakGameEvent(err, false);
                            Toast.makeText(this, err, Toast.LENGTH_SHORT).show();
                            return;
                        }
                        money -= r.unlockCost;
                        unlockedRouteIds.add(r.id);
                        currentRouteId = r.id;
                        xp += 120;
                        playSfxOrFallback(SFX_BUKA_TRAYEK, this::playEngineAndCoinSound);
                        checkLevelUp();
                        saveGameState();
                        refreshUI();
                        String msg = "Trayek baru dibuka! Sekarang beroperasi di " + r.name + ", " + r.region + ".";
                        appendLog(msg);
                        speakGameEvent(msg, true);
                    }
                })
                .setNegativeButton("Tutup", null)
                .show();
    }

    private void showJuraganDialog() {
        if (levelIndex < JURAGAN_UNLOCK_LEVEL) {
            String msg = "Fitur Juragan Angkot terbuka di pangkat " + CAREER_TITLES[JURAGAN_UNLOCK_LEVEL]
                    + " (XP " + CAREER_XP_THRESHOLDS[JURAGAN_UNLOCK_LEVEL] + "). Terus narik!";
            speakGameEvent(msg, false);
            new AlertDialog.Builder(this)
                    .setTitle("Mode Juragan Belum Terbuka")
                    .setMessage(msg)
                    .setPositiveButton("Siap!", null)
                    .show();
            return;
        }

        final long newAngkotCost = 450000L + (fleetUnits.size() * 150000L);
        final long hireDriverCost = 120000L;

        String[] options = {
                "Beli Unit Angkot Baru + Sopir Awal (" + formatRupiah(newAngkotCost) + ")",
                "Rekrut / Ganti Sopir & Atur Trayek Armada (" + formatRupiah(hireDriverCost) + ")",
                "Servis Semua Armada Juragan",
                "Lihat Daftar Armada (" + fleetUnits.size() + " Unit)"
        };

        new AlertDialog.Builder(this)
                .setTitle("Kantor Juragan Angkot Nusantara")
                .setItems(options, (dialog, which) -> {
                    if (which == 0) {
                        if (money < newAngkotCost) {
                            Toast.makeText(this, "Uang belum cukup untuk beli angkot baru!", Toast.LENGTH_SHORT).show();
                            return;
                        }
                        money -= newAngkotCost;
                        String[] driverPool = {"Mang Ujang", "Bang Jali", "Mas Joko", "Pak Dedi", "Daeng Rusli", "Bli Made"};
                        String driver = driverPool[random.nextInt(driverPool.length)];
                        FleetUnit unit = new FleetUnit("Angkot Nusantara #" + (fleetUnits.size() + 1), driver, currentRouteId, 100);
                        fleetUnits.add(unit);
                        xp += 180;
                        playSfxOrFallback(SFX_KOIN, this::playEngineAndCoinSound);
                        checkLevelUp();
                        saveGameState();
                        refreshUI();
                        String msg = "Armada baru " + unit.unitName + " dibeli dengan sopir " + driver + " di trayek " + getRouteById(currentRouteId).name + ".";
                        appendLog(msg);
                        speakGameEvent(msg, true);
                    } else if (which == 1) {
                        if (fleetUnits.isEmpty()) {
                            Toast.makeText(this, "Belum punya armada. Beli angkot dulu!", Toast.LENGTH_SHORT).show();
                            return;
                        }
                        showAssignFleetRouteDialog(hireDriverCost);
                    } else if (which == 2) {
                        serviceAllFleet();
                    } else {
                        showFleetListDialog();
                    }
                })
                .setNegativeButton("Tutup", null)
                .show();
    }

    private void showAssignFleetRouteDialog(long hireCost) {
        String[] unitLabels = new String[fleetUnits.size()];
        for (int i = 0; i < fleetUnits.size(); i++) {
            FleetUnit u = fleetUnits.get(i);
            unitLabels[i] = u.unitName + " | Sopir: " + u.driverName + " | Trayek: " + getRouteById(u.routeId).name;
        }
        new AlertDialog.Builder(this)
                .setTitle("Pilih Armada untuk Diatur Trayek/Sopir")
                .setItems(unitLabels, (d, idx) -> {
                    FleetUnit selectedUnit = fleetUnits.get(idx);
                    String[] routeNames = new String[unlockedRouteIds.size()];
                    for (int r = 0; r < unlockedRouteIds.size(); r++) {
                        RouteInfo info = getRouteById(unlockedRouteIds.get(r));
                        routeNames[r] = info.name + " (" + info.region + ")";
                    }
                    new AlertDialog.Builder(this)
                            .setTitle("Tugaskan " + selectedUnit.unitName + " ke Trayek:")
                            .setItems(routeNames, (d2, rIdx) -> {
                                if (money < hireCost) {
                                    Toast.makeText(this, "Uang kurang untuk kontrak sopir & trayek!", Toast.LENGTH_SHORT).show();
                                    return;
                                }
                                money -= hireCost;
                                selectedUnit.routeId = unlockedRouteIds.get(rIdx);
                                String[] driverPool = {"Bang Tigor", "Mas Bambang", "Kang Asep", "Uda Hendra", "Om Benny"};
                                selectedUnit.driverName = driverPool[random.nextInt(driverPool.length)];
                                saveGameState();
                                refreshUI();
                                String msg = selectedUnit.unitName + " kini dibawa " + selectedUnit.driverName
                                        + " di trayek " + getRouteById(selectedUnit.routeId).name + ".";
                                appendLog(msg);
                                speakGameEvent(msg, false);
                            })
                            .show();
                })
                .show();
    }

    private void serviceAllFleet() {
        if (fleetUnits.isEmpty()) {
            Toast.makeText(this, "Belum ada armada.", Toast.LENGTH_SHORT).show();
            return;
        }
        long totalCost = 0;
        for (FleetUnit u : fleetUnits) {
            totalCost += (100 - u.condition) * 1000L;
        }
        if (totalCost == 0) {
            Toast.makeText(this, "Semua armada dalam kondisi 100% prima!", Toast.LENGTH_SHORT).show();
            return;
        }
        if (money < totalCost) {
            Toast.makeText(this, "Butuh " + formatRupiah(totalCost) + " untuk servis semua armada.", Toast.LENGTH_LONG).show();
            return;
        }
        money -= totalCost;
        for (FleetUnit u : fleetUnits) {
            u.condition = 100;
        }
        playSfxOrFallback(SFX_SERVIS, this::playServiceSound);
        saveGameState();
        refreshUI();
        String msg = "Semua armada juragan selesai diservis dengan biaya " + formatRupiah(totalCost) + ".";
        appendLog(msg);
        speakGameEvent(msg, false);
    }

    private void showFleetListDialog() {
        StringBuilder sb = new StringBuilder();
        if (fleetUnits.isEmpty()) {
            sb.append("Belum ada armada angkot yang dimiliki.");
        } else {
            for (FleetUnit u : fleetUnits) {
                RouteInfo r = getRouteById(u.routeId);
                sb.append("• ").append(u.unitName)
                        .append("\n  Sopir: ").append(u.driverName)
                        .append("\n  Trayek: ").append(r.name).append(" (").append(r.region).append(")")
                        .append("\n  Kondisi: ").append(u.condition).append("%\n\n");
            }
        }
        new AlertDialog.Builder(this)
                .setTitle("Daftar Armada Juragan")
                .setMessage(sb.toString())
                .setPositiveButton("OK", null)
                .show();
    }

    private void startPassiveIncomeLoop() {
        passiveIncomeRunnable = new Runnable() {
            @Override
            public void run() {
                if (!fleetUnits.isEmpty()) {
                    long passiveGain = 0;
                    for (FleetUnit u : fleetUnits) {
                        if (u.condition > 15) {
                            RouteInfo r = getRouteById(u.routeId);
                            passiveGain += Math.max(3000L, r.baseFare / 2);
                            u.condition = Math.max(10, u.condition - 1);
                        }
                    }
                    if (passiveGain > 0) {
                        money += passiveGain;
                        xp += fleetUnits.size() * 3L;
                        playSfxOrFallback(SFX_SETORAN_JURAGAN, null);
                        checkLevelUp();
                        saveGameState();
                        refreshUI();
                        appendLog("Setoran armada juragan masuk: +" + formatRupiah(passiveGain));
                    }
                }
                mainHandler.postDelayed(this, 10000);
            }
        };
        mainHandler.postDelayed(passiveIncomeRunnable, 10000);
    }

    // ==================== GOOGLE TTS, VOCALIZER & PILIH VOICE TERPASANG ====================

    private void initTextToSpeech(String enginePackage) {
        if (tts != null) {
            tts.stop();
            tts.shutdown();
            ttsReady = false;
        }

        TextToSpeech.OnInitListener listener = status -> {
            if (status == TextToSpeech.SUCCESS) {
                Locale indo = new Locale("id", "ID");
                int res = tts.setLanguage(indo);
                if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                    tts.setLanguage(Locale.getDefault());
                }
                applySavedVoiceIfPresent();

                tts.setPitch(1.0f);
                tts.setSpeechRate(1.02f);
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override public void onStart(String utteranceId) {}
                    @Override public void onDone(String utteranceId) {}
                    @Override public void onError(String utteranceId) {}
                });
                ttsReady = true;
            } else {
                ttsReady = false;
            }
            mainHandler.post(this::updateTtsStatusLabel);
        };

        if (!TextUtils.isEmpty(enginePackage)) {
            tts = new TextToSpeech(this, listener, enginePackage);
        } else {
            tts = new TextToSpeech(this, listener);
        }
    }

    private void applySavedVoiceIfPresent() {
        if (tts == null || TextUtils.isEmpty(selectedTtsVoiceName) || Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) return;
        try {
            Set<Voice> voices = tts.getVoices();
            if (voices != null) {
                for (Voice v : voices) {
                    if (v.getName().equals(selectedTtsVoiceName)) {
                        tts.setVoice(v);
                        return;
                    }
                }
            }
        } catch (Exception ignored) {
        }
    }

    private void showTtsEnginePickerDialog() {
        if (tts == null) {
            Toast.makeText(this, "TTS belum siap.", Toast.LENGTH_SHORT).show();
            return;
        }
        List<TextToSpeech.EngineInfo> engines = tts.getEngines();
        if (engines == null || engines.isEmpty()) {
            Toast.makeText(this, "Tidak ada mesin TTS terpasang.", Toast.LENGTH_LONG).show();
            return;
        }

        String[] names = new String[engines.size()];
        for (int i = 0; i < engines.size(); i++) {
            TextToSpeech.EngineInfo info = engines.get(i);
            String mark = info.name.equals(selectedTtsEngine) ? " [Dipilih]" : "";
            names[i] = info.label + "\n(" + info.name + ")" + mark;
        }

        new AlertDialog.Builder(this)
                .setTitle("Pilih Mesin TTS (Google / Vocalizer / Lainnya)")
                .setItems(names, (dialog, which) -> {
                    TextToSpeech.EngineInfo chosen = engines.get(which);
                    selectedTtsEngine = chosen.name;
                    selectedTtsVoiceName = "";
                    saveGameState();
                    initTextToSpeech(selectedTtsEngine);
                    mainHandler.postDelayed(() ->
                            speakGameEvent("Mesin suara diubah ke " + chosen.label + ". Siap mengawal perjalanan angkot!", true), 800);
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    private void showTtsVoicePickerDialog() {
        if (!ttsReady || tts == null) {
            Toast.makeText(this, "Mesin TTS belum siap. Tunggu sebentar.", Toast.LENGTH_SHORT).show();
            return;
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) {
            Toast.makeText(this, "Pemilihan voice detail butuh Android 5.0 (Lollipop) ke atas.", Toast.LENGTH_LONG).show();
            return;
        }
        Set<Voice> voiceSet = tts.getVoices();
        if (voiceSet == null || voiceSet.isEmpty()) {
            Toast.makeText(this, "Daftar suara detail tidak tersedia di mesin ini.", Toast.LENGTH_LONG).show();
            return;
        }

        List<Voice> sortedVoices = new ArrayList<>(voiceSet);
        Collections.sort(sortedVoices, (a, b) -> {
            boolean aId = a.getLocale() != null && "id".equalsIgnoreCase(a.getLocale().getLanguage());
            boolean bId = b.getLocale() != null && "id".equalsIgnoreCase(b.getLocale().getLanguage());
            if (aId != bId) return aId ? -1 : 1;
            return a.getName().compareToIgnoreCase(b.getName());
        });

        String[] labels = new String[sortedVoices.size()];
        for (int i = 0; i < sortedVoices.size(); i++) {
            Voice v = sortedVoices.get(i);
            String loc = v.getLocale() != null ? v.getLocale().getDisplayName() : "-";
            String net = v.isNetworkConnectionRequired() ? "Online" : "Offline";
            String mark = v.getName().equals(selectedTtsVoiceName) ? " [Aktif]" : "";
            labels[i] = loc + " (" + net + ")" + mark + "\n" + v.getName();
        }

        new AlertDialog.Builder(this)
                .setTitle("Pilih Suara / Voice Terpasang di Ponsel")
                .setItems(labels, (dialog, which) -> {
                    Voice chosen = sortedVoices.get(which);
                    selectedTtsVoiceName = chosen.getName();
                    tts.setVoice(chosen);
                    saveGameState();
                    updateTtsStatusLabel();
                    speakGameEvent("Halo bos, suara narator angkot berhasil diganti!", true);
                })
                .setNegativeButton("Tutup", null)
                .show();
    }

    private void toggleAudioMode() {
        ttsEnabled = !ttsEnabled;
        sfxEnabled = ttsEnabled;
        bgmEnabled = ttsEnabled;
        if (!ttsEnabled) {
            if (tts != null) tts.stop();
            pauseBackgroundLoops();
        } else {
            resumeBackgroundLoops();
        }
        saveGameState();
        refreshUI();
    }

    private void speakGameEvent(String text, boolean important) {
        lastAudioMessage = text;
        if (!ttsEnabled || !ttsReady || tts == null) {
            return;
        }
        int queueMode = important ? TextToSpeech.QUEUE_ADD : TextToSpeech.QUEUE_FLUSH;
        HashMap<String, String> params = new HashMap<>();
        params.put(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, "angkot_evt_" + System.currentTimeMillis());
        tts.speak(text, queueMode, params);
    }

    private void updateTtsStatusLabel() {
        String engineLabel = TextUtils.isEmpty(selectedTtsEngine) ? "Default Sistem (Google TTS)" : selectedTtsEngine;
        String voiceLabel = TextUtils.isEmpty(selectedTtsVoiceName) ? "Otomatis" : selectedTtsVoiceName;
        String state = ttsReady ? "Siap" : "Tidak Tersedia";
        if (tvTtsStatus != null) {
            tvTtsStatus.setText("Mesin TTS: " + engineLabel + " [" + state + "]\nSuara: " + voiceLabel);
        }
        if (tvRawSoundStatus != null) {
            tvRawSoundStatus.setText("Sound res/raw terdeteksi: "
                    + loadedSfxIds.size() + "/" + ALL_SFX_KEYS.length + " SFX, "
                    + bgmPlayers.size() + "/" + ALL_BGM_KEYS.length + " Latar (sisanya otomatis sintetis)");
        }
    }

    // ==================== FALLBACK EFEK SUARA SINTETIS ====================

    private void playToneAsync(final double freqHz, final int durationMs, final double endFreqHz) {
        if (!sfxEnabled) return;
        new Thread(() -> {
            try {
                int sampleRate = 22050;
                int numSamples = (durationMs * sampleRate) / 1000;
                short[] buffer = new short[numSamples];
                for (int i = 0; i < numSamples; i++) {
                    double progress = (double) i / numSamples;
                    double currentFreq = freqHz + (endFreqHz - freqHz) * progress;
                    double angle = 2.0 * Math.PI * i / (sampleRate / currentFreq);
                    double envelope = Math.sin(Math.PI * progress);
                    buffer[i] = (short) (Math.sin(angle) * Short.MAX_VALUE * 0.35 * envelope);
                }
                AudioTrack track;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                    track = new AudioTrack(
                            new AudioAttributes.Builder()
                                    .setUsage(AudioAttributes.USAGE_GAME)
                                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                    .build(),
                            new AudioFormat.Builder()
                                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                    .setSampleRate(sampleRate)
                                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                                    .build(),
                            buffer.length * 2,
                            AudioTrack.MODE_STATIC,
                            AudioManager.AUDIO_SESSION_ID_GENERATE
                    );
                } else {
                    track = new AudioTrack(
                            AudioManager.STREAM_MUSIC,
                            sampleRate,
                            AudioFormat.CHANNEL_OUT_MONO,
                            AudioFormat.ENCODING_PCM_16BIT,
                            buffer.length * 2,
                            AudioTrack.MODE_STATIC
                    );
                }
                track.write(buffer, 0, buffer.length);
                track.play();
                Thread.sleep(durationMs + 40L);
                track.release();
            } catch (Exception ignored) {
            }
        }).start();
    }

    private void playHornSound() {
        playToneAsync(440, 180, 440);
        mainHandler.postDelayed(() -> playToneAsync(554, 240, 554), 210);
    }

    private void playEngineAndCoinSound() {
        playToneAsync(110, 220, 210);
        mainHandler.postDelayed(() -> playToneAsync(988, 120, 1318), 240);
    }

    private void playRefuelSound() {
        playToneAsync(300, 350, 620);
    }

    private void playServiceSound() {
        playToneAsync(260, 120, 260);
        mainHandler.postDelayed(() -> playToneAsync(520, 150, 780), 150);
    }

    private void playAlertBeep() {
        if (sfxEnabled && toneGenerator != null) {
            toneGenerator.startTone(ToneGenerator.TONE_PROP_BEEP2, 250);
        }
    }

    // ==================== SAVE & LOAD STATE (SHARED PREFERENCES) ====================

    private void saveGameState() {
        try {
            JSONObject root = new JSONObject();
            root.put("money", money);
            root.put("xp", xp);
            root.put("levelIndex", levelIndex);
            root.put("fuel", fuel);
            root.put("engineHealth", engineHealth);
            root.put("tireHealth", tireHealth);
            root.put("brakeHealth", brakeHealth);
            root.put("oilHealth", oilHealth);
            root.put("electricalHealth", electricalHealth);
            root.put("totalTrips", totalTrips);
            root.put("currentRouteId", currentRouteId);
            root.put("selectedTtsEngine", selectedTtsEngine);
            root.put("selectedTtsVoiceName", selectedTtsVoiceName);
            root.put("ttsEnabled", ttsEnabled);
            root.put("sfxEnabled", sfxEnabled);
            root.put("bgmEnabled", bgmEnabled);
            root.put("introAudioPlayed", introAudioPlayed);
            root.put("lastNarratedCheckpoint", lastNarratedCheckpoint);
            root.put("lastAudioMessage", lastAudioMessage);

            JSONArray routesArr = new JSONArray();
            for (String rId : unlockedRouteIds) {
                routesArr.put(rId);
            }
            root.put("unlockedRoutes", routesArr);

            JSONArray fleetArr = new JSONArray();
            for (FleetUnit u : fleetUnits) {
                fleetArr.put(u.toJson());
            }
            root.put("fleetUnits", fleetArr);

            SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
            prefs.edit().putString(KEY_STATE_JSON, root.toString()).apply();
        } catch (JSONException ignored) {
        }
    }

    private void loadGameState() {
        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        String jsonStr = prefs.getString(KEY_STATE_JSON, null);
        if (TextUtils.isEmpty(jsonStr)) {
            return;
        }
        try {
            JSONObject root = new JSONObject(jsonStr);
            money = root.optLong("money", 50000);
            xp = root.optLong("xp", 0);
            levelIndex = Math.min(CAREER_TITLES.length - 1, Math.max(0, root.optInt("levelIndex", 0)));
            fuel = Math.max(0.0, Math.min(100.0, root.optDouble("fuel", 100.0)));
            engineHealth = root.optInt("engineHealth", 100);
            tireHealth = root.optInt("tireHealth", 100);
            brakeHealth = root.optInt("brakeHealth", 100);
            oilHealth = root.optInt("oilHealth", 100);
            electricalHealth = root.optInt("electricalHealth", 100);
            totalTrips = root.optInt("totalTrips", 0);
            currentRouteId = root.optString("currentRouteId", "tangerang_cikokol");
            selectedTtsEngine = root.optString("selectedTtsEngine", "");
            selectedTtsVoiceName = root.optString("selectedTtsVoiceName", "");
            ttsEnabled = root.optBoolean("ttsEnabled", true);
            sfxEnabled = root.optBoolean("sfxEnabled", true);
            bgmEnabled = root.optBoolean("bgmEnabled", true);
            introAudioPlayed = root.optBoolean("introAudioPlayed", false);
            lastNarratedCheckpoint = root.optInt("lastNarratedCheckpoint", 0);
            lastAudioMessage = root.optString("lastAudioMessage", lastAudioMessage);

            unlockedRouteIds.clear();
            JSONArray routesArr = root.optJSONArray("unlockedRoutes");
            if (routesArr != null) {
                for (int i = 0; i < routesArr.length(); i++) {
                    unlockedRouteIds.add(routesArr.getString(i));
                }
            }
            if (unlockedRouteIds.isEmpty()) {
                unlockedRouteIds.add("tangerang_cikokol");
            }

            fleetUnits.clear();
            JSONArray fleetArr = root.optJSONArray("fleetUnits");
            if (fleetArr != null) {
                for (int i = 0; i < fleetArr.length(); i++) {
                    fleetUnits.add(FleetUnit.fromJson(fleetArr.getJSONObject(i)));
                }
            }
        } catch (JSONException ignored) {
        }
    }

    private void confirmResetGame() {
        new AlertDialog.Builder(this)
                .setTitle("Reset Permainan?")
                .setMessage("Semua uang, trayek, armada juragan, dan checkpoint audio akan direset ke awal.")
                .setPositiveButton("Reset", (d, w) -> {
                    getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit().clear().apply();
                    money = 50000;
                    xp = 0;
                    levelIndex = 0;
                    fuel = 100.0;
                    engineHealth = 100;
                    tireHealth = 100;
                    brakeHealth = 100;
                    oilHealth = 100;
                    electricalHealth = 100;
                    totalTrips = 0;
                    currentSpeedKmh = 0;
                    isReversing = false;
                    currentGear = "P";
                    activeHazard = HAZARD_NONE;
                    distanceProgress = 0;
                    currentRouteId = "tangerang_cikokol";
                    unlockedRouteIds.clear();
                    unlockedRouteIds.add("tangerang_cikokol");
                    fleetUnits.clear();
                    introAudioPlayed = false;
                    lastNarratedCheckpoint = 0;
                    lastAudioMessage = "Permainan dimulai ulang dari awal.";
                    saveGameState();
                    refreshUI();
                    speakGameEvent("Permainan dimulai ulang dari awal.", true);
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    // ==================== HELPER UI & LIFECYCLE ====================

    private void refreshUI() {
        RouteInfo r = getRouteById(currentRouteId);
        int avgCond = getAverageCondition();
        int fuelRounded = (int) Math.round(fuel);

        tvCareer.setText("Profesi: " + CAREER_TITLES[levelIndex] + " (Lv." + (levelIndex + 1) + ") | Trip: " + totalTrips);
        tvMoney.setText("Uang: " + formatRupiah(money));
        tvRoute.setText("Trayek Aktif: " + r.name + " (" + r.region + ")");
        tvFuel.setText(String.format(Locale.US, "Bensin: %.1f%%", fuel));
        pbFuel.setProgress(fuelRounded);

        tvDrivingHud.setText("Gigi Otomatis: " + currentGear + " | Kecepatan: " + currentSpeedKmh + " km/j | Jarak Trip: " + distanceProgress + "%");
        pbTripProgress.setProgress(distanceProgress);

        if (activeHazard == HAZARD_ANGKOT_LEFT) {
            tvHazardAlert.setText("BAHAYA! Ada angkot di KIRI! Tekan BELOK KANAN (" + hazardCountdownSec + "d)");
            tvHazardAlert.setTextColor(Color.parseColor("#FCA5A5"));
        } else if (activeHazard == HAZARD_ANGKOT_RIGHT) {
            tvHazardAlert.setText("BAHAYA! Ada angkot di KANAN! Tekan BELOK KIRI (" + hazardCountdownSec + "d)");
            tvHazardAlert.setTextColor(Color.parseColor("#FCA5A5"));
        } else if (currentSpeedKmh == 0) {
            tvHazardAlert.setText("Angkot Berhenti (P). Tekan GAS (MAJU) atau MUNDUR (R).");
            tvHazardAlert.setTextColor(Color.parseColor("#93C5FD"));
        } else {
            tvHazardAlert.setText("Jalan Aman! Melaju stabil di gigi " + currentGear + ".");
            tvHazardAlert.setTextColor(Color.parseColor("#86EFAC"));
        }

        tvCondition.setText("Kondisi Angkot: " + avgCond + "% (Oli " + oilHealth + "% | Ban " + tireHealth + "% | Rem " + brakeHealth + "% | Mesin " + engineHealth + "%)");
        pbCondition.setProgress(avgCond);

        tvFleetSummary.setText("Armada Juragan: " + fleetUnits.size() + " Angkot | Trayek Terbuka: " + unlockedRouteIds.size() + "/" + allRoutes.size());

        int xpProgress = 100;
        if (levelIndex < CAREER_TITLES.length - 1) {
            long prev = CAREER_XP_THRESHOLDS[levelIndex];
            long next = CAREER_XP_THRESHOLDS[levelIndex + 1];
            xpProgress = (int) (((xp - prev) * 100L) / Math.max(1L, next - prev));
        }
        pbXp.setProgress(Math.max(0, Math.min(100, xpProgress)));

        btnToggleAudio.setText(ttsEnabled ? "AUDIO: ON" : "AUDIO: OFF");
        btnToggleAudio.setBackground(createRoundedDrawable(ttsEnabled ? "#0D9488" : "#64748B", 10));
        updateTtsStatusLabel();
    }

    private void appendLog(String message) {
        if (tvLog != null) {
            tvLog.setText("• " + message + "\n" + tvLog.getText().toString());
        }
    }

    private int getAverageCondition() {
        return (engineHealth + tireHealth + brakeHealth + oilHealth + electricalHealth) / 5;
    }

    private RouteInfo getRouteById(String id) {
        for (RouteInfo r : allRoutes) {
            if (r.id.equals(id)) return r;
        }
        return allRoutes.get(0);
    }

    private String formatRupiah(long amount) {
        NumberFormat nf = NumberFormat.getCurrencyInstance(new Locale("id", "ID"));
        nf.setMaximumFractionDigits(0);
        return nf.format(amount);
    }

    private LinearLayout createCardLayout(String bgHex, String borderHex) {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        int p = dp(12);
        layout.setPadding(p, p, p, p);
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(Color.parseColor(bgHex));
        gd.setCornerRadius(dp(12));
        gd.setStroke(dp(1), Color.parseColor(borderHex));
        layout.setBackground(gd);

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(12);
        layout.setLayoutParams(params);
        return layout;
    }

    private LinearLayout createRowLayout() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(10);
        row.setLayoutParams(params);
        return row;
    }

    private LinearLayout.LayoutParams createWeightParams(float weight, int rightMargin) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight);
        p.rightMargin = rightMargin;
        return p;
    }

    private TextView createTextView(String text, int spSize, int color, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, spSize);
        tv.setTextColor(color);
        if (bold) tv.setTypeface(null, Typeface.BOLD);
        tv.setPadding(0, dp(2), 0, dp(4));
        return tv;
    }

    private Button createStyledButton(String label, String bgHex, int textColor) {
        Button btn = new Button(this);
        btn.setText(label);
        btn.setTextColor(textColor);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        btn.setTypeface(null, Typeface.BOLD);
        btn.setGravity(Gravity.CENTER);
        btn.setBackground(createRoundedDrawable(bgHex, 10));
        btn.setPadding(dp(8), dp(12), dp(8), dp(12));
        return btn;
    }

    private GradientDrawable createRoundedDrawable(String colorHex, int radiusDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(Color.parseColor(colorHex));
        gd.setCornerRadius(dp(radiusDp));
        return gd;
    }

    private int dp(int value) {
        return (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics());
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumeBackgroundLoops();
    }

    @Override
    protected void onPause() {
        super.onPause();
        saveGameState();
        pauseBackgroundLoops();
    }

    @Override
    protected void onDestroy() {
        saveGameState();
        if (mainHandler != null) {
            if (passiveIncomeRunnable != null) mainHandler.removeCallbacks(passiveIncomeRunnable);
            if (drivingTickRunnable != null) mainHandler.removeCallbacks(drivingTickRunnable);
        }
        if (soundPool != null) {
            soundPool.release();
            soundPool = null;
        }
        releaseBackgroundPlayers();
        if (tts != null) {
            tts.stop();
            tts.shutdown();
        }
        if (toneGenerator != null) {
            toneGenerator.release();
        }
        super.onDestroy();
    }
}
```