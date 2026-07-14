package io.ganadores.senal.player;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector;
import androidx.media3.ui.PlayerView;

import java.util.List;
import java.util.concurrent.Executors;

/**
 * Reproductor nativo ExoPlayer/Media3 para películas y episodios: calidad,
 * audio, subtítulos, relación de aspecto, velocidad, "continuar viendo"
 * automático y autoplay del siguiente episodio.
 */
public class PlayerActivity extends AppCompatActivity {

    public static List<ApiClient.Item> playlist;
    public static List<ApiClient.Episode> episodePlaylist;

    private ApiClient api;
    private ExoPlayer player;
    private DefaultTrackSelector trackSelector;
    private PlayerView playerView;
    private TextView overlayName, overlayError;
    private TextView btnQuality, btnAudio, btnSubs, btnAspect, btnSpeed;
    private View controlsBar;
    private ProgressBar spinner;

    private int index;
    private boolean episodeMode;
    private String currentPosKey;
    private String currentKind;
    private String currentId;
    private float speed = 1f;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable progressReporter = new Runnable() {
        @Override public void run() {
            reportProgressNow();
            main.postDelayed(this, 20_000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        api = new ApiClient(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        setContentView(R.layout.activity_player);

        playerView = findViewById(R.id.player_view);
        overlayName = findViewById(R.id.overlay_name);
        overlayError = findViewById(R.id.overlay_error);
        spinner = findViewById(R.id.player_spinner);
        controlsBar = findViewById(R.id.player_controls_bar);
        btnQuality = findViewById(R.id.btn_quality);
        btnAudio = findViewById(R.id.btn_audio);
        btnSubs = findViewById(R.id.btn_subs);
        btnAspect = findViewById(R.id.btn_aspect);
        btnSpeed = findViewById(R.id.btn_speed);

        episodeMode = getIntent().hasExtra("episodeIndex");
        index = episodeMode
                ? getIntent().getIntExtra("episodeIndex", 0)
                : getIntent().getIntExtra("index", 0);

        DefaultLoadControl loadControl = new DefaultLoadControl.Builder()
                .setBufferDurationsMs(8000, 30000, 1500, 3000)
                .build();

        trackSelector = new DefaultTrackSelector(this);
        player = new ExoPlayer.Builder(this).setTrackSelector(trackSelector).setLoadControl(loadControl).build();
        playerView.setPlayer(player);
        playerView.setControllerShowTimeoutMs(4000);
        playerView.setControllerVisibilityListener((PlayerView.ControllerVisibilityListener) visibility ->
                controlsBar.setVisibility(visibility));

        btnQuality.setOnClickListener(v -> PlayerControls.showQualityPicker(this, player, trackSelector));
        btnAudio.setOnClickListener(v -> PlayerControls.showAudioPicker(this, player, trackSelector));
        btnSubs.setOnClickListener(v -> PlayerControls.showSubtitlePicker(this, player, trackSelector));
        btnAspect.setOnClickListener(v -> PlayerControls.cycleAspect(playerView, playerView.getResizeMode()));
        btnSpeed.setOnClickListener(v -> {
            speed = PlayerControls.cycleSpeed(player, speed);
            btnSpeed.setText("Velocidad " + (speed == (long) speed ? (long) speed : speed) + "×");
        });

        player.addListener(new Player.Listener() {
            @Override
            public void onPlaybackStateChanged(int state) {
                spinner.setVisibility(state == Player.STATE_BUFFERING ? View.VISIBLE : View.GONE);
                if (state == Player.STATE_READY) overlayError.setVisibility(View.GONE);
                if (state == Player.STATE_ENDED && episodeMode
                        && episodePlaylist != null && index < episodePlaylist.size() - 1) {
                    clearPosition();
                    tune(index + 1);
                }
            }

            @Override
            public void onPlayerError(@androidx.annotation.NonNull PlaybackException error) {
                overlayError.setText("No se pudo reproducir este título. Intenta con otro.");
                overlayError.setVisibility(View.VISIBLE);
                spinner.setVisibility(View.GONE);
            }
        });

        tune(index);
    }

    private int listSize() {
        return episodeMode
                ? (episodePlaylist == null ? 0 : episodePlaylist.size())
                : (playlist == null ? 0 : playlist.size());
    }

    private void tune(int newIndex) {
        int size = listSize();
        if (size == 0) { finish(); return; }
        savePositionNow();
        index = ((newIndex % size) + size) % size;

        final String name;
        if (episodeMode) {
            ApiClient.Episode ep = episodePlaylist.get(index);
            name = "T" + ep.season + " E" + ep.num + " — " + ep.title;
            currentKind = "series";
            currentId = ep.id;
            currentPosKey = "ep:" + ep.id;
        } else {
            ApiClient.Item it = playlist.get(index);
            name = it.name;
            currentKind = it.kind;
            currentId = it.id;
            currentPosKey = ApiClient.Item.MOVIE.equals(it.kind) ? ("mov:" + it.id) : null;
        }

        overlayName.setText(name);
        overlayName.setVisibility(View.VISIBLE);
        overlayError.setVisibility(View.GONE);
        spinner.setVisibility(View.VISIBLE);
        main.postDelayed(() -> overlayName.setVisibility(View.GONE), 4000);

        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                final String url = api.resolvePlayUrl(currentKind, currentId);
                final long resumeAt = currentPosKey != null ? api.getPosition(currentPosKey) : 0;

                main.post(() -> {
                    player.setMediaItem(MediaItem.fromUri(url));
                    player.prepare();
                    if (resumeAt > 0) player.seekTo(resumeAt);
                    player.setPlayWhenReady(true);
                });
            } catch (Exception e) {
                main.post(() -> {
                    overlayError.setText("No se pudo obtener el contenido: " + e.getMessage());
                    overlayError.setVisibility(View.VISIBLE);
                    spinner.setVisibility(View.GONE);
                });
            }
        });
    }

    private void savePositionNow() {
        if (player != null && currentPosKey != null) {
            api.savePosition(currentPosKey, player.getCurrentPosition(), player.getDuration());
        }
        reportProgressNow();
    }

    private void reportProgressNow() {
        if (player == null || currentId == null) return;
        long pos = player.getCurrentPosition();
        long dur = player.getDuration();
        if (dur > 0 && pos > 0) {
            Executors.newSingleThreadExecutor().execute(() -> api.reportProgress(currentKind, currentId, pos, dur));
        }
    }

    private void clearPosition() {
        if (currentPosKey != null) api.savePosition(currentPosKey, Long.MAX_VALUE, 1);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_MEDIA_NEXT:
                if (episodeMode) { tune(index + 1); return true; }
                break;
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS:
                if (episodeMode) { tune(index - 1); return true; }
                break;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                if (!playerView.isControllerFullyVisible()) {
                    playerView.showController();
                    return true;
                }
                break;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    protected void onResume() {
        super.onResume();
        main.postDelayed(progressReporter, 20_000);
    }

    @Override
    protected void onPause() {
        main.removeCallbacks(progressReporter);
        savePositionNow();
        super.onPause();
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (player != null) player.pause();
    }

    @Override
    protected void onDestroy() {
        main.removeCallbacks(progressReporter);
        savePositionNow();
        if (player != null) { player.release(); player = null; }
        super.onDestroy();
    }
}
