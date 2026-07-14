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
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector;
import androidx.media3.ui.PlayerView;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * TV en Vivo: categorías a la izquierda, canales con EPG a la derecha.
 * Cada categoría se pagina de forma perezosa (soporta listas de miles de
 * canales sin congelar la UI): solo se piden más páginas al hacer scroll.
 */
public class LiveTvActivity extends AppCompatActivity {

    private ApiClient api;
    private final ExecutorService pool = Executors.newFixedThreadPool(2);
    private final Handler main = new Handler(Looper.getMainLooper());

    private ExoPlayer player;
    private DefaultTrackSelector trackSelector;
    private PlayerView playerView;
    private View overlay;
    private View controlsBar;
    private RecyclerView catList, chList;
    private TextView nowName, errText;
    private ProgressBar spinner;

    private final List<ApiClient.Category> cats = new ArrayList<>();

    private static class CatState {
        final List<ApiClient.Item> items = new ArrayList<>();
        int nextPage = 1;
        boolean hasMore = true;
        boolean loading = false;
    }

    private final Map<String, CatState> byCat = new LinkedHashMap<>();

    private int selectedCatIndex = 0;
    private String selectedCatKey = null;
    private int playingIndex = -1;
    private String playingCatKey = null;

    private CatAdapter catAdapter;
    private ChAdapter chAdapter;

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
        controlsBar = findViewById(R.id.live_controls);

        findViewById(R.id.live_btn_audio).setOnClickListener(v -> PlayerControls.showAudioPicker(this, player, trackSelector));
        findViewById(R.id.live_btn_subs).setOnClickListener(v -> PlayerControls.showSubtitlePicker(this, player, trackSelector));
        findViewById(R.id.live_btn_aspect).setOnClickListener(v ->
                PlayerControls.cycleAspect(playerView, playerView.getResizeMode()));

        catList.setLayoutManager(new LinearLayoutManager(this));
        chList.setLayoutManager(new LinearLayoutManager(this));
        catList.setItemAnimator(null);
        chList.setItemAnimator(null);

        chList.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                LinearLayoutManager lm = (LinearLayoutManager) rv.getLayoutManager();
                if (lm == null || dy <= 0) return;
                int last = lm.findLastVisibleItemPosition();
                CatState st = byCat.get(selectedCatKey);
                if (st != null && last >= st.items.size() - 12) loadNextPage(selectedCatKey);
            }
        });

        DefaultLoadControl lc = new DefaultLoadControl.Builder()
                .setBufferDurationsMs(8000, 30000, 1500, 3000).build();
        trackSelector = new DefaultTrackSelector(this);
        player = new ExoPlayer.Builder(this).setTrackSelector(trackSelector).setLoadControl(lc).build();
        playerView.setPlayer(player);
        playerView.setUseController(false);

        player.addListener(new Player.Listener() {
            @Override public void onPlaybackStateChanged(int state) {
                spinner.setVisibility(state == Player.STATE_BUFFERING ? View.VISIBLE : View.GONE);
                if (state == Player.STATE_READY) errText.setVisibility(View.GONE);
            }
            @Override public void onPlayerError(@NonNull PlaybackException error) {
                errText.setText("Canal caído — reconectando…");
                errText.setVisibility(View.VISIBLE);
                spinner.setVisibility(View.GONE);
                retryCurrent();
            }
        });

        loadCategories();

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

    private void loadCategories() {
        pool.execute(() -> {
            try {
                List<ApiClient.Category> c = api.getCategories("live");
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

    private void loadNextPage(String catId) {
        if (catId == null) return;
        CatState st = byCat.get(catId);
        if (st == null || st.loading || !st.hasMore) return;
        st.loading = true;
        int page = st.nextPage;
        pool.execute(() -> {
            try {
                ApiClient.CatalogPage cp = api.getCatalogPage(ApiClient.Item.LIVE, catId, page, true);
                main.post(() -> {
                    st.items.addAll(cp.items);
                    st.hasMore = cp.hasMore;
                    st.nextPage = page + 1;
                    st.loading = false;
                    if (catId.equals(selectedCatKey) && chAdapter != null) chAdapter.notifyDataSetChanged();
                });
            } catch (Exception e) {
                main.post(() -> st.loading = false);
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

        CatState st = byCat.get(cat.id);
        if (st == null) {
            st = new CatState();
            byCat.put(cat.id, st);
            chAdapter = new ChAdapter(st);
            chList.setAdapter(chAdapter);
            loadNextPage(cat.id);
        } else {
            chAdapter = new ChAdapter(st);
            chList.setAdapter(chAdapter);
        }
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

    private ApiClient.Item lastTuned;
    private int retryCount = 0;
    private static final int MAX_RETRIES = 4;

    private void tuneItem(ApiClient.Item ch, int idxInCurrent) {
        if (lastTuned == null || !lastTuned.id.equals(ch.id)) retryCount = 0;
        lastTuned = ch;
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
                final String url = api.resolvePlayUrl(ApiClient.Item.LIVE, ch.id);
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

    private void retryCurrent() {
        if (lastTuned == null || retryCount >= MAX_RETRIES) {
            errText.setText("Canal caído o bloqueado — elige otro");
            return;
        }
        retryCount++;
        final ApiClient.Item toRetry = lastTuned;
        final int idx = playingIndex;
        main.postDelayed(() -> tuneItem(toRetry, idx), 2500);
    }

    // ---------- Panel ----------
    private boolean overlayShown = true;

    private void hideOverlay() {
        overlayShown = false;
        controlsBar.setVisibility(View.GONE);
        overlay.animate().alpha(0f).translationX(-24f)
                .setDuration(260).setInterpolator(new DecelerateInterpolator())
                .withEndAction(() -> overlay.setVisibility(View.GONE)).start();
    }

    private void showOverlay() {
        overlayShown = true;
        controlsBar.setVisibility(View.VISIBLE);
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
        CatState st = playingCatKey != null ? byCat.get(playingCatKey) : null;
        if (st == null || st.items.isEmpty()) return;
        int size = st.items.size();
        int next = playingIndex < 0 ? 0 : (((playingIndex + dir) % size) + size) % size;
        ApiClient.Item ch = st.items.get(next);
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
            h.text.setTextColor(Color.parseColor(selected ? "#14B8A6" : "#FFFFFF"));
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

    private class ChAdapter extends RecyclerView.Adapter<Ui.ChannelRow> {
        private final CatState state;
        ChAdapter(CatState state) { this.state = state; }

        @NonNull @Override public Ui.ChannelRow onCreateViewHolder(@NonNull ViewGroup p, int vt) { return Ui.ChannelRow.create(p); }

        @Override public void onBindViewHolder(@NonNull Ui.ChannelRow h, int pos) {
            ApiClient.Item ch = state.items.get(pos);
            boolean isPlaying = pos == playingIndex && selectedCatKeyEquals(playingCatKey);

            h.number.setText(ch.channelNumber > 0 ? String.valueOf(ch.channelNumber) : "");
            h.name.setText((isPlaying ? "▶ " : "") + ch.name);
            h.name.setTextColor(Color.parseColor(isPlaying ? "#14B8A6" : "#FFFFFF"));

            if (ch.epgNow != null && !ch.epgNow.isEmpty()) {
                h.epgNow.setText(ch.epgNow.title);
                h.epgNow.setVisibility(View.VISIBLE);
            } else {
                h.epgNow.setVisibility(View.GONE);
            }
            if (ch.epgNext != null && !ch.epgNext.isEmpty()) {
                h.epgNext.setText("Después: " + ch.epgNext.title);
                h.epgNext.setVisibility(View.VISIBLE);
            } else {
                h.epgNext.setVisibility(View.GONE);
            }
            h.nowProgress.setVisibility(View.GONE);

            if (ch.icon != null && !ch.icon.isEmpty()) {
                Glide.with(h.logo.getContext()).load(ch.icon)
                        .diskCacheStrategy(DiskCacheStrategy.ALL)
                        .placeholder(R.drawable.card_placeholder)
                        .error(R.drawable.card_placeholder)
                        .into(h.logo);
            } else {
                h.logo.setImageResource(R.drawable.card_placeholder);
            }

            h.itemView.setOnClickListener(v -> { tuneItem(ch, h.getBindingAdapterPosition()); hideOverlay(); });
            h.itemView.setOnFocusChangeListener((v, has) ->
                    v.animate().scaleX(has ? 1.02f : 1f).scaleY(has ? 1.02f : 1f).setDuration(140).start());
            h.itemView.setOnLongClickListener(v -> {
                boolean now = api.toggleFavorite(ch);
                Toast.makeText(LiveTvActivity.this, now ? "★ Agregado a Favoritos" : "Quitado de Favoritos", Toast.LENGTH_SHORT).show();
                return true;
            });
        }

        @Override public int getItemCount() { return state.items.size(); }
    }
}
