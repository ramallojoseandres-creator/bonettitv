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
import androidx.media3.ui.PlayerView;

import java.util.List;
import java.util.concurrent.Executors;

/**
 * Reproductor nativo ExoPlayer.
 *  - TV en vivo: ARRIBA/ABAJO = zapping
 *  - Peliculas y episodios: "continuar viendo" automatico
 *  - Episodios: al terminar uno arranca el siguiente (autoplay)
 */
public class PlayerActivity extends AppCompatActivity {

    public static List<ApiClient.Item> playlist;              // live/movies
    public static List<ApiClient.Episode> episodePlaylist;    // series

    private ApiClient api;
    private ExoPlayer player;
    private PlayerView playerView;
    private TextView overlayName, overlayError;
    private ProgressBar spinner;

    private int index;
    private boolean episodeMode;
    private String currentPosKey; // clave de "continuar viendo"
    private final Handler main = new Handler(Looper.getMainLooper());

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

        episodeMode = getIntent().hasExtra("episodeIndex");
        index = episodeMode
                ? getIntent().getIntExtra("episodeIndex", 0)
                : getIntent().getIntExtra("index", 0);

        DefaultLoadControl loadControl = new DefaultLoadControl.Builder()
                .setBufferDurationsMs(8000, 30000, 1500, 3000)
                .build();

        player = new ExoPlayer.Builder(this).setLoadControl(loadControl).build();
        playerView.setPlayer(player);
        playerView.setControllerShowTimeoutMs(4000);

        player.addListener(new Player.Listener() {
            @Override
            public void onPlaybackStateChanged(int state) {
                spinner.setVisibility(state == Player.STATE_BUFFERING ? View.VISIBLE : View.GONE);
                if (state == Player.STATE_READY) overlayError.setVisibility(View.GONE);
                // Autoplay del siguiente episodio
                if (state == Player.STATE_ENDED && episodeMode
                        && episodePlaylist != null && index < episodePlaylist.size() - 1) {
                    clearPosition();
                    tune(index + 1);
                }
            }

            @Override
            public void onPlayerError(@androidx.annotation.NonNull PlaybackException error) {
                overlayError.setText(isLive()
                        ? "Canal caído o bloqueado. Sube/baja para cambiar de canal."
                        : "No se pudo reproducir este título. Intenta con otro.");
                overlayError.setVisibility(View.VISIBLE);
                spinner.setVisibility(View.GONE);
            }
        });

        tune(index);
    }

    private boolean isLive() {
        return !episodeMode && playlist != null && !playlist.isEmpty()
                && ApiClient.Item.LIVE.equals(playlist.get(0).kind);
    }

    private int listSize() {
        return episodeMode
                ? (episodePlaylist == null ? 0 : episodePlaylist.size())
                : (playlist == null ? 0 : playlist.size());
    }

    private void tune(int newIndex) {
        int size = listSize();
        if (size == 0) { finish(); return; }
        savePositionNow(); // guardar donde iba el anterior
        index = ((newIndex % size) + size) % size;

        final String name;
        if (episodeMode) {
            ApiClient.Episode ep = episodePlaylist.get(index);
            name = "T" + ep.season + " E" + ep.num + " — " + ep.title;
            currentPosKey = "ep:" + ep.token;
            if (SeriesActivity.series != null) api.recordContinueWatching(SeriesActivity.series, currentPosKey);
        } else {
            ApiClient.Item it = playlist.get(index);
            name = (isLive() ? (index + 1) + ". " : "") + it.name;
            currentPosKey = ApiClient.Item.MOVIE.equals(it.kind) ? ("mov:" + it.token) : null;
            if (currentPosKey != null) api.recordContinueWatching(it, currentPosKey);
        }

        overlayName.setText(name);
        overlayName.setVisibility(View.VISIBLE);
        overlayError.setVisibility(View.GONE);
        spinner.setVisibility(View.VISIBLE);
        main.postDelayed(() -> overlayName.setVisibility(View.GONE), 4000);

        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                final String token = episodeMode
                        ? episodePlaylist.get(index).token
                        : playlist.get(index).token;
                final String url = api.resolvePlayUrl(token);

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
    }

    private void clearPosition() {
        if (currentPosKey != null) api.savePosition(currentPosKey, Long.MAX_VALUE, 1);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        boolean canZap = isLive();
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_CHANNEL_UP:
                if (canZap && !playerView.isControllerFullyVisible()) { tune(index - 1); return true; }
                break;
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_CHANNEL_DOWN:
                if (canZap && !playerView.isControllerFullyVisible()) { tune(index + 1); return true; }
                break;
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
    protected void onPause() {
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
        savePositionNow();
        if (player != null) { player.release(); player = null; }
        super.onDestroy();
    }
}
