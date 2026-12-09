package com.aplikasihardi;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.SoundPool;
import android.media.ToneGenerator;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Random;

public class MainActivity extends Activity {

    private static final String PREFS_NAME = "audio_ball_career_save";
    private static final String KEY_SAVE_JSON = "career_state_json";

    private static final int TOTAL_SEASONS = 20;
    private static final int MATCHES_PER_SEASON = 10;
    private static final String[] POSITIONS = {"GK", "DEF", "MID", "FWD"};
    private static final String[] FORMATIONS = {"4-3-3", "4-4-2", "3-5-2"};

    private static class Player {
        String id;
        String name;
        String position;
        int rating;
        int value;

        Player(String id, String name, String position, int rating, int value) {
            this.id = id;
            this.name = name;
            this.position = position;
            this.rating = rating;
            this.value = value;
        }

        String describe() {
            return name + ", posisi " + position + ", rating " + rating + ", nilai " + value + " ribu";
        }

        JSONObject toJson() throws JSONException {
            JSONObject obj = new JSONObject();
            obj.put("id", id);
            obj.put("name", name);
            obj.put("position", position);
            obj.put("rating", rating);
            obj.put("value", value);
            return obj;
        }

        static Player fromJson(JSONObject obj) {
            if (obj == null) {
                return new Player("p_def", "Pemain", "MID", 75, 100);
            }
            return new Player(
                    obj.optString("id", "p_" + System.nanoTime()),
                    obj.optString("name", "Pemain"),
                    obj.optString("position", "MID"),
                    obj.optInt("rating", 75),
                    obj.optInt("value", 100)
            );
        }
    }

    private static class RivalTeam {
        String name;
        int strength;
        List<Player> players = new ArrayList<>();

        RivalTeam(String name, int strength) {
            this.name = name;
            this.strength = strength;
        }

        JSONObject toJson() throws JSONException {
            JSONObject obj = new JSONObject();
            obj.put("name", name);
            obj.put("strength", strength);
            JSONArray arr = new JSONArray();
            for (Player p : players) {
                arr.put(p.toJson());
            }
            obj.put("players", arr);
            return obj;
        }

        static RivalTeam fromJson(JSONObject obj) {
            if (obj == null) {
                return new RivalTeam("Klub Rival", 75);
            }
            RivalTeam rt = new RivalTeam(
                    obj.optString("name", "Klub Rival"),
                    obj.optInt("strength", 75)
            );
            JSONArray arr = obj.optJSONArray("players");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject pObj = arr.optJSONObject(i);
                    if (pObj != null) {
                        rt.players.add(Player.fromJson(pObj));
                    }
                }
            }
            return rt;
        }
    }

    private int currentSeason = 1;
    private int currentMatch = 1;
    private int points = 0;
    private int budget = 500;
    private String myTeamName = "Garuda Audio FC";
    private String selectedFormation = "4-3-3";

    private final List<Player> mySquad = new ArrayList<>();
    private final List<RivalTeam> rivalTeams = new ArrayList<>();
    private final Random random = new Random();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private TextView tvStatus;
    private TextView tvCommentary;
    private Button btnPlayMatch;
    private Button btnRepeatCommentary;
    private Button btnFormation;
    private Button btnCustomizeTeam;
    private Button btnCustomizeSquad;
    private Button btnTransferMarket;
    private Button btnVoiceSettings;
    private Button btnSaveAndReset;

    private TextToSpeech tts;
    private boolean isTtsReady = false;
    private final List<TextToSpeech.Voice> availableVoices = new ArrayList<>();
    private final List<String> voiceLabels = new ArrayList<>();
    private String savedVoiceName = "";
    private int selectedVoiceIndex = 0;
    private float speechRate = 1.0f;
    private float speechPitch = 1.0f;

    private SoundPool soundPool;
    private int soundCrowd = 0;
    private int soundKick = 0;
    private int soundFall = 0;
    private int soundWhistle = 0;
    private boolean useToneFallback = false;
    private ToneGenerator toneGenerator;

    private String lastCommentary = "Selamat datang di Audio Sepak Bola Karier 20 Musim.";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        try {
            loadOrInitGameData();
            buildProgrammaticUI();
            refreshStatusText();
            initAudioAndNarratorSafe();
            speakAndShow(lastCommentary, false);
        } catch (Throwable t) {
            showFatalFallbackScreen(t);
        }
    }

    private void showFatalFallbackScreen(Throwable t) {
        try {
            TextView errView = new TextView(this);
            errView.setPadding(36, 36, 36, 36);
            errView.setTextSize(16f);
            errView.setTextColor(Color.WHITE);
            errView.setBackgroundColor(Color.parseColor("#101418"));
            errView.setText("Kendala awal:\n" + t.getClass().getSimpleName() + ": " + t.getMessage());
            setContentView(errView);
        } catch (Throwable ignored) {
        }
    }

    private void loadOrInitGameData() {
        try {
            SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
            String jsonStr = prefs.getString(KEY_SAVE_JSON, null);
            if (jsonStr != null && !jsonStr.trim().isEmpty()) {
                parseStateFromJson(jsonStr);
                if (!mySquad.isEmpty() && !rivalTeams.isEmpty()) {
                    return;
                }
            }
        } catch (Throwable ignored) {
        }
        initDefaultGameData();
        saveGameProgress();
    }

    private void initDefaultGameData() {
        currentSeason = 1;
        currentMatch = 1;
        points = 0;
        budget = 500;
        myTeamName = "Garuda Audio FC";
        selectedFormation = "4-3-3";

        mySquad.clear();
        mySquad.add(new Player("p1", "Raka Pratama", "GK", 76, 120));
        mySquad.add(new Player("p2", "Bima Saputra", "DEF", 75, 110));
        mySquad.add(new Player("p3", "Dito Wijaya", "MID", 78, 150));
        mySquad.add(new Player("p4", "Aldo Kurniawan", "FWD", 80, 180));
        mySquad.add(new Player("p5", "Nadia Putri", "MID", 74, 100));

        rivalTeams.clear();
        RivalTeam t1 = new RivalTeam("Nusantara United", 74);
        t1.players.add(new Player("r1", "Fajar Hidayat", "FWD", 79, 170));
        t1.players.add(new Player("r2", "Gilang Ramadhan", "MID", 76, 130));
        t1.players.add(new Player("r3", "Taufik Akbar", "DEF", 75, 120));

        RivalTeam t2 = new RivalTeam("Cakrawala City", 78);
        t2.players.add(new Player("r4", "Kevin Santoso", "FWD", 82, 220));
        t2.players.add(new Player("r5", "Rizal Hakim", "GK", 78, 140));
        t2.players.add(new Player("r6", "Sinta Maharani", "MID", 80, 190));

        RivalTeam t3 = new RivalTeam("Merdeka Sporting", 82);
        t3.players.add(new Player("r7", "Hendra Gunawan", "FWD", 84, 250));
        t3.players.add(new Player("r8", "Yoga Permana", "DEF", 81, 200));

        rivalTeams.add(t1);
        rivalTeams.add(t2);
        rivalTeams.add(t3);
    }

    private void saveGameProgress() {
        try {
            JSONObject root = new JSONObject();
            root.put("currentSeason", currentSeason);
            root.put("currentMatch", currentMatch);
            root.put("points", points);
            root.put("budget", budget);
            root.put("myTeamName", myTeamName);
            root.put("selectedFormation", selectedFormation);
            root.put("savedVoiceName", savedVoiceName);
            root.put("speechRate", speechRate);
            root.put("speechPitch", speechPitch);

            JSONArray squadArr = new JSONArray();
            for (Player p : mySquad) {
                squadArr.put(p.toJson());
            }
            root.put("mySquad", squadArr);

            JSONArray rivalsArr = new JSONArray();
            for (RivalTeam rt : rivalTeams) {
                rivalsArr.put(rt.toJson());
            }
            root.put("rivalTeams", rivalsArr);

            SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
            prefs.edit().putString(KEY_SAVE_JSON, root.toString()).apply();
        } catch (Throwable ignored) {
        }
    }

    private void parseStateFromJson(String jsonStr) throws JSONException {
        JSONObject root = new JSONObject(jsonStr);
        currentSeason = Math.max(1, root.optInt("currentSeason", 1));
        currentMatch = Math.max(1, Math.min(MATCHES_PER_SEASON, root.optInt("currentMatch", 1)));
        points = Math.max(0, root.optInt("points", 0));
        budget = Math.max(0, root.optInt("budget", 500));
        myTeamName = root.optString("myTeamName", "Garuda Audio FC");
        selectedFormation = root.optString("selectedFormation", "4-3-3");
        savedVoiceName = root.optString("savedVoiceName", "");
        speechRate = (float) root.optDouble("speechRate", 1.0);
        speechPitch = (float) root.optDouble("speechPitch", 1.0);

        mySquad.clear();
        JSONArray squadArr = root.optJSONArray("mySquad");
        if (squadArr != null) {
            for (int i = 0; i < squadArr.length(); i++) {
                JSONObject obj = squadArr.optJSONObject(i);
                if (obj != null) {
                    mySquad.add(Player.fromJson(obj));
                }
            }
        }

        rivalTeams.clear();
        JSONArray rivalsArr = root.optJSONArray("rivalTeams");
        if (rivalsArr != null) {
            for (int i = 0; i < rivalsArr.length(); i++) {
                JSONObject obj = rivalsArr.optJSONObject(i);
                if (obj != null) {
                    rivalTeams.add(RivalTeam.fromJson(obj));
                }
            }
        }
    }

    private void initAudioAndNarratorSafe() {
        try {
            AudioAttributes attrs = new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build();

            soundPool = new SoundPool.Builder()
                    .setMaxStreams(6)
                    .setAudioAttributes(attrs)
                    .build();

            soundCrowd = loadRawSoundSafe("crowd");
            soundKick = loadRawSoundSafe("kick");
            soundFall = loadRawSoundSafe("fall");
            soundWhistle = loadRawSoundSafe("whistle");

            if (soundCrowd == 0 && soundKick == 0 && soundFall == 0 && soundWhistle == 0) {
                initToneFallbackSafe();
            }
        } catch (Throwable ignored) {
            initToneFallbackSafe();
        }

        try {
            tts = new TextToSpeech(this, status -> {
                if (status == TextToSpeech.SUCCESS) {
                    isTtsReady = true;
                    loadAvailableVoicesSafe();
                    restoreSavedVoiceSelection();
                    applyVoiceSettingsSafe();
                    if (lastCommentary != null && !lastCommentary.isEmpty()) {
                        speakAndShow(lastCommentary, false);
                    }
                }
            });
        } catch (Throwable ignored) {
            isTtsReady = false;
        }
    }

    private void initToneFallbackSafe() {
        try {
            useToneFallback = true;
            toneGenerator = new ToneGenerator(AudioManager.STREAM_MUSIC, 80);
        } catch (Throwable ignored) {
            useToneFallback = false;
            toneGenerator = null;
        }
    }

    private int loadRawSoundSafe(String resName) {
        try {
            if (soundPool == null) return 0;
            int resId = getResources().getIdentifier(resName, "raw", getPackageName());
            if (resId != 0) {
                return soundPool.load(this, resId, 1);
            }
        } catch (Throwable ignored) {
        }
        return 0;
    }

    private void loadAvailableVoicesSafe() {
        availableVoices.clear();
        voiceLabels.clear();
        try {
            if (tts == null || tts.getVoices() == null) return;

            for (TextToSpeech.Voice v : tts.getVoices()) {
                if (v != null && v.getLocale() != null) {
                    String lang = v.getLocale().getLanguage();
                    if ("id".equalsIgnoreCase(lang) || "in".equalsIgnoreCase(lang) || "en".equalsIgnoreCase(lang)) {
                        availableVoices.add(v);
                        voiceLabels.add(v.getName() + " (" + v.getLocale().toDisplayName() + ")");
                    }
                }
            }

            if (availableVoices.isEmpty()) {
                for (TextToSpeech.Voice v : tts.getVoices()) {
                    if (v != null) {
                        availableVoices.add(v);
                        voiceLabels.add(v.getName());
                    }
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private void restoreSavedVoiceSelection() {
        if (savedVoiceName == null || savedVoiceName.isEmpty() || availableVoices.isEmpty()) {
            selectedVoiceIndex = 0;
            return;
        }
        for (int i = 0; i < availableVoices.size(); i++) {
            if (savedVoiceName.equals(availableVoices.get(i).getName())) {
                selectedVoiceIndex = i;
                return;
            }
        }
        selectedVoiceIndex = 0;
    }

    private void applyVoiceSettingsSafe() {
        if (!isTtsReady || tts == null) return;
        try {
            tts.setSpeechRate(speechRate);
            tts.setPitch(speechPitch);
            if (!availableVoices.isEmpty() && selectedVoiceIndex >= 0 && selectedVoiceIndex < availableVoices.size()) {
                TextToSpeech.Voice chosen = availableVoices.get(selectedVoiceIndex);
                tts.setVoice(chosen);
                savedVoiceName = chosen.getName();
            } else {
                tts.setLanguage(new Locale("id", "ID"));
            }
        } catch (Throwable ignored) {
        }
    }

    private void playSfx(String type) {
        try {
            switch (type) {
                case "crowd":
                    if (soundCrowd != 0 && soundPool != null) soundPool.play(soundCrowd, 0.9f, 0.9f, 1, 0, 1.0f);
                    else if (useToneFallback && toneGenerator != null) toneGenerator.startTone(ToneGenerator.TONE_PROP_BEEP2, 350);
                    break;
                case "kick":
                    if (soundKick != 0 && soundPool != null) soundPool.play(soundKick, 1.0f, 1.0f, 2, 0, 1.0f);
                    else if (useToneFallback && toneGenerator != null) toneGenerator.startTone(ToneGenerator.TONE_PROP_BEEP, 140);
                    break;
                case "fall":
                    if (soundFall != 0 && soundPool != null) soundPool.play(soundFall, 1.0f, 1.0f, 2, 0, 0.9f);
                    else if (useToneFallback && toneGenerator != null) toneGenerator.startTone(ToneGenerator.TONE_SUP_ERROR, 260);
                    break;
                case "whistle":
                    if (soundWhistle != 0 && soundPool != null) soundPool.play(soundWhistle, 1.0f, 1.0f, 3, 0, 1.0f);
                    else if (useToneFallback && toneGenerator != null) toneGenerator.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 300);
                    break;
            }
        } catch (Throwable ignored) {
        }
    }

    private void speakAndShow(String text, boolean queueAdd) {
        lastCommentary = text;
        if (tvCommentary != null) {
            tvCommentary.setText(text);
            tvCommentary.setContentDescription("Komentator: " + text);
            try {
                tvCommentary.announceForAccessibility(text);
            } catch (Throwable ignored) {
            }
        }
        if (isTtsReady && tts != null) {
            try {
                int mode = queueAdd ? TextToSpeech.QUEUE_ADD : TextToSpeech.QUEUE_FLUSH;
                tts.speak(text, mode, null, "utter_" + System.nanoTime());
            } catch (Throwable ignored) {
            }
        }
    }

    private void buildProgrammaticUI() {
        ScrollView scrollView = new ScrollView(this);
        scrollView.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        scrollView.setBackgroundColor(Color.parseColor("#101418"));
        scrollView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(36, 36, 36, 60);
        root.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView tvTitle = new TextView(this);
        tvTitle.setText("AUDIO SEPAK BOLA KARIER (20 MUSIM)");
        tvTitle.setTextSize(22f);
        tvTitle.setTextColor(Color.WHITE);
        tvTitle.setPadding(0, 0, 0, 20);
        tvTitle.setContentDescription("Judul: Audio Sepak Bola Karier 20 Musim");
        root.addView(tvTitle);

        tvStatus = new TextView(this);
        tvStatus.setTextSize(16f);
        tvStatus.setTextColor(Color.parseColor("#A5F3FC"));
        tvStatus.setBackgroundColor(Color.parseColor("#1E293B"));
        tvStatus.setPadding(24, 24, 24, 24);
        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        statusParams.setMargins(0, 0, 0, 20);
        tvStatus.setLayoutParams(statusParams);
        root.addView(tvStatus);

        tvCommentary = new TextView(this);
        tvCommentary.setTextSize(17f);
        tvCommentary.setTextColor(Color.parseColor("#FDE68A"));
        tvCommentary.setBackgroundColor(Color.parseColor("#1F2937"));
        tvCommentary.setPadding(24, 24, 24, 24);
        LinearLayout.LayoutParams commParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        commParams.setMargins(0, 0, 0, 24);
        tvCommentary.setLayoutParams(commParams);
        root.addView(tvCommentary);

        btnPlayMatch = createAccessibleButton("Mainkan Pertandingan Berikutnya",
                "Tombol mainkan pertandingan musim ini dengan efek suara dan narator");
        btnPlayMatch.setOnClickListener(v -> startMatchSimulation());
        root.addView(btnPlayMatch);

        btnRepeatCommentary = createAccessibleButton("Ulangi Narasi Terakhir",
                "Tombol ulangi pembacaan narasi pertandingan terakhir");
        btnRepeatCommentary.setOnClickListener(v -> speakAndShow(lastCommentary, false));
        root.addView(btnRepeatCommentary);

        btnFormation = createAccessibleButton("Atur Formasi & Posisi Tim",
                "Tombol pilih formasi tim dan cek kecocokan posisi pemain");
        btnFormation.setOnClickListener(v -> showFormationDialog());
        root.addView(btnFormation);

        btnCustomizeTeam = createAccessibleButton("Ubah Nama Tim (Kita & Lawan)",
                "Tombol ubah nama tim sendiri dan nama tim lawan");
        btnCustomizeTeam.setOnClickListener(v -> showCustomizeTeamDialog());
        root.addView(btnCustomizeTeam);

        btnCustomizeSquad = createAccessibleButton("Atur Pemain & Posisi Skuad",
                "Tombol ubah nama pemain dan pilih posisi pemain di tim sendiri");
        btnCustomizeSquad.setOnClickListener(v -> showCustomizeSquadDialog());
        root.addView(btnCustomizeSquad);

        btnTransferMarket = createAccessibleButton("Bursa Transfer (Beli & Jual Pemain)",
                "Tombol beli pemain dari tim lain beserta posisinya atau jual pemain sendiri");
        btnTransferMarket.setOnClickListener(v -> showTransferMarketDialog());
        root.addView(btnTransferMarket);

        btnVoiceSettings = createAccessibleButton("Pengaturan Suara Narator",
                "Tombol pilih suara sistem narator, kecepatan bicara, dan nada suara");
        btnVoiceSettings.setOnClickListener(v -> showVoiceSettingsDialog());
        root.addView(btnVoiceSettings);

        btnSaveAndReset = createAccessibleButton("Simpan Progres atau Reset Karier",
                "Tombol simpan progres bermain sekarang atau mulai ulang 20 musim");
        btnSaveAndReset.setOnClickListener(v -> showSaveOrResetDialog());
        root.addView(btnSaveAndReset);

        scrollView.addView(root);
        setContentView(scrollView);
    }

    private Button createAccessibleButton(String label, String contentDesc) {
        Button btn = new Button(this);
        btn.setText(label);
        btn.setTextSize(16f);
        btn.setAllCaps(false);
        btn.setTextColor(Color.WHITE);
        btn.setBackgroundColor(Color.parseColor("#0F766E"));
        btn.setPadding(24, 28, 24, 28);
        btn.setContentDescription(contentDesc);
        btn.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.setMargins(0, 0, 0, 18);
        btn.setLayoutParams(params);
        return btn;
    }

    private void refreshStatusText() {
        String summary = "Musim " + currentSeason + " dari " + TOTAL_SEASONS
                + " | Pertandingan " + currentMatch + " dari " + MATCHES_PER_SEASON
                + "\nTim: " + myTeamName + " | Formasi: " + selectedFormation
                + "\nPoin: " + points + " | Kas: " + budget + " ribu | Pemain: " + mySquad.size();
        tvStatus.setText(summary);
        tvStatus.setContentDescription("Status karier: " + summary.replace("\n", ", "));
    }

    private void setControlsEnabled(boolean enabled) {
        btnPlayMatch.setEnabled(enabled);
        btnFormation.setEnabled(enabled);
        btnCustomizeTeam.setEnabled(enabled);
        btnCustomizeSquad.setEnabled(enabled);
        btnTransferMarket.setEnabled(enabled);
        btnVoiceSettings.setEnabled(enabled);
        btnSaveAndReset.setEnabled(enabled);
    }

    private int countPosition(String pos) {
        int count = 0;
        for (Player p : mySquad) {
            if (pos.equalsIgnoreCase(p.position)) {
                count++;
            }
        }
        return count;
    }

    private int calculateFormationBonus() {
        int gk = countPosition("GK");
        int def = countPosition("DEF");
        int mid = countPosition("MID");
        int fwd = countPosition("FWD");

        int bonus = 0;
        if (gk >= 1) bonus += 2;
        if ("4-3-3".equals(selectedFormation) || "4-4-2".equals(selectedFormation)) {
            if (def >= 2) bonus += 2;
            if (mid >= 2) bonus += 2;
            if (fwd >= 1) bonus += 2;
        } else if ("3-5-2".equals(selectedFormation)) {
            if (def >= 1) bonus += 2;
            if (mid >= 2) bonus += 3;
            if (fwd >= 1) bonus += 2;
        }
        return bonus;
    }

    private String describeSquadPositionSummary() {
        return "Komposisi skuad: GK " + countPosition("GK")
                + ", DEF " + countPosition("DEF")
                + ", MID " + countPosition("MID")
                + ", FWD " + countPosition("FWD")
                + ". Bonus formasi " + selectedFormation + ": +" + calculateFormationBonus() + ".";
    }

    private void showFormationDialog() {
        final Spinner spFormation = new Spinner(this);
        spFormation.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, FORMATIONS));
        int idx = Math.max(0, Arrays.asList(FORMATIONS).indexOf(selectedFormation));
        spFormation.setSelection(idx);
        spFormation.setContentDescription("Pilih formasi tim");

        TextView info = new TextView(this);
        info.setPadding(32, 20, 32, 10);
        info.setText(describeSquadPositionSummary());

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(32, 20, 32, 10);
        layout.addView(spFormation);
        layout.addView(info);

        new AlertDialog.Builder(this)
                .setTitle("Pengaturan Formasi (" + selectedFormation + ")")
                .setView(layout)
                .setPositiveButton("Simpan Formasi", (d, w) -> {
                    selectedFormation = FORMATIONS[spFormation.getSelectedItemPosition()];
                    saveGameProgress();
                    refreshStatusText();
                    speakAndShow("Formasi disimpan menjadi " + selectedFormation + ". " + describeSquadPositionSummary(), false);
                })
                .setNeutralButton("Bacakan Posisi", (d, w) -> speakAndShow(describeSquadPositionSummary(), false))
                .setNegativeButton("Batal", null)
                .show();
    }

    private void startMatchSimulation() {
        if (currentSeason > TOTAL_SEASONS) {
            speakAndShow("Seluruh 20 musim karier telah selesai. Gunakan menu reset karier jika ingin bermain lagi.", false);
            return;
        }

        if (mySquad.isEmpty() || rivalTeams.isEmpty()) {
            speakAndShow("Data skuad atau tim lawan belum siap.", false);
            return;
        }

        setControlsEnabled(false);
        RivalTeam rival = rivalTeams.get((currentMatch - 1) % rivalTeams.size());

        int myAvg = calculateMySquadRating() + calculateFormationBonus();
        int rivalAvg = rival.strength;

        final int[] myGoals = {0};
        final int[] rivalGoals = {0};

        playSfx("whistle");
        speakAndShow("Peluit kick-off! Musim " + currentSeason + ", laga " + currentMatch
                + ": " + myTeamName + " formasi " + selectedFormation + " melawan " + rival.name + ".", false);
        playSfx("crowd");

        mainHandler.postDelayed(() -> {
            if (mySquad.isEmpty()) return;
            Player shooter = mySquad.get(random.nextInt(mySquad.size()));
            playSfx("kick");
            if (random.nextInt(100) < Math.max(25, Math.min(78, 50 + (myAvg - rivalAvg)))) {
                myGoals[0]++;
                playSfx("crowd");
                speakAndShow("Gol untuk " + myTeamName + "! Tendangan keras " + shooter.name
                        + " (" + shooter.position + ") membobol gawang " + rival.name + ".", false);
            } else {
                speakAndShow("Tendangan " + shooter.name + " ditepis atau melenceng dari gawang " + rival.name + ".", false);
            }
        }, 2600);

        mainHandler.postDelayed(() -> {
            if (mySquad.isEmpty()) return;
            Player duelPlayer = mySquad.get(random.nextInt(mySquad.size()));
            playSfx("fall");
            playSfx("whistle");
            speakAndShow("Benturan keras! " + duelPlayer.name + " terjatuh di lapangan dan wasit meniup peluit.", false);
        }, 5600);

        mainHandler.postDelayed(() -> {
            if (random.nextInt(100) < Math.max(20, Math.min(70, 45 + (rivalAvg - myAvg)))) {
                rivalGoals[0]++;
                playSfx("kick");
                playSfx("fall");
                speakAndShow(rival.name + " mencetak gol balasan ke gawang " + myTeamName + ".", false);
            } else {
                playSfx("kick");
                speakAndShow("Serangan " + rival.name + " berhasil digagalkan pertahanan " + myTeamName + ".", false);
            }
        }, 8400);

        mainHandler.postDelayed(() -> {
            playSfx("whistle");
            String outcomeText;
            if (myGoals[0] > rivalGoals[0]) {
                points += 3;
                budget += 80;
                outcomeText = "Menang! Skor akhir " + myTeamName + " " + myGoals[0] + " - " + rivalGoals[0]
                        + " " + rival.name + ". Tambah 3 poin dan bonus 80 ribu.";
                playSfx("crowd");
            } else if (myGoals[0] == rivalGoals[0]) {
                points += 1;
                budget += 40;
                outcomeText = "Seri! Skor akhir " + myTeamName + " " + myGoals[0] + " - " + rivalGoals[0]
                        + " " + rival.name + ". Tambah 1 poin dan 40 ribu.";
            } else {
                budget += 20;
                outcomeText = "Kalah. Skor akhir " + myTeamName + " " + myGoals[0] + " - " + rivalGoals[0]
                        + " " + rival.name + ". Kas mendapat 20 ribu.";
            }

            advanceMatchCounter();
            saveGameProgress();
            refreshStatusText();
            speakAndShow(outcomeText + " Progres telah disimpan.", false);
            setControlsEnabled(true);
        }, 11200);
    }

    private int calculateMySquadRating() {
        int sum = 0;
        for (Player p : mySquad) sum += p.rating;
        return mySquad.isEmpty() ? 70 : sum / mySquad.size();
    }

    private void advanceMatchCounter() {
        currentMatch++;
        if (currentMatch > MATCHES_PER_SEASON) {
            currentMatch = 1;
            currentSeason++;
            if (currentSeason <= TOTAL_SEASONS) {
                points = 0;
                budget += 150;
            }
        }
    }

    private void showCustomizeTeamDialog() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(32, 20, 32, 10);

        final EditText etMyTeam = new EditText(this);
        etMyTeam.setHint("Nama tim Anda");
        etMyTeam.setText(myTeamName);
        etMyTeam.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        etMyTeam.setContentDescription("Kolom nama tim Anda");
        layout.addView(etMyTeam);

        String[] rivalNames = new String[rivalTeams.size()];
        for (int i = 0; i < rivalTeams.size(); i++) {
            rivalNames[i] = rivalTeams.get(i).name;
        }

        final Spinner spRival = new Spinner(this);
        spRival.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, rivalNames));
        spRival.setContentDescription("Pilih tim lawan yang ingin diubah namanya");
        layout.addView(spRival);

        final EditText etRivalNew = new EditText(this);
        etRivalNew.setHint("Nama baru tim lawan");
        etRivalNew.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        etRivalNew.setContentDescription("Kolom nama baru tim lawan");
        layout.addView(etRivalNew);

        new AlertDialog.Builder(this)
                .setTitle("Kustomisasi Nama Tim")
                .setView(layout)
                .setPositiveButton("Simpan", (d, w) -> {
                    String newMy = etMyTeam.getText().toString().trim();
                    if (!newMy.isEmpty()) myTeamName = newMy;

                    int idx = spRival.getSelectedItemPosition();
                    String newRival = etRivalNew.getText().toString().trim();
                    if (idx >= 0 && idx < rivalTeams.size() && !newRival.isEmpty()) {
                        rivalTeams.get(idx).name = newRival;
                    }
                    saveGameProgress();
                    refreshStatusText();
                    speakAndShow("Nama tim disimpan. Tim Anda: " + myTeamName + ".", false);
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    private void showCustomizeSquadDialog() {
        if (mySquad.isEmpty()) {
            speakAndShow("Tidak ada pemain di skuad Anda.", false);
            return;
        }

        String[] items = new String[mySquad.size()];
        for (int i = 0; i < mySquad.size(); i++) {
            items[i] = mySquad.get(i).describe();
        }

        new AlertDialog.Builder(this)
                .setTitle("Pilih Pemain Skuad")
                .setItems(items, (dialog, which) -> showEditSinglePlayerDialog(mySquad.get(which)))
                .setNegativeButton("Tutup", null)
                .show();
    }

    private void showEditSinglePlayerDialog(Player player) {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(32, 20, 32, 10);

        final EditText etName = new EditText(this);
        etName.setText(player.name);
        etName.setHint("Nama pemain");
        etName.setContentDescription("Nama pemain");
        layout.addView(etName);

        final Spinner spPos = new Spinner(this);
        spPos.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, POSITIONS));
        int posIdx = Math.max(0, Arrays.asList(POSITIONS).indexOf(player.position));
        spPos.setSelection(posIdx);
        spPos.setContentDescription("Pilihan posisi pemain");
        layout.addView(spPos);

        new AlertDialog.Builder(this)
                .setTitle("Ubah Pemain")
                .setView(layout)
                .setPositiveButton("Simpan", (d, w) -> {
                    String n = etName.getText().toString().trim();
                    if (!n.isEmpty()) player.name = n;
                    player.position = POSITIONS[spPos.getSelectedItemPosition()];
                    saveGameProgress();
                    refreshStatusText();
                    speakAndShow("Pemain disimpan: " + player.describe(), false);
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    private void showTransferMarketDialog() {
        String[] options = {"Beli Pemain dari Tim Lain", "Jual Pemain dari Skuad Sendiri"};
        new AlertDialog.Builder(this)
                .setTitle("Bursa Transfer (Kas: " + budget + " ribu)")
                .setItems(options, (dialog, which) -> {
                    if (which == 0) showBuyPlayerDialog();
                    else showSellPlayerDialog();
                })
                .setNegativeButton("Tutup", null)
                .show();
    }

    private void showBuyPlayerDialog() {
        List<RivalTeam> sourceTeams = new ArrayList<>();
        List<Player> marketPlayers = new ArrayList<>();
        List<String> labels = new ArrayList<>();

        for (RivalTeam rt : rivalTeams) {
            for (Player p : rt.players) {
                sourceTeams.add(rt);
                marketPlayers.add(p);
                labels.add(p.name + " | Posisi " + p.position + " | Klub " + rt.name
                        + " | Rating " + p.rating + " | Harga " + p.value + " ribu");
            }
        }

        if (marketPlayers.isEmpty()) {
            speakAndShow("Belum ada pemain tersedia di klub lawan.", false);
            return;
        }

        new AlertDialog.Builder(this)
                .setTitle("Beli Pemain (Kas: " + budget + " ribu)")
                .setItems(labels.toArray(new String[0]), (d, idx) -> {
                    Player chosen = marketPlayers.get(idx);
                    RivalTeam fromTeam = sourceTeams.get(idx);
                    if (budget < chosen.value) {
                        speakAndShow("Kas tidak cukup untuk membeli " + chosen.name + ". Harga " + chosen.value + " ribu.", false);
                        return;
                    }
                    budget -= chosen.value;
                    fromTeam.players.remove(chosen);
                    mySquad.add(chosen);
                    saveGameProgress();
                    refreshStatusText();
                    speakAndShow("Berhasil membeli " + chosen.name + ", posisi " + chosen.position
                            + " dari " + fromTeam.name + ". Sisa kas " + budget + " ribu. Progres tersimpan.", false);
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    private void showSellPlayerDialog() {
        if (mySquad.size() <= 1) {
            speakAndShow("Minimal sisakan 1 pemain di skuad Anda.", false);
            return;
        }

        String[] labels = new String[mySquad.size()];
        for (int i = 0; i < mySquad.size(); i++) {
            Player p = mySquad.get(i);
            int sellPrice = Math.max(30, (int) (p.value * 0.8f));
            labels[i] = p.name + " | Posisi " + p.position + " | Harga jual " + sellPrice + " ribu";
        }

        new AlertDialog.Builder(this)
                .setTitle("Jual Pemain Skuad")
                .setItems(labels, (d, idx) -> {
                    Player sold = mySquad.remove(idx);
                    int sellPrice = Math.max(30, (int) (sold.value * 0.8f));
                    budget += sellPrice;
                    saveGameProgress();
                    refreshStatusText();
                    speakAndShow("Pemain " + sold.name + " (" + sold.position + ") terjual seharga "
                            + sellPrice + " ribu. Kas sekarang " + budget + " ribu. Progres tersimpan.", false);
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    private void showVoiceSettingsDialog() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(32, 20, 32, 10);

        final Spinner spVoice = new Spinner(this);
        String[] choices = voiceLabels.isEmpty() ? new String[]{"Suara Default Sistem"} : voiceLabels.toArray(new String[0]);
        spVoice.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, choices));
        if (!voiceLabels.isEmpty() && selectedVoiceIndex < voiceLabels.size()) {
            spVoice.setSelection(selectedVoiceIndex);
        }
        spVoice.setContentDescription("Pilih suara narator dari sistem perangkat");
        layout.addView(spVoice);

        TextView tvRateLabel = new TextView(this);
        tvRateLabel.setText("Kecepatan bicara (0.5x - 2.0x)");
        layout.addView(tvRateLabel);

        final SeekBar sbRate = new SeekBar(this);
        sbRate.setMax(150);
        sbRate.setProgress((int) ((speechRate - 0.5f) * 100));
        sbRate.setContentDescription("Penggeser kecepatan suara narator");
        layout.addView(sbRate);

        TextView tvPitchLabel = new TextView(this);
        tvPitchLabel.setText("Nada suara (0.6x - 1.6x)");
        layout.addView(tvPitchLabel);

        final SeekBar sbPitch = new SeekBar(this);
        sbPitch.setMax(100);
        sbPitch.setProgress((int) ((speechPitch - 0.6f) * 100));
        sbPitch.setContentDescription("Penggeser nada suara narator");
        layout.addView(sbPitch);

        new AlertDialog.Builder(this)
                .setTitle("Pengaturan Suara Narator")
                .setView(layout)
                .setPositiveButton("Terapkan & Simpan", (d, w) -> {
                    selectedVoiceIndex = spVoice.getSelectedItemPosition();
                    speechRate = 0.5f + (sbRate.getProgress() / 100f);
                    speechPitch = 0.6f + (sbPitch.getProgress() / 100f);
                    applyVoiceSettingsSafe();
                    saveGameProgress();
                    speakAndShow("Pengaturan suara narator disimpan. Siap memandu pertandingan Anda.", false);
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    private void showSaveOrResetDialog() {
        String[] actions = {"Simpan Progres Sekarang", "Reset Karier (Mulai dari Musim 1)"};
        new AlertDialog.Builder(this)
                .setTitle("Progres Karier")
                .setItems(actions, (dialog, which) -> {
                    if (which == 0) {
                        saveGameProgress();
                        speakAndShow("Progres musim " + currentSeason + " pertandingan " + currentMatch + " telah disimpan.", false);
                    } else {
                        initDefaultGameData();
                        saveGameProgress();
                        refreshStatusText();
                        speakAndShow("Karier direset ke musim 1 pertandingan 1 dengan formasi " + selectedFormation + ".", false);
                    }
                })
                .setNegativeButton("Tutup", null)
                .show();
    }

    @Override
    protected void onPause() {
        super.onPause();
        saveGameProgress();
    }

    @Override
    protected void onDestroy() {
        saveGameProgress();
        mainHandler.removeCallbacksAndMessages(null);
        try {
            if (tts != null) {
                tts.stop();
                tts.shutdown();
            }
        } catch (Throwable ignored) {
        }
        try {
            if (soundPool != null) {
                soundPool.release();
            }
        } catch (Throwable ignored) {
        }
        try {
            if (toneGenerator != null) {
                toneGenerator.release();
            }
        } catch (Throwable ignored) {
        }
        super.onDestroy();
    }
}
