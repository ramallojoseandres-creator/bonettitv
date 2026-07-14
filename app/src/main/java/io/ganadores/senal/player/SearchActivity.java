package io.ganadores.senal.player;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Búsqueda global: pide a /api/search en tiempo real (con pequeño debounce). */
public class SearchActivity extends AppCompatActivity {

    private ApiClient api;
    private final ExecutorService pool = Executors.newFixedThreadPool(2);
    private final Handler main = new Handler(Looper.getMainLooper());

    private List<ApiClient.Item> results = new ArrayList<>();
    private RecyclerView grid;
    private TextView hint;
    private ProgressBar loading;
    private Runnable pending;
    private int searchGen = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        api = new ApiClient(this);
        setContentView(R.layout.activity_search);

        EditText box = findViewById(R.id.search_box);
        grid = findViewById(R.id.search_grid);
        hint = findViewById(R.id.search_hint);
        loading = findViewById(R.id.search_loading);

        grid.setLayoutManager(new GridLayoutManager(this, 6));
        grid.setItemAnimator(null);

        hint.setText("Escribe al menos 2 letras");

        box.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                if (pending != null) main.removeCallbacks(pending);
                final String q = s.toString().trim();
                pending = () -> doSearch(q);
                main.postDelayed(pending, 300);
            }
        });
        box.requestFocus();
    }

    private void doSearch(String q) {
        final int gen = ++searchGen;
        if (q.length() < 2) {
            results = new ArrayList<>();
            hint.setText("Escribe al menos 2 letras");
            loading.setVisibility(View.GONE);
            grid.setAdapter(new ResultAdapter());
            return;
        }
        loading.setVisibility(View.VISIBLE);
        pool.execute(() -> {
            try {
                List<ApiClient.Item> found = api.search(q, null);
                main.post(() -> {
                    if (gen != searchGen) return;
                    loading.setVisibility(View.GONE);
                    results = found;
                    hint.setText(results.isEmpty() ? "Sin resultados para \"" + q + "\"" : results.size() + " resultados");
                    grid.setAdapter(new ResultAdapter());
                });
            } catch (ApiClient.AuthException ae) {
                main.post(() -> { api.logout(); startActivity(new Intent(this, LoginActivity.class)); finish(); });
            } catch (Exception e) {
                main.post(() -> {
                    if (gen != searchGen) return;
                    loading.setVisibility(View.GONE);
                    hint.setText("Error: " + e.getMessage());
                });
            }
        });
    }

    private void open(ApiClient.Item it) {
        if (ApiClient.Item.SERIES.equals(it.kind)) {
            SeriesActivity.series = it;
            startActivity(new Intent(this, SeriesActivity.class));
        } else if (ApiClient.Item.LIVE.equals(it.kind)) {
            api.saveLastLive(it);
            startActivity(new Intent(this, LiveTvActivity.class));
        } else {
            MovieDetailActivity.movie = it;
            startActivity(new Intent(this, MovieDetailActivity.class));
        }
    }

    private class ResultAdapter extends RecyclerView.Adapter<Ui.Card> {
        @NonNull @Override public Ui.Card onCreateViewHolder(@NonNull ViewGroup p, int vt) { return Ui.Card.create(p, true); }
        @Override public void onBindViewHolder(@NonNull Ui.Card h, int pos) {
            ApiClient.Item it = results.get(pos);
            String badge = ApiClient.Item.LIVE.equals(it.kind) ? "📺 " : ApiClient.Item.MOVIE.equals(it.kind) ? "🎬 " : "🍿 ";
            h.title.setText(badge + it.name);
            h.fav.setVisibility(api.isFavCached(it) ? View.VISIBLE : View.GONE);
            h.img.setScaleType(ApiClient.Item.LIVE.equals(it.kind) ? android.widget.ImageView.ScaleType.FIT_CENTER : android.widget.ImageView.ScaleType.CENTER_CROP);
            if (it.icon != null && !it.icon.isEmpty())
                Glide.with(h.img.getContext()).load(it.icon).diskCacheStrategy(DiskCacheStrategy.ALL)
                        .placeholder(R.drawable.card_placeholder).error(R.drawable.card_placeholder).into(h.img);
            else h.img.setImageResource(R.drawable.card_placeholder);
            h.itemView.setOnClickListener(v -> open(it));
            h.itemView.setOnLongClickListener(v -> {
                boolean now = api.toggleFavorite(it);
                h.fav.setVisibility(now ? View.VISIBLE : View.GONE);
                return true;
            });
            h.itemView.setOnFocusChangeListener((v, has) ->
                    v.animate().scaleX(has ? 1.07f : 1f).scaleY(has ? 1.07f : 1f).setDuration(140).start());
        }
        @Override public int getItemCount() { return results.size(); }
    }
}
