package io.ganadores.senal.player;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Peliculas / Series / Mi Lista (OTT). */
public class BrowseActivity extends AppCompatActivity {

    private ApiClient api;
    private final ExecutorService pool = Executors.newFixedThreadPool(2);
    private final Handler main = new Handler(Looper.getMainLooper());

    private String kind;
    private RecyclerView catList, grid;
    private ProgressBar loading;
    private TextView title;

    private final List<ApiClient.Category> cats = new ArrayList<>();
    private final Map<String, List<ApiClient.Item>> byCat = new LinkedHashMap<>();
    private List<ApiClient.Item> currentItems = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        api = new ApiClient(this);
        kind = getIntent().getStringExtra("kind");
        setContentView(R.layout.activity_browse);

        title = findViewById(R.id.browse_title);
        catList = findViewById(R.id.browse_cats);
        grid = findViewById(R.id.browse_grid);
        loading = findViewById(R.id.browse_loading);

        catList.setLayoutManager(new LinearLayoutManager(this));
        grid.setLayoutManager(new GridLayoutManager(this, 5));

        if ("favs".equals(kind)) {
            title.setText("★ Mi Lista");
            findViewById(R.id.browse_left).setVisibility(View.GONE);
            currentItems = api.getFavItems();
            grid.setAdapter(new CardAdapter());
            loading.setVisibility(View.GONE);
            if (currentItems.isEmpty())
                Toast.makeText(this, "Mantén presionado OK sobre cualquier título para agregarlo", Toast.LENGTH_LONG).show();
            return;
        }

        title.setText(ApiClient.Item.MOVIE.equals(kind) ? "Películas" : "Series");
        loadCatalog();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if ("favs".equals(kind)) {
            currentItems = api.getFavItems();
            grid.setAdapter(new CardAdapter());
        }
    }

    private void loadCatalog() {
        pool.execute(() -> {
            try {
                List<ApiClient.Category> c = api.getCategoriesCached(kind);
                main.post(() -> {
                    loading.setVisibility(View.GONE);
                    cats.clear(); cats.addAll(c);
                    catList.setAdapter(new CatAdapter());
                    if (!cats.isEmpty()) selectCategory(cats.get(0));
                    catList.requestFocus();
                });
            } catch (ApiClient.AuthException ae) {
                main.post(() -> { api.logout(); startActivity(new Intent(this, LoginActivity.class)); finish(); });
            } catch (Exception e) {
                main.post(() -> { loading.setVisibility(View.GONE); title.setText("Error: " + e.getMessage()); });
            }
        });
    }

    private String selectedCatId = null;

    private void selectCategory(ApiClient.Category cat) {
        selectedCatId = cat.id;
        if (byCat.containsKey(cat.id)) {
            currentItems = byCat.get(cat.id);
            grid.setAdapter(new CardAdapter());
            return;
        }
        currentItems = new ArrayList<>();
        grid.setAdapter(new CardAdapter());
        final String catId = cat.id;
        pool.execute(() -> {
            try {
                List<ApiClient.Item> items = api.getItemsCached(kind, catId);
                main.post(() -> {
                    byCat.put(catId, items);
                    if (catId.equals(selectedCatId)) {
                        currentItems = items;
                        grid.setAdapter(new CardAdapter());
                    }
                });
            } catch (Exception ignored) {}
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
            List<ApiClient.Item> single = new ArrayList<>();
            single.add(it);
            PlayerActivity.playlist = single;
            Intent intent = new Intent(this, PlayerActivity.class);
            intent.putExtra("index", 0);
            startActivity(intent);
        }
    }

    private class CatAdapter extends RecyclerView.Adapter<Ui.Row> {
        @NonNull @Override public Ui.Row onCreateViewHolder(@NonNull ViewGroup p, int vt) { return Ui.Row.create(p); }
        @Override public void onBindViewHolder(@NonNull Ui.Row h, int pos) {
            ApiClient.Category c = cats.get(pos);
            h.text.setText(c.name);
            h.itemView.setOnClickListener(v -> selectCategory(c));
            h.itemView.setOnFocusChangeListener((v, has) -> { if (has) selectCategory(c); });
        }
        @Override public int getItemCount() { return cats.size(); }
    }

    private class CardAdapter extends RecyclerView.Adapter<Ui.Card> {
        @NonNull @Override public Ui.Card onCreateViewHolder(@NonNull ViewGroup p, int vt) {
            boolean poster = !ApiClient.Item.LIVE.equals(kindOf());
            return Ui.Card.create(p, poster);
        }
        private String kindOf() {
            if ("favs".equals(kind) && !currentItems.isEmpty()) return currentItems.get(0).kind;
            return kind;
        }
        @Override public void onBindViewHolder(@NonNull Ui.Card h, int pos) {
            ApiClient.Item it = currentItems.get(pos);
            h.title.setText(it.name);
            h.fav.setVisibility(api.isFav(it) ? View.VISIBLE : View.GONE);
            if (it.icon != null && !it.icon.isEmpty())
                Glide.with(h.img.getContext()).load(it.icon).placeholder(R.drawable.card_placeholder).error(R.drawable.card_placeholder).into(h.img);
            else h.img.setImageResource(R.drawable.card_placeholder);
            h.itemView.setOnClickListener(v -> open(it));
            h.itemView.setOnLongClickListener(v -> {
                boolean now = api.toggleFav(it);
                Toast.makeText(BrowseActivity.this, now ? "★ Agregado a Mi Lista" : "Quitado de Mi Lista", Toast.LENGTH_SHORT).show();
                h.fav.setVisibility(now ? View.VISIBLE : View.GONE);
                if ("favs".equals(kind)) { currentItems = api.getFavItems(); grid.setAdapter(new CardAdapter()); }
                return true;
            });
            h.itemView.setOnFocusChangeListener((v, has) ->
                    v.animate().scaleX(has ? 1.08f : 1f).scaleY(has ? 1.08f : 1f).setDuration(140).start());
        }
        @Override public int getItemCount() { return currentItems.size(); }
    }
}
