package io.ganadores.senal.player;

import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.media3.common.MediaItem;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Home estilo streaming premium:
 *  - Saludo personalizado + reloj en vivo
 *  - Reproductor con el ultimo canal (sigue en vivo)
 *  - Filas horizontales: Continuar viendo · Mi Lista · Agregados recientemente
 *  - Secciones + Busqueda global
 */
public class HomeActivity extends AppCompatActivity {

    private ApiClient api;
    private final ExecutorService pool = Executors.newFixedThreadPool(2);
    private final Handler main = new Handler(Looper.getMainLooper());

    private ExoPlayer player;
    private PlayerView playerView;
    private TextView nowLabel, clock, greeting;
    private LinearLayout rowsBox;
    private final Runnable clockTick = new Runnable() {
        @Override public void run() {
            Calendar c = Calendar.getInstance();
            clock.setText(String.format("%02d:%02d", c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE)));
            main.postDelayed(this, 30_000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        api = new ApiClient(this);
        setContentView(R.layout.activity_home);

        playerView = findViewById(R.id.home_player);
        nowLabel = findViewById(R.id.home_now_label);
        clock = findViewById(R.id.home_clock);
        greeting = findViewById(R.id.home_greeting);
        rowsBox = findViewById(R.id.home_rows);

        // Saludo segun la hora
        int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        String saludo = h < 12 ? "Buenos días" : h < 19 ? "Buenas tardes" : "Buenas noches";
        String name = api.getUsername();
        greeting.setText(saludo + (name.isEmpty() ? "" : ", " + name));

        View playerCard = findViewById(R.id.home_player_card);
        playerCard.setOnClickListener(v -> go(LiveTvActivity.class));
        playerCard.setOnFocusChangeListener((v, has) ->
                v.animate().scaleX(has ? 1.01f : 1f).scaleY(has ? 1.01f : 1f).setDuration(140).start());

        setupSection(R.id.card_live, () -> go(LiveTvActivity.class));
        setupSection(R.id.card_movies, () -> goBrowse(ApiClient.Item.MOVIE));
        setupSection(R.id.card_series, () -> goBrowse(ApiClient.Item.SERIES));
        setupSection(R.id.card_search, () -> go(SearchActivity.class));

        findViewById(R.id.btn_logout).setOnClickListener(v -> {
            pool.execute(api::serverLogout);
            startActivity(new Intent(this, LoginActivity.class));
            finish();
        });
    }

    private void go(Class<?> cls) {
        startActivity(new Intent(this, cls));
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
    }

    private void goBrowse(String kind) {
        Intent i = new Intent(this, BrowseActivity.class);
        i.putExtra("kind", kind);
        startActivity(i);
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
    }

    private void setupSection(int id, Runnable action) {
        View card = findViewById(id);
        card.setOnClickListener(v -> action.run());
        card.setOnFocusChangeListener((v, has) ->
                v.animate().scaleX(has ? 1.05f : 1f).scaleY(has ? 1.05f : 1f).setDuration(140).start());
    }

    @Override
    protected void onResume() {
        super.onResume();
        main.post(clockTick);
        startMiniPlayer();
        buildRows();
        warmUp();
    }

    /** Precarga las categorías en segundo plano para que al entrar a
     *  TV/Películas/Series ya estén listas (calienta la caché). */
    private void warmUp() {
        pool.execute(() -> {
            try { api.getCategoriesCached("live"); } catch (Exception ignored) {}
            try { api.getCategoriesCached("movie"); } catch (Exception ignored) {}
            try { api.getCategoriesCached("series"); } catch (Exception ignored) {}
        });
    }

    @Override
    protected void onPause() {
        super.onPause();
        main.removeCallbacks(clockTick);
        if (player != null) { player.release(); player = null; }
    }

    // ---------- Mini player en vivo ----------
    private void startMiniPlayer() {
        ApiClient.Item last = api.getLastLive();
        if (last == null) {
            nowLabel.setText("Pulsa TV en Vivo para comenzar");
            return;
        }
        nowLabel.setText("▶ EN VIVO · " + last.name);

        player = new ExoPlayer.Builder(this).build();
        playerView.setPlayer(player);
        playerView.setUseController(false);

        pool.execute(() -> {
            try {
                final String url = api.resolvePlayUrl(last.token);
                main.post(() -> {
                    if (player == null) return;
                    player.setMediaItem(MediaItem.fromUri(url));
                    player.prepare();
                    player.setPlayWhenReady(true);
                });
            } catch (Exception ignored) {}
        });
    }

    // ---------- Filas horizontales dinamicas ----------
    private void buildRows() {
        rowsBox.removeAllViews();

        List<ApiClient.CwEntry> cw = api.getContinueWatching();
        if (!cw.isEmpty()) {
            List<ApiClient.Item> items = new ArrayList<>();
            for (ApiClient.CwEntry e : cw) items.add(e.item);
            addRow("⏯  Continuar viendo", items, true);
        }

        List<ApiClient.Item> favs = api.getFavItems();
        if (!favs.isEmpty()) addRow("★  Mi Lista", favs, false);

        // Agregados recientemente (async)
        pool.execute(() -> {
            try {
                List<ApiClient.Item> all = new ArrayList<>(api.getItemsCached("movie", null));
                all.sort((a, b) -> Long.compare(b.added, a.added));
                final List<ApiClient.Item> recent = all.size() > 20 ? new ArrayList<>(all.subList(0, 20)) : all;
                if (!recent.isEmpty()) main.post(() -> addRow("🆕  Agregados recientemente", recent, false));
            } catch (Exception ignored) {}
        });
    }

    private void addRow(String titleTxt, List<ApiClient.Item> items, boolean isContinue) {
        float d = getResources().getDisplayMetrics().density;

        TextView title = new TextView(this);
        title.setText(titleTxt);
        title.setTextColor(Color.parseColor("#2E9BFF"));
        title.setTextSize(17);
        title.setTypeface(title.getTypeface(), android.graphics.Typeface.BOLD);
        title.setPadding(0, (int)(16*d), 0, (int)(8*d));
        rowsBox.addView(title);

        RecyclerView row = new RecyclerView(this);
        row.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        row.setLayoutManager(new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false));
        row.setItemAnimator(null);
        row.setAdapter(new RowAdapter(items, isContinue));
        rowsBox.addView(row);
    }

    private void open(ApiClient.Item it, boolean resume) {
        if (ApiClient.Item.SERIES.equals(it.kind)) {
            SeriesActivity.series = it;
            go(SeriesActivity.class);
        } else if (ApiClient.Item.LIVE.equals(it.kind)) {
            api.saveLastLive(it);
            go(LiveTvActivity.class);
        } else {
            List<ApiClient.Item> single = new ArrayList<>();
            single.add(it);
            PlayerActivity.playlist = single;
            Intent i = new Intent(this, PlayerActivity.class);
            i.putExtra("index", 0);
            startActivity(i);
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        }
    }

    private class RowAdapter extends RecyclerView.Adapter<Ui.Card> {
        private final List<ApiClient.Item> items;
        private final boolean isContinue;
        RowAdapter(List<ApiClient.Item> items, boolean isContinue) {
            this.items = items; this.isContinue = isContinue;
        }

        @NonNull @Override
        public Ui.Card onCreateViewHolder(@NonNull ViewGroup p, int vt) {
            return Ui.Card.create(p, true, 132);
        }

        @Override
        public void onBindViewHolder(@NonNull Ui.Card h, int pos) {
            ApiClient.Item it = items.get(pos);
            h.title.setText(it.name);
            h.fav.setVisibility(api.isFav(it) ? View.VISIBLE : View.GONE);

            boolean isLive = ApiClient.Item.LIVE.equals(it.kind);
            h.img.setScaleType(isLive ? android.widget.ImageView.ScaleType.FIT_CENTER
                    : android.widget.ImageView.ScaleType.CENTER_CROP);

            if (it.icon != null && !it.icon.isEmpty()) {
                Glide.with(h.img.getContext()).load(it.icon)
                        .placeholder(R.drawable.card_placeholder)
                        .error(R.drawable.card_placeholder)
                        .into(h.img);
            } else {
                h.img.setImageResource(R.drawable.card_placeholder);
            }

            h.itemView.setOnClickListener(v -> open(it, isContinue));
            h.itemView.setOnFocusChangeListener((v, has) ->
                    v.animate().scaleX(has ? 1.08f : 1f).scaleY(has ? 1.08f : 1f).setDuration(140).start());
        }

        @Override public int getItemCount() { return items.size(); }
    }
}
