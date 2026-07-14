package io.ganadores.senal.player;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;

/**
 * Detalle de serie: poster, temporadas, capítulos, descripción y lista de
 * episodios. OK sobre un episodio reproduce (con "continuar viendo").
 */
public class SeriesActivity extends AppCompatActivity {

    public static ApiClient.Item series;

    private ApiClient api;
    private final List<ApiClient.Episode> episodes = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        api = new ApiClient(this);
        setContentView(R.layout.activity_series);

        if (series == null) { finish(); return; }

        TextView title = findViewById(R.id.series_title);
        TextView meta = findViewById(R.id.series_meta);
        TextView synopsis = findViewById(R.id.series_synopsis);
        ImageView poster = findViewById(R.id.series_poster);
        Button btnFav = findViewById(R.id.btn_fav);
        ProgressBar loading = findViewById(R.id.series_loading);
        RecyclerView list = findViewById(R.id.series_episodes);

        title.setText(series.name);

        List<String> metaParts = new ArrayList<>();
        if (series.seasons > 0) metaParts.add(series.seasons + " temporadas");
        if (series.episodeCount > 0) metaParts.add(series.episodeCount + " capítulos");
        if (!series.rating.isEmpty()) metaParts.add("★ " + series.rating);
        meta.setText(android.text.TextUtils.join("  ·  ", metaParts));

        synopsis.setText(series.synopsis);
        synopsis.setVisibility(series.synopsis.isEmpty() ? View.GONE : View.VISIBLE);

        updateFavButton(btnFav);
        btnFav.setOnClickListener(v -> {
            boolean now = api.toggleFavorite(series);
            Toast.makeText(this, now ? "★ Agregado a Favoritos" : "Quitado de Favoritos", Toast.LENGTH_SHORT).show();
            updateFavButton(btnFav);
        });

        if (series.icon != null && !series.icon.isEmpty()) {
            Glide.with(this).load(series.icon).diskCacheStrategy(DiskCacheStrategy.ALL)
                    .placeholder(R.drawable.card_placeholder).into(poster);
        }

        list.setLayoutManager(new LinearLayoutManager(this));

        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                List<ApiClient.Episode> eps = api.getEpisodes(series);
                new Handler(Looper.getMainLooper()).post(() -> {
                    loading.setVisibility(View.GONE);
                    episodes.clear();
                    episodes.addAll(eps);
                    list.setAdapter(new EpAdapter());
                    list.requestFocus();
                });
            } catch (Exception e) {
                new Handler(Looper.getMainLooper()).post(() -> {
                    loading.setVisibility(View.GONE);
                    title.setText(series.name + " — Error: " + e.getMessage());
                });
            }
        });
    }

    private void updateFavButton(Button btnFav) {
        btnFav.setText(api.isFavCached(series) ? "★ En Favoritos" : "☆ Favoritos");
    }

    private class EpAdapter extends RecyclerView.Adapter<Ui.Row> {
        @NonNull @Override
        public Ui.Row onCreateViewHolder(@NonNull ViewGroup p, int vt) {
            return Ui.Row.create(p);
        }
        @Override
        public void onBindViewHolder(@NonNull Ui.Row h, int pos) {
            ApiClient.Episode ep = episodes.get(pos);
            String resume = api.getPosition("ep:" + ep.id) > 0 ? "  · ⏸ continuar" : "";
            h.text.setText("T" + ep.season + " E" + ep.num + " — " + ep.title + resume);
            h.itemView.setOnClickListener(v -> {
                PlayerActivity.episodePlaylist = episodes;
                Intent i = new Intent(SeriesActivity.this, PlayerActivity.class);
                i.putExtra("episodeIndex", pos);
                startActivity(i);
            });
        }
        @Override
        public int getItemCount() { return episodes.size(); }
    }
}
