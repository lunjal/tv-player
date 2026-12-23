package com.lunjal.tvplayer;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.view.Gravity;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.SeekBar;
import android.widget.TextView;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity implements SurfaceHolder.Callback {

    private SurfaceView surfaceView;
    private SurfaceHolder surfaceHolder;
    private MediaPlayer mediaPlayer;
    private FrameLayout rootLayout;
    private LinearLayout controlsBar, browserLayout;
    private ListView fileListView;
    private TextView pathText, titleText, timeText;
    private Button btnPlay, btnAudio, btnRatio, btnBrowse;
    private SeekBar seekBar;

    private File currentDir;
    private List<File> currentFiles = new ArrayList<>();
    private String currentVideoPath = null;
    private boolean isPrepared = false;
    private boolean isSeeking = false;
    private int ratioMode = 0; // 0=Fit, 1=Crop, 2=16:9, 3=4:3, 4=Stretch
    private int videoWidth = 0, videoHeight = 0;
    private int currentAudioTrackIndex = -1;

    private final Handler handler = new Handler();
    private final Runnable updateSeekRunnable = new Runnable() {
        @Override
        public void run() {
            if (mediaPlayer != null && isPrepared && !isSeeking) {
                try {
                    int pos = mediaPlayer.getCurrentPosition();
                    int dur = mediaPlayer.getDuration();
                    if (dur > 0) {
                        seekBar.setMax(dur);
                        seekBar.setProgress(pos);
                        timeText.setText(formatTime(pos) + " / " + formatTime(dur));
                    }
                } catch (Exception ignored) {}
            }
            handler.postDelayed(this, 500);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN,
                WindowManager.LayoutParams.FLAG_FULLSCREEN);

        buildUi();
        openBrowser(findStartDirectory());
    }

    private void buildUi() {
        rootLayout = new FrameLayout(this);
        rootLayout.setBackgroundColor(Color.BLACK);

        surfaceView = new SurfaceView(this);
        surfaceHolder = surfaceView.getHolder();
        surfaceHolder.addCallback(this);
        rootLayout.addView(surfaceView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.CENTER));

        // Top title bar
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setBackgroundColor(0xAA000000);
        topBar.setPadding(16, 10, 16, 10);

        btnBrowse = makeButton("Files");
        btnBrowse.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleBrowser(true);
            }
        });
        topBar.addView(btnBrowse);

        titleText = new TextView(this);
        titleText.setTextColor(Color.WHITE);
        titleText.setTextSize(15f);
        titleText.setSingleLine(true);
        titleText.setPadding(16, 0, 0, 0);
        titleText.setGravity(Gravity.CENTER_VERTICAL);
        topBar.addView(titleText);

        FrameLayout.LayoutParams topLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP);
        rootLayout.addView(topBar, topLp);

        // Bottom controls bar
        controlsBar = new LinearLayout(this);
        controlsBar.setOrientation(LinearLayout.VERTICAL);
        controlsBar.setBackgroundColor(0xCC000000);
        controlsBar.setPadding(16, 10, 16, 12);

        LinearLayout seekRow = new LinearLayout(this);
        seekRow.setOrientation(LinearLayout.HORIZONTAL);
        seekRow.setGravity(Gravity.CENTER_VERTICAL);

        seekBar = new SeekBar(this);
        LinearLayout.LayoutParams seekLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        seekRow.addView(seekBar, seekLp);

        timeText = new TextView(this);
        timeText.setTextColor(Color.WHITE);
        timeText.setText("00:00 / 00:00");
        timeText.setPadding(12, 0, 0, 0);
        seekRow.addView(timeText);
        controlsBar.addView(seekRow);

        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser && mediaPlayer != null && isPrepared) {
                    mediaPlayer.seekTo(progress);
                }
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) { isSeeking = true; }
            @Override public void onStopTrackingTouch(SeekBar seekBar) { isSeeking = false; }
        });

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.CENTER);
        btnRow.setPadding(0, 8, 0, 0);

        btnPlay = makeButton("Play");
        btnPlay.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                togglePlayPause();
            }
        });

        btnAudio = makeButton("Audio");
        btnAudio.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showAudioTrackDialog();
            }
        });

        btnRatio = makeButton("Ratio: Fit");
        btnRatio.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                cycleAspectRatio();
            }
        });

        btnRow.addView(btnPlay);
        btnRow.addView(spacer());
        btnRow.addView(btnAudio);
        btnRow.addView(spacer());
        btnRow.addView(btnRatio);
        controlsBar.addView(btnRow);

        FrameLayout.LayoutParams botLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        rootLayout.addView(controlsBar, botLp);

        // File browser overlay
        browserLayout = new LinearLayout(this);
        browserLayout.setOrientation(LinearLayout.VERTICAL);
        browserLayout.setBackgroundColor(0xF2121212);
        browserLayout.setPadding(20, 20, 20, 20);

        pathText = new TextView(this);
        pathText.setTextColor(Color.WHITE);
        pathText.setTextSize(15f);
        pathText.setPadding(0, 0, 0, 12);
        browserLayout.addView(pathText);

        fileListView = new ListView(this);
        fileListView.setOnItemClickListener(new android.widget.AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(android.widget.AdapterView<?> parent, View view, int position, long id) {
                File clicked = currentFiles.get(position);
                if (clicked == null) {
                    File parentDir = currentDir.getParentFile();
                    if (parentDir != null) openBrowser(parentDir);
                } else if (clicked.isDirectory()) {
                    openBrowser(clicked);
                } else {
                    playFile(clicked);
                }
            }
        });
        browserLayout.addView(fileListView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        rootLayout.addView(browserLayout, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        setContentView(rootLayout);
    }

    private Button makeButton(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextColor(Color.WHITE);
        b.setBackgroundColor(0xFF2A2A2A);
        b.setPadding(24, 10, 24, 10);
        return b;
    }

    private View spacer() {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(16, 1));
        return v;
    }

    private File findStartDirectory() {
        File storageRoot = new File("/storage");
        if (storageRoot.exists() && storageRoot.isDirectory()) {
            File[] entries = storageRoot.listFiles();
            if (entries != null) {
                for (File f : entries) {
                    String name = f.getName().toLowerCase(Locale.US);
                    if ((name.contains("usb") || name.contains("sda") || name.contains("udisk")) && f.isDirectory()) {
                        return f;
                    }
                }
            }
        }
        return Environment.getExternalStorageDirectory();
    }

    private void openBrowser(File dir) {
        if (dir == null || !dir.exists()) return;
        currentDir = dir;
        pathText.setText(dir.getAbsolutePath());

        List<String> names = new ArrayList<>();
        currentFiles.clear();

        if (dir.getParentFile() != null) {
            currentFiles.add(null);
            names.add("[..] Up");
        }

        File[] list = dir.listFiles();
        if (list != null) {
            List<File> sorted = new ArrayList<>(Arrays.asList(list));
            Collections.sort(sorted, new Comparator<File>() {
                @Override
                public int compare(File a, File b) {
                    if (a.isDirectory() != b.isDirectory()) return a.isDirectory() ? -1 : 1;
                    return a.getName().compareToIgnoreCase(b.getName());
                }
            });
            for (File f : sorted) {
                if (f.isDirectory() || isMediaFile(f.getName())) {
                    currentFiles.add(f);
                    names.add(f.isDirectory() ? "[DIR] " + f.getName() : f.getName());
                }
            }
        }

        ArrayAdapter<String> adapter = new ArrayAdapter<String>(this, android.R.layout.simple_list_item_1, names) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                TextView tv = (TextView) super.getView(position, convertView, parent);
                tv.setTextColor(Color.WHITE);
                return tv;
            }
        };
        fileListView.setAdapter(adapter);
    }

    private boolean isMediaFile(String name) {
        String lower = name.toLowerCase(Locale.US);
        return lower.endsWith(".mp4") || lower.endsWith(".mkv") || lower.endsWith(".3gp")
                || lower.endsWith(".webm") || lower.endsWith(".ts") || lower.endsWith(".mp3")
                || lower.endsWith(".m4a") || lower.endsWith(".aac") || lower.endsWith(".ogg")
                || lower.endsWith(".flac") || lower.endsWith(".wav");
    }

    private void toggleBrowser(boolean show) {
        browserLayout.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    private void playFile(File file) {
        releasePlayer();
        currentVideoPath = file.getAbsolutePath();
        titleText.setText(file.getName());
        toggleBrowser(false);

        mediaPlayer = new MediaPlayer();
        try {
            mediaPlayer.setDataSource(currentVideoPath);
            mediaPlayer.setDisplay(surfaceHolder);
            mediaPlayer.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                @Override
                public void onPrepared(MediaPlayer mp) {
                    isPrepared = true;
                    videoWidth = mp.getVideoWidth();
                    videoHeight = mp.getVideoHeight();
                    applyAspectRatio();
                    mp.start();
                    btnPlay.setText("Pause");
                    handler.removeCallbacks(updateSeekRunnable);
                    handler.post(updateSeekRunnable);
                }
            });
            mediaPlayer.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override
                public void onCompletion(MediaPlayer mp) {
                    btnPlay.setText("Play");
                }
            });
            mediaPlayer.prepareAsync();
        } catch (Exception e) {
            titleText.setText("Error: " + file.getName());
        }
    }

    private void togglePlayPause() {
        if (mediaPlayer == null || !isPrepared) return;
        if (mediaPlayer.isPlaying()) {
            mediaPlayer.pause();
            btnPlay.setText("Play");
        } else {
            mediaPlayer.start();
            btnPlay.setText("Pause");
        }
    }

    private void showAudioTrackDialog() {
        if (mediaPlayer == null || !isPrepared) return;
        MediaPlayer.TrackInfo[] tracks = mediaPlayer.getTrackInfo();
        if (tracks == null) return;

        final List<Integer> indices = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        int count = 1;
        for (int i = 0; i < tracks.length; i++) {
            if (tracks[i].getTrackType() == MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO) {
                indices.add(i);
                String lang = tracks[i].getLanguage();
                labels.add("Track " + count + (lang != null && !lang.isEmpty() ? " (" + lang + ")" : ""));
                count++;
            }
        }
        if (indices.isEmpty()) return;

        new AlertDialog.Builder(this)
                .setTitle("Audio Track")
                .setItems(labels.toArray(new String[0]), new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface dialog, int which) {
                        int trackIdx = indices.get(which);
                        try {
                            mediaPlayer.selectTrack(trackIdx);
                            currentAudioTrackIndex = trackIdx;
                        } catch (Exception ignored) {}
                    }
                })
                .show();
    }

    private void cycleAspectRatio() {
        ratioMode = (ratioMode + 1) % 5;
        applyAspectRatio();
    }

    private void applyAspectRatio() {
        int parentW = rootLayout.getWidth();
        int parentH = rootLayout.getHeight();
        if (parentW == 0 || parentH == 0) return;

        int targetW = parentW;
        int targetH = parentH;
        String label = "Fit";

        if (ratioMode == 0) { // Fit
            label = "Fit";
            if (videoWidth > 0 && videoHeight > 0) {
                float vidAR = (float) videoWidth / videoHeight;
                float scrAR = (float) parentW / parentH;
                if (vidAR > scrAR) targetH = (int) (parentW / vidAR);
                else targetW = (int) (parentH * vidAR);
            }
        } else if (ratioMode == 1) { // Crop/Fill
            label = "Crop";
            if (videoWidth > 0 && videoHeight > 0) {
                float vidAR = (float) videoWidth / videoHeight;
                float scrAR = (float) parentW / parentH;
                if (vidAR < scrAR) targetH = (int) (parentW / vidAR);
                else targetW = (int) (parentH * vidAR);
            }
        } else if (ratioMode == 2) { // 16:9
            label = "16:9";
            targetH = parentW * 9 / 16;
        } else if (ratioMode == 3) { // 4:3
            label = "4:3";
            targetH = parentW * 3 / 4;
        } else { // Stretch
            label = "Stretch";
        }

        btnRatio.setText("Ratio: " + label);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(targetW, targetH, Gravity.CENTER);
        surfaceView.setLayoutParams(lp);
    }

    private String formatTime(int ms) {
        int sec = ms / 1000;
        int min = sec / 60;
        sec = sec % 60;
        return String.format(Locale.US, "%02d:%02d", min, sec);
    }

    private void releasePlayer() {
        handler.removeCallbacks(updateSeekRunnable);
        isPrepared = false;
        if (mediaPlayer != null) {
            try { mediaPlayer.release(); } catch (Exception ignored) {}
            mediaPlayer = null;
        }
    }

    @Override public void surfaceCreated(SurfaceHolder holder) {
        if (mediaPlayer != null) mediaPlayer.setDisplay(holder);
    }
    @Override public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
        applyAspectRatio();
    }
    @Override public void surfaceDestroyed(SurfaceHolder holder) {}

    @Override
    protected void onDestroy() {
        super.onDestroy();
        releasePlayer();
    }
}
