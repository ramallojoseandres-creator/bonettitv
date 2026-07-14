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
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Inicio: menú de las 8 secciones (D-pad) + "Continuar viendo" cargado de
 * forma perezosa. Ninguna sección de catálogo se precarga aquí.
 */
public class HomeActivity extends AppCompatActivity {

    private ApiClient api;
    private final ExecutorService pool = Executors.newFixedThreadPool(2);
    private final Handler main = new Handler(Looper.getMainLooper());

    private TextView clock, greeting;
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

        clock = findViewById(R.id.home_clock);
        greeting = findViewById(R.id.home_greeting);
        rowsBox = findViewById(R.id.home_rows);

        int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        String saludo = h < 12 ? "Buenos días" : h < 19 ? "Buenas tardes" : "Buenas noches";
        String name = api.getUsername();
        greeting.setText(saludo + (name.isEmpty() ? "" : ", " + name));

        setupCard(R.id.card_live, () -> go(LiveTvActivity.class));
        setupCard(R.id.card_movies, () -> goBrowse(ApiClient.Item.MOVIE));
        setupCard(R.id.card_series, () -> goBrowse(ApiClient.Item.SERIES));
        setupCard(R.id.card_favs, () -> goBrowse("favs"));
        setupCard(R.id.card_continue, () -> goBrowse("continue"));
        setupCard(R.id.card_recent, () -> goBrowse("history"));
        setupCard(R.id.card_search, () -> go(SearchActivity.class));
        setupCard(R.id.card_settings, () -> go(SettingsActivity.class));

        findViewById(R.id.btn_logout).setOnClickListener(v -> {
            api.logout();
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

    private void setupCard(int id, Runnable action) {
        View card = findViewById(id);
        card.setOnClickListener(v -> action.run());
        card.setOnFocusChangeListener((v, has) ->
                v.animate().scaleX(has ? 1.05f : 1f).scaleY(has ? 1.05f : 1f).setDuration(140).start());
    }

    @Override
    protected void onResume() {
        super.onResume();
        main.post(clockTick);
        loadContinueWatching();
    }

    @Override
    protected void onPause() {
        super.onPause();
        main.removeCallbacks(clockTick);
    }

    /** "Continuar viendo": solo esta lista pequeña se trae en Inicio (no el catálogo). */
    private void loadContinueWatching() {
        List<ApiClient.CwEntry> cached = api.getContinueWatchingCached();
        if (!cached.isEmpty()) renderContinueRow(cached);

        pool.execute(() -> {
            try {
                List<ApiClient.CwEntry> fresh = api.getContinueWatching();
                main.post(() -> renderContinueRow(fresh));
            } catch (Exception ignored) {}
        });
    }

    private void renderContinueRow(List<ApiClient.CwEntry> cw) {
        rowsBox.removeAllViews();
        if (cw.isEmpty()) return;
        float d = getResources().getDisplayMetrics().density;

        TextView title = new TextView(this);
        title.setText("⏯  Continuar viendo");
        title.setTextColor(Color.parseColor("#FFFFFF"));
        title.setTextSize(17);
        title.setTypeface(title.getTypeface(), android.graphics.Typeface.BOLD);
        title.setPadding(0, (int) (10 * d), 0, (int) (8 * d));
        rowsBox.addView(title);

        RecyclerView row = new RecyclerView(this);
        row.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        row.setLayoutManager(new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false));
        row.setItemAnimator(null);
        row.setAdapter(new CwAdapter(cw));
        rowsBox.addView(row);
    }

    private void open(ApiClient.CwEntry e) {
        ApiClient.Item it = e.item;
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

    private class CwAdapter extends RecyclerView.Adapter<Ui.Card> {
        private final List<ApiClient.CwEntry> items;
        CwAdapter(List<ApiClient.CwEntry> items) { this.items = items; }

        @NonNull @Override
        public Ui.Card onCreateViewHolder(@NonNull ViewGroup p, int vt) {
            return Ui.Card.create(p, true, 150);
        }

        @Override
        public void onBindViewHolder(@NonNull Ui.Card h, int pos) {
            ApiClient.CwEntry e = items.get(pos);
            ApiClient.Item it = e.item;
            h.title.setText(it.name);
            h.fav.setVisibility(View.GONE);

            if (e.durationMs > 0) {
                h.progress.setVisibility(View.VISIBLE);
                h.itemView.post(() -> {
                    ViewGroup.LayoutParams lp = h.progress.getLayoutParams();
                    int parentW = h.img.getWidth();
                    if (parentW > 0) {
                        lp.width = (int) (parentW * Math.min(1f, e.positionMs / (float) e.durationMs));
                        h.progress.setLayoutParams(lp);
                    }
                });
            }

            if (it.icon != null && !it.icon.isEmpty()) {
                Glide.with(h.img.getContext()).load(it.icon)
                        .diskCacheStrategy(DiskCacheStrategy.ALL)
                        .placeholder(R.drawable.card_placeholder)
                        .error(R.drawable.card_placeholder)
                        .into(h.img);
            } else {
                h.img.setImageResource(R.drawable.card_placeholder);
            }

            h.itemView.setOnClickListener(v -> open(e));
            h.itemView.setOnFocusChangeListener((v, has) ->
                    v.animate().scaleX(has ? 1.08f : 1f).scaleY(has ? 1.08f : 1f).setDuration(140).start());
        }

        @Override public int getItemCount() { return items.size(); }
    }
}
