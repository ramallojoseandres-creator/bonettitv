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

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Busqueda global OTT: canales, peliculas y series en un solo cuadro. */
public class SearchActivity extends AppCompatActivity {

    private ApiClient api;
    private final ExecutorService pool = Executors.newFixedThreadPool(2);
    private final Handler main = new Handler(Looper.getMainLooper());

    private final List<ApiClient.Item> catalog = new ArrayList<>();
    private List<ApiClient.Item> results = new ArrayList<>();
    private RecyclerView grid;
    private TextView hint;
    private Runnable pending;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        api = new ApiClient(this);
        setContentView(R.layout.activity_search);

        EditText box = findViewById(R.id.search_box);
        grid = findViewById(R.id.search_grid);
        hint = findViewById(R.id.search_hint);
        ProgressBar loading = findViewById(R.id.search_loading);

        grid.setLayoutManager(new GridLayoutManager(this, 6));
        grid.setItemAnimator(null);

        pool.execute(() -> {
            try {
                List<ApiClient.Item> all = new ArrayList<>();
                all.addAll(api.getItemsCached("live", null));
                all.addAll(api.getItemsCached("movie", null));
                all.addAll(api.getItemsCached("series", null));
                main.post(() -> {
                    catalog.addAll(all);
                    loading.setVisibility(View.GONE);
                    hint.setText(catalog.size() + " títulos disponibles — escribe para buscar");
                });
            } catch (ApiClient.AuthException ae) {
                main.post(() -> { api.logout(); startActivity(new Intent(this, LoginActivity.class)); finish(); });
            } catch (Exception e) {
                main.post(() -> { loading.setVisibility(View.GONE); hint.setText("Error: " + e.getMessage()); });
            }
        });

        box.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                if (pending != null) main.removeCallbacks(pending);
                final String q = s.toString().trim().toLowerCase(Locale.ROOT);
                pending = () -> doSearch(q);
                main.postDelayed(pending, 250);
            }
        });
        box.requestFocus();
    }

    private void doSearch(String q) {
        results = new ArrayList<>();
        if (q.length() >= 2) {
            for (ApiClient.Item it : catalog) {
                if (it.name != null && it.name.toLowerCase(Locale.ROOT).contains(q)) {
                    results.add(it);
                    if (results.size() >= 48) break;
                }
            }
        }
        hint.setText(q.length() < 2 ? "Escribe al menos 2 letras"
                : results.isEmpty() ? "Sin resultados para \"" + q + "\""
                : results.size() + " resultados");
        grid.setAdapter(new ResultAdapter());
    }

    private void open(ApiClient.Item it) {
        if (ApiClient.Item.SERIES.equals(it.kind)) {
            SeriesActivity.series = it;
            startActivity(new Intent(this, SeriesActivity.class));
        } else if (ApiClient.Item.LIVE.equals(it.kind)) {
            api.saveLastLive(it);
            startActivity(new Intent(this, LiveTvActivity.class));
        } else {
            List<ApiClient.Item> single = new ArrayList<>();
            single.add(it);
            PlayerActivity.playlist = single;
            Intent i = new Intent(this, PlayerActivity.class);
            i.putExtra("index", 0);
            startActivity(i);
        }
    }

    private class ResultAdapter extends RecyclerView.Adapter<Ui.Card> {
        @NonNull @Override public Ui.Card onCreateViewHolder(@NonNull ViewGroup p, int vt) { return Ui.Card.create(p, true); }
        @Override public void onBindViewHolder(@NonNull Ui.Card h, int pos) {
            ApiClient.Item it = results.get(pos);
            String badge = ApiClient.Item.LIVE.equals(it.kind) ? "📺 " : ApiClient.Item.MOVIE.equals(it.kind) ? "🎬 " : "🍿 ";
            h.title.setText(badge + it.name);
            h.fav.setVisibility(api.isFav(it) ? View.VISIBLE : View.GONE);
            h.img.setScaleType(ApiClient.Item.LIVE.equals(it.kind) ? android.widget.ImageView.ScaleType.FIT_CENTER : android.widget.ImageView.ScaleType.CENTER_CROP);
            if (it.icon != null && !it.icon.isEmpty())
                Glide.with(h.img.getContext()).load(it.icon).placeholder(R.drawable.card_placeholder).error(R.drawable.card_placeholder).into(h.img);
            else h.img.setImageResource(R.drawable.card_placeholder);
            h.itemView.setOnClickListener(v -> open(it));
            h.itemView.setOnLongClickListener(v -> {
                boolean now = api.toggleFav(it);
                h.fav.setVisibility(now ? View.VISIBLE : View.GONE);
                return true;
            });
            h.itemView.setOnFocusChangeListener((v, has) ->
                    v.animate().scaleX(has ? 1.07f : 1f).scaleY(has ? 1.07f : 1f).setDuration(140).start());
        }
        @Override public int getItemCount() { return results.size(); }
    }
}
