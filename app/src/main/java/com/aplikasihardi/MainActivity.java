package com.aplikasihardi;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

public class MainActivity extends Activity implements TextToSpeech.OnInitListener {

    private TextToSpeech tts;
    private ToneGenerator toneGen;
    private boolean isTtsReady = false;

    private TextView tvStatus, tvLog;
    private Button btnNarik, btnJalan, btnKlakson, btnCekInfo;

    private final int MAX_PENUMPANG = 10;
    private int uangSetoran = 0;
    private int posisiHalteIndex = 0;
    private boolean adaCalonPenumpang = false;
    private int jumlahCalonNaik = 0;
    private int tujuanCalonIndex = 0;

    private final String[] TRAYEK = {
        "Terminal Kalideres",
        "Poris Plawad",
        "Pasar Baru",
        "Tangcity Mall",
        "Cikokol",
        "Terminal Cimone"
    };

    private static class Penumpang {
        String nama;
        int tujuanIndex;
        int ongkos;
        float pitchSuara;

        Penumpang(String nama, int tujuanIndex, int ongkos, float pitchSuara) {
            this.nama = nama;
            this.tujuanIndex = tujuanIndex;
            this.ongkos = ongkos;
            this.pitchSuara = pitchSuara;
        }
    }

    private List<Penumpang> daftarPenumpang = new ArrayList<>();
    private Random random = new Random();
    private Handler handler = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        toneGen = new ToneGenerator(AudioManager.STREAM_MUSIC, 100);
        tts = new TextToSpeech(this, this);
        buatTampilanTanpaXML();
    }

    private void buatTampilanTanpaXML() {
        LinearLayout rootLayout = new LinearLayout(this);
        rootLayout.setOrientation(LinearLayout.VERTICAL);
        rootLayout.setBackgroundColor(Color.parseColor("#121212"));
        rootLayout.setPadding(32, 32, 32, 32);

        TextView tvJudul = new TextView(this);
        tvJudul.setText("AUDIO ANGKOT SIMULATOR\n(Edisi Juragan Angkot)");
        tvJudul.setTextColor(Color.parseColor("#FFD600"));
        tvJudul.setTextSize(22);
        tvJudul.setTypeface(null, Typeface.BOLD);
        tvJudul.setGravity(Gravity.CENTER);
        tvJudul.setPadding(0, 0, 0, 24);
        rootLayout.addView(tvJudul);

        tvStatus = new TextView(this);
        tvStatus.setText("Menyiapkan mesin angkot...");
        tvStatus.setTextColor(Color.WHITE);
        tvStatus.setTextSize(16);
        tvStatus.setBackgroundColor(Color.parseColor("#1E1E1E"));
        tvStatus.setPadding(24, 24, 24, 24);
        rootLayout.addView(tvStatus);

        btnJalan = buatTombol("1. GAS TERUS (Lanjut Trayek)", "#2E7D32");
        btnJalan.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                aksiJalan();
            }
        });
        rootLayout.addView(btnJalan);

        btnNarik = buatTombol("2. NGETEM / ANGKUT PENUMPANG", "#F57F17");
        btnNarik.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                aksiAngkutPenumpang();
            }
        });
        rootLayout.addView(btnNarik);

        btnKlakson = buatTombol("3. BUNYIKAN KLAKSON (Tin! Tin!)", "#1565C0");
        btnKlakson.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                aksiKlakson();
            }
        });
        rootLayout.addView(btnKlakson);

        btnCekInfo = buatTombol("4. CEK MUATAN & SETORAN BOS", "#4A148C");
        btnCekInfo.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                aksiCekInfo();
            }
        });
        rootLayout.addView(btnCekInfo);

        ScrollView scrollView = new ScrollView(this);
        LinearLayout.LayoutParams scrollParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.0f);
        scrollParams.setMargins(0, 24, 0, 0);
        scrollView.setLayoutParams(scrollParams);

        tvLog = new TextView(this);
        tvLog.setTextColor(Color.parseColor("#B0BEC5"));
        tvLog.setTextSize(14);
        scrollView.addView(tvLog);
        rootLayout.addView(scrollView);

        setContentView(rootLayout);
    }

    private Button buatTombol(String teks, String warnaHex) {
        Button btn = new Button(this);
        btn.setText(teks);
        btn.setTextColor(Color.WHITE);
        btn.setTextSize(16);
        btn.setTypeface(null, Typeface.BOLD);
        btn.setBackgroundColor(Color.parseColor(warnaHex));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        params.setMargins(0, 16, 0, 0);
        btn.setLayoutParams(params);
        btn.setPadding(20, 32, 20, 32);
        return btn;
    }

    @Override
    public void onInit(int status) {
        if (status == TextToSpeech.SUCCESS) {
            int result = tts.setLanguage(new Locale("id", "ID"));
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                tvLog.setText("Bahasa Indonesia TTS tidak didukung di HP ini, menggunakan default.");
            }
            isTtsReady = true;
            mulaiPermainan();
        } else {
            tvLog.setText("Gagal memuat Google TTS.");
        }
    }

    private void mulaiPermainan() {
        updateUI();
        suaraEfekMesin();
        String pembukaan = "Halo Bos! Selamat datang di Audio Angkot Simulator. " +
                "Saat ini angkot kita ngetem di " + TRAYEK[posisiHalteIndex] + ". " +
                "Kapasitas angkot maksimal 10 orang. Tekan tombol Gas Terus untuk mulai narik, atau bunyikan klakson!";
        naratorBicara(pembukaan, 1.0f, true);
    }

    private void aksiJalan() {
        suaraEfekMesin();
        adaCalonPenumpang = false;

        posisiHalteIndex = (posisiHalteIndex + 1) % TRAYEK.length;
        String lokasiSekarang = TRAYEK[posisiHalteIndex];

        StringBuilder narasi = new StringBuilder();
        narasi.append("Brumm... Angkot melaju menuju ").append(lokasiSekarang).append(". ");

        int turunCount = 0;
        int totalOngkosTurun = 0;
        List<Penumpang> sisaPenumpang = new ArrayList<>();

        for (Penumpang p : daftarPenumpang) {
            if (p.tujuanIndex == posisiHalteIndex) {
                turunCount++;
                totalOngkosTurun += p.ongkos;
            } else {
                sisaPenumpang.add(p);
            }
        }

        daftarPenumpang = sisaPenumpang;

        if (turunCount > 0) {
            uangSetoran += totalOngkosTurun;
            suaraEfekUang();
            narasi.append("Kiri Bang! Ada ").append(turunCount)
                  .append(" penumpang turun di ").append(lokasiSekarang)
                  .append(". Bos menerima ongkos ").append(totalOngkosTurun).append(" rupiah. ");
        }

        if (random.nextInt(100) < 80) {
            adaCalonPenumpang = true;
            jumlahCalonNaik = random.nextInt(3) + 1;
            tujuanCalonIndex = (posisiHalteIndex + random.nextInt(TRAYEK.length - 1) + 1) % TRAYEK.length;

            narasi.append("Di pinggir jalan ada ").append(jumlahCalonNaik)
                  .append(" calon penumpang melambaikan tangan mau ke arah ")
                  .append(TRAYEK[tujuanCalonIndex])
                  .append(". Tekan tombol Angkut Penumpang untuk menaikkan mereka!");
        } else {
            narasi.append("Jalanan sepi, tidak ada penumpang menunggu di sini.");
        }

        updateUI();
        naratorBicara(narasi.toString(), 1.0f, true);
    }

    private void aksiAngkutPenumpang() {
        if (!adaCalonPenumpang) {
            naratorBicara("Tidak ada calon penumpang di sini Bos. Tekan Gas Terus untuk cari penumpang di depan!", 1.0f, true);
            return;
        }

        int sisaKursi = MAX_PENUMPANG - daftarPenumpang.size();

        if (sisaKursi <= 0) {
            suaraEfekKlakson();
            naratorBicara("Waduh Bos, angkot sudah penuh sesak 10 orang! Tidak muat lagi, gas terus dulu untuk nurunin penumpang!", 0.9f, true);
            return;
        }

        int yangBisaNaik = Math.min(sisaKursi, jumlahCalonNaik);
        String[] namaAcak = {"Ibu-ibu", "Anak Sekolah", "Abang Karyawan", "Bapak-bapak", "Mahasiswa"};

        for (int i = 0; i < yangBisaNaik; i++) {
            String nama = namaAcak[random.nextInt(namaAcak.length)];
            int jarak = Math.abs(tujuanCalonIndex - posisiHalteIndex);
            if (jarak == 0) jarak = 2;
            int ongkos = jarak * 3000;
            float pitch = 0.8f + (random.nextFloat() * 0.6f);

            daftarPenumpang.add(new Penumpang(nama, tujuanCalonIndex, ongkos, pitch));
        }

        adaCalonPenumpang = false;
        updateUI();

        String pesan = "Sip! " + yangBisaNaik + " penumpang naik menuju " + TRAYEK[tujuanCalonIndex] + ". ";
        if (yangBisaNaik < jumlahCalonNaik) {
            pesan += "Sisanya tidak muat karena kursi sudah penuh 10 orang! ";
        }
        pesan += "Total penumpang sekarang " + daftarPenumpang.size() + " dari 10 kursi.";

        naratorBicara(pesan, 1.15f, true);
    }

    private void aksiKlakson() {
        suaraEfekKlakson();
        if (adaCalonPenumpang) {
            naratorBicara("Tin tin! Penumpang di pinggir jalan menoleh ke arah angkot Bos. Segera tekan tombol Angkut!", 1.05f, true);
        } else {
            naratorBicara("Tin tin! Jalanan ramai lancar Bos!", 1.0f, true);
        }
    }

    private void aksiCekInfo() {
        StringBuilder info = new StringBuilder();
        info.append("Laporan untuk Bos. Lokasi saat ini: ").append(TRAYEK[posisiHalteIndex]).append(". ");
        info.append("Total setoran terkumpul: ").append(uangSetoran).append(" rupiah. ");
        info.append("Jumlah penumpang di dalam angkot: ").append(daftarPenumpang.size()).append(" dari maksimal 10 orang. ");

        if (daftarPenumpang.isEmpty()) {
            info.append("Kursi masih kosong melompong.");
        } else {
            info.append("Rincian tujuan penumpang: ");
            for (int i = 0; i < daftarPenumpang.size(); i++) {
                Penumpang p = daftarPenumpang.get(i);
                info.append(p.nama).append(" turun di ").append(TRAYEK[p.tujuanIndex]).append(". ");
            }
        }
        naratorBicara(info.toString(), 1.0f, true);
    }

    private void updateUI() {
        String statusTeks = "LOKASI : " + TRAYEK[posisiHalteIndex] + "\n" +
                "MUATAN : " + daftarPenumpang.size() + " / " + MAX_PENUMPANG + " Penumpang\n" +
                "SETORAN: Rp " + uangSetoran;
        tvStatus.setText(statusTeks);
    }

    private void naratorBicara(String teks, float pitch, boolean flush) {
        tvLog.setText("NARATOR:\n" + teks);
        if (isTtsReady && tts != null) {
            tts.setPitch(pitch);
            tts.setSpeechRate(1.05f);
            int queueMode = flush ? TextToSpeech.QUEUE_FLUSH : TextToSpeech.QUEUE_ADD;
            tts.speak(teks, queueMode, null, "ANGKOT_TTS_ID");
        }
    }

    private void suaraEfekKlakson() {
        toneGen.startTone(ToneGenerator.TONE_DTMF_1, 150);
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                toneGen.startTone(ToneGenerator.TONE_DTMF_1, 250);
            }
        }, 200);
    }

    private void suaraEfekMesin() {
        toneGen.startTone(ToneGenerator.TONE_CDMA_LOW_L, 300);
    }

    private void suaraEfekUang() {
        toneGen.startTone(ToneGenerator.TONE_PROP_BEEP2, 200);
    }

    @Override
    protected void onDestroy() {
        if (tts != null) {
            tts.stop();
            tts.shutdown();
        }
        if (toneGen != null) {
            toneGen.release();
        }
        super.onDestroy();
    }
}
