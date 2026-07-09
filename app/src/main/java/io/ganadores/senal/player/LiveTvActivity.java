package io.ganadores.senal.player;

import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * TV en Vivo (OTT): panel translucido sobre el video, memoria de posicion,
 * categorias fijables. Todo el contenido viene ya filtrado del servidor.
 */
public class LiveTvActivity extends AppCompatActivity {

    private ApiClient api;
    private final ExecutorService pool = Executors.newFixedThreadPool(2);
    private final Handler main = new Handler(Looper.getMainLooper());

    private ExoPlayer player;
    private PlayerView playerView;
    private View overlay;
    private RecyclerView catList, chList;
    private TextView nowName, errText;
    private ProgressBar spinner;

    private final List<ApiClient.Category> cats = new ArrayList<>();
    private final Map<String, List<ApiClient.Item>> byCat = new LinkedHashMap<>();
    private List<ApiClient.Item> currentChannels = new ArrayList<>();

    private int selectedCatIndex = 0;
    private String selectedCatKey = null;
    private int playingIndex = -1;
    private String playingCatKey = null;

    private CatAdapter catAdapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        api = new ApiClient(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        setContentView(R.layout.activity_livetv);

        playerView = findViewById(R.id.live_player);
        overlay = findViewById(R.id.live_overlay);
        catList = findViewById(R.id.live_cats);
        chList = findViewById(R.id.live_channels);
        nowName = findViewById(R.id.live_now);
        errText = findViewById(R.id.live_error);
        spinner = findViewById(R.id.live_spinner);

        catList.setLayoutManager(new LinearLayoutManager(this));
        chList.setLayoutManager(new LinearLayoutManager(this));
        catList.setItemAnimator(null);
        chList.setItemAnimator(null);

        DefaultLoadControl lc = new DefaultLoadControl.Builder()
                .setBufferDurationsMs(8000, 30000, 1500, 3000).build();
        player = new ExoPlayer.Builder(this).setLoadControl(lc).build();
        playerView.setPlayer(player);
        playerView.setUseController(false);

        player.addListener(new Player.Listener() {
            @Override public void onPlaybackStateChanged(int state) {
                spinner.setVisibility(state == Player.STATE_BUFFERING ? View.VISIBLE : View.GONE);
                if (state == Player.STATE_READY) errText.setVisibility(View.GONE);
            }
            @Override public void onPlayerError(@NonNull PlaybackException error) {
                errText.setText("Canal caído o bloqueado — elige otro");
                errText.setVisibility(View.VISIBLE);
                spinner.setVisibility(View.GONE);
            }
        });

        loadCatalog();

        ApiClient.Item last = api.getLastLive();
        if (last != null) tuneItem(last, -1);
    }

    private void applyPinOrder(List<ApiClient.Category> list) {
        Set<String> pinned = api.getPinnedCats();
        List<ApiClient.Category> top = new ArrayList<>(), rest = new ArrayList<>();
        for (ApiClient.Category c : list) {
            if (pinned.contains(c.id)) top.add(c); else rest.add(c);
        }
        list.clear(); list.addAll(top); list.addAll(rest);
    }

    private void loadCatalog() {
        // 1) Categorías primero (rápido, una sola llamada). La pantalla ya
        //    responde de inmediato. Los canales de cada categoría se bajan
        //    SOLO al seleccionarla (lazy load) — no las 200 de golpe.
        pool.execute(() -> {
            try {
                List<ApiClient.Category> c = api.getCategoriesCached("live");
                main.post(() -> {
                    cats.clear(); cats.addAll(c);
                    applyPinOrder(cats);
                    catAdapter = new CatAdapter();
                    catList.setAdapter(catAdapter);
                    if (!cats.isEmpty()) selectCategory(0);
                    focusCategory(selectedCatIndex);
                });
            } catch (ApiClient.AuthException ae) {
                main.post(this::forceLogin);
            } catch (Exception e) {
                main.post(() -> {
                    errText.setText("Error: " + e.getMessage());
                    errText.setVisibility(View.VISIBLE);
                });
            }
        });
    }

    /** Carga (o trae de caché) los canales de UNA categoría, en segundo plano. */
    private void ensureChannelsLoaded(String catId, Runnable onReady) {
        if (byCat.containsKey(catId)) { if (onReady != null) onReady.run(); return; }
        pool.execute(() -> {
            try {
                List<ApiClient.Item> items = api.getItemsCached("live", catId);
                main.post(() -> {
                    byCat.put(catId, items);
                    if (onReady != null) onReady.run();
                });
            } catch (Exception e) {
                main.post(() -> {
                    byCat.put(catId, new ArrayList<>());
                    if (onReady != null) onReady.run();
                });
            }
        });
    }

    private void forceLogin() {
        api.logout();
        startActivity(new Intent(this, LoginActivity.class));
        finish();
    }

    private void selectCategory(int index) {
        if (index < 0 || index >= cats.size()) return;
        ApiClient.Category cat = cats.get(index);
        if (cat.id.equals(selectedCatKey)) return;
        selectedCatIndex = index;
        selectedCatKey = cat.id;
        if (catAdapter != null) catAdapter.notifyDataSetChanged();

        final String catId = cat.id;
        // Mostrar los canales apenas estén (de caché = instantáneo; si no, breve spinner)
        if (!byCat.containsKey(catId)) {
            currentChannels = new ArrayList<>();
            chList.setAdapter(new ChAdapter());
        }
        ensureChannelsLoaded(catId, () -> {
            if (catId.equals(selectedCatKey)) {
                currentChannels = byCat.get(catId);
                chList.setAdapter(new ChAdapter());
            }
            // Precargar la siguiente categoría en segundo plano (sensación fluida)
            int nextIdx = index + 1;
            if (nextIdx < cats.size()) ensureChannelsLoaded(cats.get(nextIdx).id, null);
        });
    }

    private void focusCategory(int index) {
        if (index < 0 || index >= cats.size()) return;
        catList.scrollToPosition(index);
        catList.post(() -> {
            RecyclerView.ViewHolder vh = catList.findViewHolderForAdapterPosition(index);
            if (vh != null) vh.itemView.requestFocus(); else catList.requestFocus();
        });
    }

    private void focusPlayingChannel() {
        if (playingIndex < 0 || !selectedCatKeyEquals(playingCatKey)) return;
        chList.scrollToPosition(playingIndex);
        chList.post(() -> {
            RecyclerView.ViewHolder vh = chList.findViewHolderForAdapterPosition(playingIndex);
            if (vh != null) vh.itemView.requestFocus();
        });
    }

    private boolean selectedCatKeyEquals(String key) {
        return key != null && key.equals(selectedCatKey);
    }

    private void tuneItem(ApiClient.Item ch, int idxInCurrent) {
        playingIndex = idxInCurrent;
        playingCatKey = idxInCurrent >= 0 ? selectedCatKey : ch.categoryId;
        api.saveLastLive(ch);
        nowName.setText(ch.name);
        nowName.setVisibility(View.VISIBLE);
        errText.setVisibility(View.GONE);
        spinner.setVisibility(View.VISIBLE);
        main.postDelayed(() -> nowName.setVisibility(View.GONE), 4000);

        pool.execute(() -> {
            try {
                final String url = api.resolvePlayUrl(ch.token);
                main.post(() -> {
                    player.setMediaItem(MediaItem.fromUri(url));
                    player.prepare();
                    player.setPlayWhenReady(true);
                });
            } catch (ApiClient.AuthException ae) {
                main.post(this::forceLogin);
            } catch (Exception e) {
                main.post(() -> {
                    errText.setText("No se pudo cargar: " + e.getMessage());
                    errText.setVisibility(View.VISIBLE);
                    spinner.setVisibility(View.GONE);
                });
            }
        });
    }

    // ---------- Panel ----------
    private boolean overlayShown = true;

    private void hideOverlay() {
        overlayShown = false;
        overlay.animate().alpha(0f).translationX(-24f)
                .setDuration(260).setInterpolator(new DecelerateInterpolator())
                .withEndAction(() -> overlay.setVisibility(View.GONE)).start();
    }

    private void showOverlay() {
        overlayShown = true;
        overlay.setVisibility(View.VISIBLE);
        overlay.setAlpha(0f);
        overlay.setTranslationX(-24f);
        overlay.animate().alpha(1f).translationX(0f)
                .setDuration(260).setInterpolator(new DecelerateInterpolator()).start();
        catList.scrollToPosition(selectedCatIndex);
        if (playingIndex >= 0 && selectedCatKeyEquals(playingCatKey)) focusPlayingChannel();
        else focusCategory(selectedCatIndex);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        boolean back = keyCode == KeyEvent.KEYCODE_BACK;
        boolean center = keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER;

        if (!overlayShown) {
            if (back || center) { showOverlay(); return true; }
            if (keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_CHANNEL_UP) { zap(-1); return true; }
            if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN || keyCode == KeyEvent.KEYCODE_CHANNEL_DOWN) { zap(1); return true; }
        } else if (back) {
            finish();
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    private void zap(int dir) {
        List<ApiClient.Item> l = playingCatKey != null ? byCat.get(playingCatKey) : currentChannels;
        if (l == null || l.isEmpty()) l = currentChannels;
        if (l == null || l.isEmpty()) return;
        int size = l.size();
        int next = playingIndex < 0 ? 0 : (((playingIndex + dir) % size) + size) % size;
        ApiClient.Item ch = l.get(next);
        playingIndex = next;
        tuneItem(ch, next);
    }

    @Override
    protected void onDestroy() {
        if (player != null) { player.release(); player = null; }
        super.onDestroy();
    }

    // ---------- Adaptadores ----------
    private class CatAdapter extends RecyclerView.Adapter<Ui.Row> {
        @NonNull @Override public Ui.Row onCreateViewHolder(@NonNull ViewGroup p, int vt) { return Ui.Row.create(p); }
        @Override public void onBindViewHolder(@NonNull Ui.Row h, int pos) {
            ApiClient.Category c = cats.get(pos);
            boolean pinned = api.getPinnedCats().contains(c.id);
            boolean selected = c.id.equals(selectedCatKey);
            h.text.setText((pinned ? "📌 " : "") + c.name);
            h.text.setTextColor(Color.parseColor(selected ? "#F97316" : "#EAF1FF"));
            h.itemView.setOnClickListener(v -> selectCategory(h.getBindingAdapterPosition()));
            h.itemView.setOnFocusChangeListener((v, has) -> {
                if (has) selectCategory(h.getBindingAdapterPosition());
                v.animate().scaleX(has ? 1.02f : 1f).scaleY(has ? 1.02f : 1f).setDuration(140).start();
            });
            h.itemView.setOnLongClickListener(v -> {
                boolean now = api.togglePinnedCat(c.id);
                Toast.makeText(LiveTvActivity.this, now ? "📌 Categoría fijada arriba" : "Categoría desfijada", Toast.LENGTH_SHORT).show();
                String keep = selectedCatKey;
                applyPinOrder(cats);
                for (int i = 0; i < cats.size(); i++) if (cats.get(i).id.equals(keep)) { selectedCatIndex = i; break; }
                notifyDataSetChanged();
                return true;
            });
        }
        @Override public int getItemCount() { return cats.size(); }
    }

    private class ChAdapter extends RecyclerView.Adapter<Ui.Row> {
        @NonNull @Override public Ui.Row onCreateViewHolder(@NonNull ViewGroup p, int vt) { return Ui.Row.create(p); }
        @Override public void onBindViewHolder(@NonNull Ui.Row h, int pos) {
            ApiClient.Item ch = currentChannels.get(pos);
            boolean isPlaying = pos == playingIndex && selectedCatKeyEquals(playingCatKey);
            h.text.setText((isPlaying ? "▶ " : "") + ch.name);
            h.text.setTextColor(Color.parseColor(isPlaying ? "#F97316" : "#EAF1FF"));
            h.itemView.setOnClickListener(v -> { tuneItem(ch, h.getBindingAdapterPosition()); hideOverlay(); });
            h.itemView.setOnFocusChangeListener((v, has) ->
                    v.animate().scaleX(has ? 1.02f : 1f).scaleY(has ? 1.02f : 1f).setDuration(140).start());
            h.itemView.setOnLongClickListener(v -> {
                boolean now = api.toggleFav(ch);
                Toast.makeText(LiveTvActivity.this, now ? "★ Agregado a Mi Lista" : "Quitado de Mi Lista", Toast.LENGTH_SHORT).show();
                return true;
            });
        }
        @Override public int getItemCount() { return currentChannels.size(); }
    }
}
