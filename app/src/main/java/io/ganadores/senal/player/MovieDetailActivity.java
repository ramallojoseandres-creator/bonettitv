package io.ganadores.senal.player;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;

import java.util.ArrayList;
import java.util.List;

/**
 * Detalle de película: poster, título, año, duración, calificación,
 * sinopsis, género, favoritos y continuar viendo.
 */
public class MovieDetailActivity extends AppCompatActivity {

    public static ApiClient.Item movie;

    private ApiClient api;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        api = new ApiClient(this);
        setContentView(R.layout.activity_movie_detail);

        if (movie == null) { finish(); return; }

        ImageView poster = findViewById(R.id.movie_poster);
        TextView title = findViewById(R.id.movie_title);
        TextView meta = findViewById(R.id.movie_meta);
        TextView genre = findViewById(R.id.movie_genre);
        TextView synopsis = findViewById(R.id.movie_synopsis);
        Button btnPlay = findViewById(R.id.btn_play);
        Button btnFav = findViewById(R.id.btn_fav);

        title.setText(movie.name);

        List<String> metaParts = new ArrayList<>();
        if (!movie.year.isEmpty()) metaParts.add(movie.year);
        if (movie.durationMin > 0) metaParts.add(movie.durationMin + " min");
        if (!movie.rating.isEmpty()) metaParts.add("★ " + movie.rating);
        meta.setText(android.text.TextUtils.join("  ·  ", metaParts));

        genre.setText(movie.genre);
        genre.setVisibility(movie.genre.isEmpty() ? View.GONE : View.VISIBLE);

        synopsis.setText(movie.synopsis.isEmpty() ? "Sin descripción disponible." : movie.synopsis);

        if (movie.icon != null && !movie.icon.isEmpty()) {
            Glide.with(this).load(movie.icon).diskCacheStrategy(DiskCacheStrategy.ALL)
                    .placeholder(R.drawable.card_placeholder).into(poster);
        }

        updateFavButton(btnFav);
        btnFav.setOnClickListener(v -> {
            boolean now = api.toggleFavorite(movie);
            Toast.makeText(this, now ? "★ Agregado a Favoritos" : "Quitado de Favoritos", Toast.LENGTH_SHORT).show();
            updateFavButton(btnFav);
        });

        btnPlay.setOnClickListener(v -> {
            List<ApiClient.Item> single = new ArrayList<>();
            single.add(movie);
            PlayerActivity.playlist = single;
            Intent i = new Intent(this, PlayerActivity.class);
            i.putExtra("index", 0);
            startActivity(i);
        });
        btnPlay.requestFocus();
    }

    private void updateFavButton(Button btnFav) {
        btnFav.setText(api.isFavCached(movie) ? "★ En Favoritos" : "☆ Favoritos");
    }
}
