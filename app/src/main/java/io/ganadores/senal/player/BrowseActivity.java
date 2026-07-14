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
import com.bumptech.glide.load.engine.DiskCacheStrategy;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Películas / Series / Favoritos / Continuar viendo / Recientes. */
public class BrowseActivity extends AppCompatActivity {

    private ApiClient api;
    private final ExecutorService pool = Executors.newFixedThreadPool(2);
    private final Handler main = new Handler(Looper.getMainLooper());

    private String kind;
    private boolean flat; // favs/history/continue: sin categorías, sin paginado
    private RecyclerView catList, grid;
    private ProgressBar loading;
    private TextView title;

    private final List<ApiClient.Category> cats = new ArrayList<>();

    private static class CatState {
        final List<ApiClient.Item> items = new ArrayList<>();
        int nextPage = 1;
        boolean hasMore = true;
        boolean loading = false;
    }

    private final Map<String, CatState> byCat = new LinkedHashMap<>();
    private String selectedCatId = null;
    private List<ApiClient.Item> currentItems = new ArrayList<>();
    private final Map<String, ApiClient.CwEntry> cwByKey = new LinkedHashMap<>();
    private CardAdapter gridAdapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        api = new ApiClient(this);
        kind = getIntent().getStringExtra("kind");
        flat = "favs".equals(kind) || "history".equals(kind) || "continue".equals(kind);
        setContentView(R.layout.activity_browse);

        title = findViewById(R.id.browse_title);
        catList = findViewById(R.id.browse_cats);
        grid = findViewById(R.id.browse_grid);
        loading = findViewById(R.id.browse_loading);

        catList.setLayoutManager(new LinearLayoutManager(this));
        grid.setLayoutManager(new GridLayoutManager(this, 5));

        if (flat) {
            findViewById(R.id.browse_left).setVisibility(View.GONE);
            title.setText("favs".equals(kind) ? "★ Favoritos"
                    : "continue".equals(kind) ? "⏯ Continuar viendo" : "🕒 Recientes");
            loadFlat();
            return;
        }

        title.setText(ApiClient.Item.MOVIE.equals(kind) ? "Películas" : "Series");

        grid.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                GridLayoutManager lm = (GridLayoutManager) rv.getLayoutManager();
                if (lm == null || dy <= 0) return;
                int last = lm.findLastVisibleItemPosition();
                CatState st = byCat.get(selectedCatId);
                if (st != null && last >= st.items.size() - 15) loadNextPage(selectedCatId);
            }
        });

        loadCategories();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (flat) loadFlat();
    }

    private void loadFlat() {
        List<ApiClient.Item> cached = "favs".equals(kind) ? api.getFavoritesCached()
                : "history".equals(kind) ? api.getHistoryCached()
                : cwItemsFromCache();
        if (!cached.isEmpty()) { currentItems = cached; renderFlat(); }
        else loading.setVisibility(View.VISIBLE);

        pool.execute(() -> {
            try {
                List<ApiClient.Item> fresh;
                if ("favs".equals(kind)) fresh = api.getFavorites();
                else if ("history".equals(kind)) fresh = api.getHistory();
                else {
                    List<ApiClient.CwEntry> cw = api.getContinueWatching();
                    fresh = new ArrayList<>();
                    cwByKey.clear();
                    for (ApiClient.CwEntry e : cw) { fresh.add(e.item); cwByKey.put(e.item.favKey(), e); }
                }
                final List<ApiClient.Item> finalFresh = fresh;
                main.post(() -> {
                    loading.setVisibility(View.GONE);
                    currentItems = finalFresh;
                    renderFlat();
                    if (currentItems.isEmpty() && "favs".equals(kind))
                        Toast.makeText(this, "Mantén presionado OK sobre cualquier título para agregarlo", Toast.LENGTH_LONG).show();
                });
            } catch (Exception e) {
                main.post(() -> loading.setVisibility(View.GONE));
            }
        });
    }

    private List<ApiClient.Item> cwItemsFromCache() {
        List<ApiClient.Item> out = new ArrayList<>();
        cwByKey.clear();
        for (ApiClient.CwEntry e : api.getContinueWatchingCached()) { out.add(e.item); cwByKey.put(e.item.favKey(), e); }
        return out;
    }

    private void renderFlat() {
        gridAdapter = new CardAdapter();
        grid.setAdapter(gridAdapter);
    }

    private void loadCategories() {
        pool.execute(() -> {
            try {
                List<ApiClient.Category> c = api.getCategories(kind);
                main.post(() -> {
                    loading.setVisibility(View.GONE);
                    cats.clear(); cats.addAll(c);
                    catList.setAdapter(new CatAdapter());
                    if (!cats.isEmpty()) selectCategory(cats.get(0).id);
                    catList.requestFocus();
                });
            } catch (ApiClient.AuthException ae) {
                main.post(() -> { api.logout(); startActivity(new Intent(this, LoginActivity.class)); finish(); });
            } catch (Exception e) {
                main.post(() -> { loading.setVisibility(View.GONE); title.setText("Error: " + e.getMessage()); });
            }
        });
    }

    private void selectCategory(String catId) {
        selectedCatId = catId;
        CatState st = byCat.get(catId);
        if (st == null) {
            st = new CatState();
            byCat.put(catId, st);
            currentItems = st.items;
            renderFlat();
            loadNextPage(catId);
        } else {
            currentItems = st.items;
            renderFlat();
        }
    }

    private void loadNextPage(String catId) {
        if (catId == null) return;
        CatState st = byCat.get(catId);
        if (st == null || st.loading || !st.hasMore) return;
        st.loading = true;
        int page = st.nextPage;
        pool.execute(() -> {
            try {
                ApiClient.CatalogPage cp = api.getCatalogPage(kind, catId, page, true);
                main.post(() -> {
                    st.items.addAll(cp.items);
                    st.hasMore = cp.hasMore;
                    st.nextPage = page + 1;
                    st.loading = false;
                    if (catId.equals(selectedCatId) && gridAdapter != null) gridAdapter.notifyDataSetChanged();
                });
            } catch (Exception e) {
                main.post(() -> st.loading = false);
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

    private class CatAdapter extends RecyclerView.Adapter<Ui.Row> {
        @NonNull @Override public Ui.Row onCreateViewHolder(@NonNull ViewGroup p, int vt) { return Ui.Row.create(p); }
        @Override public void onBindViewHolder(@NonNull Ui.Row h, int pos) {
            ApiClient.Category c = cats.get(pos);
            boolean selected = c.id.equals(selectedCatId);
            h.text.setText(c.name);
            h.text.setTextColor(selected ? Ui.COLOR_TURQUOISE : Ui.COLOR_TEXT);
            h.itemView.setOnClickListener(v -> selectCategory(c.id));
            h.itemView.setOnFocusChangeListener((v, has) -> { if (has) selectCategory(c.id); });
        }
        @Override public int getItemCount() { return cats.size(); }
    }

    private class CardAdapter extends RecyclerView.Adapter<Ui.Card> {
        @NonNull @Override public Ui.Card onCreateViewHolder(@NonNull ViewGroup p, int vt) {
            boolean poster = !ApiClient.Item.LIVE.equals(kindOf());
            return Ui.Card.create(p, poster);
        }
        private String kindOf() {
            if (flat && !currentItems.isEmpty()) return currentItems.get(0).kind;
            return kind;
        }
        @Override public void onBindViewHolder(@NonNull Ui.Card h, int pos) {
            ApiClient.Item it = currentItems.get(pos);
            h.title.setText(it.name);
            h.fav.setVisibility(api.isFavCached(it) ? View.VISIBLE : View.GONE);

            ApiClient.CwEntry cw = cwByKey.get(it.favKey());
            if (cw != null && cw.durationMs > 0) {
                h.progress.setVisibility(View.VISIBLE);
                h.itemView.post(() -> {
                    ViewGroup.LayoutParams lp = h.progress.getLayoutParams();
                    int w = h.img.getWidth();
                    if (w > 0) {
                        lp.width = (int) (w * Math.min(1f, cw.positionMs / (float) cw.durationMs));
                        h.progress.setLayoutParams(lp);
                    }
                });
            } else {
                h.progress.setVisibility(View.GONE);
            }

            if (!it.rating.isEmpty()) { h.badge.setText("★ " + it.rating); h.badge.setVisibility(View.VISIBLE); }
            else h.badge.setVisibility(View.GONE);

            if (it.icon != null && !it.icon.isEmpty())
                Glide.with(h.img.getContext()).load(it.icon).diskCacheStrategy(DiskCacheStrategy.ALL)
                        .placeholder(R.drawable.card_placeholder).error(R.drawable.card_placeholder).into(h.img);
            else h.img.setImageResource(R.drawable.card_placeholder);

            h.itemView.setOnClickListener(v -> open(it));
            h.itemView.setOnLongClickListener(v -> {
                boolean now = api.toggleFavorite(it);
                Toast.makeText(BrowseActivity.this, now ? "★ Agregado a Favoritos" : "Quitado de Favoritos", Toast.LENGTH_SHORT).show();
                h.fav.setVisibility(now ? View.VISIBLE : View.GONE);
                if ("favs".equals(kind)) loadFlat();
                return true;
            });
            h.itemView.setOnFocusChangeListener((v, has) ->
                    v.animate().scaleX(has ? 1.08f : 1f).scaleY(has ? 1.08f : 1f).setDuration(140).start());
        }
        @Override public int getItemCount() { return currentItems.size(); }
    }
}
