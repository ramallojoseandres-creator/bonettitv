package io.ganadores.senal.player;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Cliente REST del backend SEÑAL. Consume únicamente los endpoints publicados
 * (ver API_CONTRACT.md) — nunca habla con Xtream directamente ni almacena
 * usuario/contraseña del proveedor. Solo persiste JWT, preferencias,
 * favoritos e historial local (como respaldo/caché de lo que ya sirve la API).
 */
public class ApiClient {

    // ============================================================
    // URL DEL SERVIDOR — cambia solo esta línea
    // ============================================================
    public static final String BASE_URL = "http://185.192.20.245:3000";

    public static final int PAGE_SIZE = 60;

    private static final String PREFS = "senal_player";
    private final SharedPreferences prefs;

    public ApiClient(Context ctx) {
        prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public String getToken() { return prefs.getString("token", null); }
    public boolean isLoggedIn() { return getToken() != null; }
    public void logout() { prefs.edit().remove("token").apply(); }
    public String getUsername() { return prefs.getString("username", ""); }

    private static String enc(String s) {
        try { return URLEncoder.encode(s, "UTF-8"); } catch (Exception e) { return s; }
    }

    // ---------- HTTP ----------
    private String http(String method, String path, String jsonBody) throws Exception {
        URL url = new URL(BASE_URL + path);
        HttpURLConnection c = (HttpURLConnection) url.openConnection();
        c.setRequestMethod(method);
        c.setConnectTimeout(12000);
        c.setReadTimeout(25000);
        c.setRequestProperty("Accept", "application/json");
        String token = getToken();
        if (token != null) c.setRequestProperty("Authorization", "Bearer " + token);

        if (jsonBody != null) {
            c.setRequestProperty("Content-Type", "application/json");
            c.setDoOutput(true);
            try (OutputStream os = c.getOutputStream()) {
                os.write(jsonBody.getBytes(StandardCharsets.UTF_8));
            }
        }

        int code = c.getResponseCode();
        BufferedReader br = new BufferedReader(new InputStreamReader(
                code >= 400 ? c.getErrorStream() : c.getInputStream(), StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = br.readLine()) != null) sb.append(line);
        br.close();
        c.disconnect();

        if (code == 401 || code == 403) {
            throw new AuthException(code, parseError(sb.toString(), "Sesión no válida"));
        }
        if (code >= 400) {
            throw new Exception(parseError(sb.toString(), "Error " + code));
        }
        return sb.toString();
    }

    private String parseError(String body, String fallback) {
        try { return new JSONObject(body).optString("error", fallback); }
        catch (Exception e) { return fallback; }
    }

    /** Error de autenticación/autorización (token vencido o inválido). */
    public static class AuthException extends Exception {
        public final int code;
        public AuthException(int code, String msg) { super(msg); this.code = code; }
    }

    // ---------- Auth ----------
    public void login(String username, String password) throws Exception {
        JSONObject body = new JSONObject();
        body.put("username", username);
        body.put("password", password);
        JSONObject res = new JSONObject(http("POST", "/api/auth/login", body.toString()));
        prefs.edit().putString("token", res.getString("token"))
                .putString("username", username).apply();
    }

    // ---------- Modelos ----------
    public static class Category {
        public String id; public String name;
    }

    public static class Program {
        public String title; public String start; public String end;
        public boolean isEmpty() { return title == null || title.isEmpty(); }
    }

    public static class Item {
        public static final String LIVE = "live", MOVIE = "movie", SERIES = "series";
        public String kind;
        public String id;
        public String name;
        public String icon;
        public String categoryId;
        public String categoryName;
        public int channelNumber;
        public Program epgNow;
        public Program epgNext;
        public String year;
        public int durationMin;
        public String rating;
        public String synopsis;
        public String genre;
        public int seasons;
        public int episodeCount;
        public long added;

        public String favKey() { return kind + ":" + id; }
    }

    public static class Episode {
        public String id;
        public String title;
        public int season;
        public int num;
        public int durationMin;
        public String synopsis;
    }

    public static class CatalogPage {
        public final List<Category> categories = new ArrayList<>();
        public final List<Item> items = new ArrayList<>();
        public boolean hasMore;
    }

    public static class CwEntry {
        public Item item;
        public long positionMs;
        public long durationMs;
    }

    // ---------- Parsing defensivo (tolera distintos nombres de campo) ----------
    private static String firstString(JSONObject o, String... keys) {
        for (String k : keys) {
            String v = o.optString(k, null);
            if (v != null && !v.isEmpty() && !"null".equals(v)) return v;
        }
        return "";
    }

    private static JSONArray firstArray(JSONObject o, String... keys) {
        for (String k : keys) {
            JSONArray a = o.optJSONArray(k);
            if (a != null) return a;
        }
        return null;
    }

    private static Program parseProgram(JSONObject o, String... keys) {
        for (String k : keys) {
            JSONObject p = o.optJSONObject(k);
            if (p != null) {
                Program pr = new Program();
                pr.title = firstString(p, "title", "name");
                pr.start = firstString(p, "start", "startTime", "start_time");
                pr.end = firstString(p, "end", "endTime", "end_time");
                return pr;
            }
        }
        return null;
    }

    private Item parseItem(JSONObject o, String kind) {
        Item it = new Item();
        it.kind = kind;
        it.id = firstString(o, "id", "_id", "token");
        it.name = firstString(o, "name", "title");
        it.icon = firstString(o, "logo", "icon", "poster", "cover", "image");
        it.categoryId = firstString(o, "categoryId", "category_id", "category");
        it.categoryName = firstString(o, "categoryName", "category_name");
        String chNum = firstString(o, "number", "channelNumber", "channel_num");
        try { it.channelNumber = chNum.isEmpty() ? 0 : Integer.parseInt(chNum.trim()); } catch (Exception ignored) {}
        it.epgNow = parseProgram(o, "epgNow", "current", "now");
        it.epgNext = parseProgram(o, "epgNext", "next");
        it.year = firstString(o, "year", "releaseYear");
        String dur = firstString(o, "duration", "runtime");
        try { it.durationMin = dur.isEmpty() ? 0 : Integer.parseInt(dur.replaceAll("[^0-9]", "")); } catch (Exception ignored) {}
        it.rating = firstString(o, "rating", "imdbRating");
        it.synopsis = firstString(o, "synopsis", "description", "plot");
        it.genre = firstString(o, "genre", "genres");
        it.seasons = o.optInt("seasons", o.optInt("seasonCount", 0));
        it.episodeCount = o.optInt("episodes", o.optInt("episodeCount", 0));
        it.added = o.optLong("added", o.optLong("createdAt", 0));
        return it;
    }

    private CatalogPage parseCatalogPage(String raw, String kind) throws Exception {
        CatalogPage page = new CatalogPage();
        JSONArray itemsArr;
        if (raw.trim().startsWith("[")) {
            itemsArr = new JSONArray(raw);
            page.hasMore = itemsArr.length() >= PAGE_SIZE;
        } else {
            JSONObject root = new JSONObject(raw);
            itemsArr = firstArray(root, "items", "data", "channels", "movies", "series", "results");
            if (itemsArr == null) itemsArr = new JSONArray();
            JSONArray catsArr = firstArray(root, "categories");
            if (catsArr != null) {
                for (int i = 0; i < catsArr.length(); i++) {
                    JSONObject co = catsArr.getJSONObject(i);
                    Category c = new Category();
                    c.id = firstString(co, "id", "_id");
                    c.name = firstString(co, "name", "title");
                    if (!c.name.isEmpty()) page.categories.add(c);
                }
            }
            int total = root.optInt("total", root.optInt("totalCount", -1));
            int page_ = root.optInt("page", 1);
            int limit = root.optInt("limit", PAGE_SIZE);
            page.hasMore = total >= 0 ? (long) page_ * limit < total : itemsArr.length() >= limit;
        }
        for (int i = 0; i < itemsArr.length(); i++) {
            page.items.add(parseItem(itemsArr.getJSONObject(i), kind));
        }
        return page;
    }

    // ---------- Catálogo ----------
    public CatalogPage getCatalogPage(String kind, String categoryId, int page, boolean useCache) throws Exception {
        String cacheKey = "catalog:" + kind + ":" + (categoryId == null ? "all" : categoryId) + ":" + page;
        long ttl = Item.LIVE.equals(kind) ? 2 * 60 * 1000L : 6 * 60 * 60 * 1000L;
        if (useCache) {
            String cached = getCache(cacheKey, ttl);
            if (cached != null) {
                try { return parseCatalogPage(cached, kind); } catch (Exception ignored) {}
            }
        }
        StringBuilder path = new StringBuilder("/api/catalog/").append(kind)
                .append("?page=").append(page).append("&limit=").append(PAGE_SIZE);
        if (categoryId != null && !categoryId.isEmpty()) path.append("&category=").append(enc(categoryId));
        String raw = http("GET", path.toString(), null);
        putCache(cacheKey, raw);
        return parseCatalogPage(raw, kind);
    }

    /** Categorías de un catálogo (se derivan de la primera página, sin filtro). */
    public List<Category> getCategories(String kind) throws Exception {
        CatalogPage first = getCatalogPage(kind, null, 1, true);
        return first.categories;
    }

    public List<Episode> getEpisodes(Item series) throws Exception {
        String raw = http("GET", "/api/catalog/series/" + enc(series.id), null);
        List<Episode> out = new ArrayList<>();
        JSONObject root = new JSONObject(raw);
        JSONArray arr = firstArray(root, "episodes", "items");
        if (arr == null) arr = new JSONArray();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.getJSONObject(i);
            Episode ep = new Episode();
            ep.id = firstString(o, "id", "_id", "token");
            ep.season = o.optInt("season", 0);
            ep.num = o.optInt("num", o.optInt("episode", i + 1));
            ep.title = firstString(o, "title", "name");
            if (ep.title.isEmpty()) ep.title = "Episodio " + (i + 1);
            ep.durationMin = o.optInt("duration", o.optInt("runtime", 0));
            ep.synopsis = firstString(o, "synopsis", "description", "plot");
            out.add(ep);
        }
        return out;
    }

    // ---------- Búsqueda ----------
    public List<Item> search(String query, String type) throws Exception {
        StringBuilder path = new StringBuilder("/api/search?q=").append(enc(query));
        if (type != null) path.append("&type=").append(enc(type));
        String raw = http("GET", path.toString(), null);
        return parseCatalogPageMixed(raw).items;
    }

    // ---------- Reproducción ----------
    public String resolvePlayUrl(String kind, String id) throws Exception {
        JSONObject body = new JSONObject();
        body.put("kind", kind);
        JSONObject res = new JSONObject(http("POST", "/api/playback/" + enc(id), body.toString()));
        return res.getString("url");
    }

    /** Reporta progreso de reproducción (respalda "continuar viendo" e historial en el servidor). */
    public void reportProgress(String kind, String id, long positionMs, long durationMs) {
        try {
            JSONObject body = new JSONObject();
            body.put("kind", kind);
            body.put("position", positionMs);
            body.put("duration", durationMs);
            http("POST", "/api/playback/" + enc(id), body.toString());
        } catch (Exception ignored) {}
    }

    // ---------- Favoritos (sincronizados con el servidor) ----------
    public List<Item> getFavorites() throws Exception {
        String raw = http("GET", "/api/favorites", null);
        CatalogPage page = parseCatalogPageMixed(raw);
        putFavCache(page.items);
        return page.items;
    }

    /** Copia local instantánea (mientras se refresca desde el servidor). */
    public List<Item> getFavoritesCached() {
        return readItemListPref("favs_cache");
    }

    public boolean toggleFavorite(Item it) {
        boolean nowFav = !isFavCached(it);
        try {
            JSONObject body = new JSONObject();
            body.put("kind", it.kind);
            body.put("id", it.id);
            body.put("action", nowFav ? "add" : "remove");
            http("POST", "/api/favorites", body.toString());
        } catch (Exception ignored) {}
        Set<String> keys = getFavKeys();
        if (nowFav) keys.add(it.favKey()); else keys.remove(it.favKey());
        prefs.edit().putStringSet("fav_keys", keys).apply();
        List<Item> cached = readItemListPref("favs_cache");
        cached.removeIf(x -> x.favKey().equals(it.favKey()));
        if (nowFav) cached.add(it);
        writeItemListPref("favs_cache", cached);
        return nowFav;
    }

    private Set<String> getFavKeys() {
        return new HashSet<>(prefs.getStringSet("fav_keys", new HashSet<>()));
    }

    public boolean isFavCached(Item it) { return getFavKeys().contains(it.favKey()); }

    // ---------- Historial ("Recientes") ----------
    public List<Item> getHistory() throws Exception {
        String raw = http("GET", "/api/history", null);
        CatalogPage page = parseCatalogPageMixed(raw);
        writeItemListPref("history_cache", page.items);
        return page.items;
    }

    public List<Item> getHistoryCached() { return readItemListPref("history_cache"); }

    // ---------- Continuar viendo ----------
    public List<CwEntry> getContinueWatching() throws Exception {
        String raw = http("GET", "/api/continue", null);
        List<CwEntry> out = new ArrayList<>();
        JSONArray arr;
        if (raw.trim().startsWith("[")) arr = new JSONArray(raw);
        else arr = firstArray(new JSONObject(raw), "items", "data");
        if (arr == null) arr = new JSONArray();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.getJSONObject(i);
            CwEntry e = new CwEntry();
            String kind = firstString(o, "kind", "type");
            JSONObject itemObj = o.optJSONObject("item");
            e.item = parseItem(itemObj != null ? itemObj : o, kind.isEmpty() ? Item.MOVIE : kind);
            e.positionMs = o.optLong("position", 0);
            e.durationMs = o.optLong("duration", 0);
            out.add(e);
        }
        writeCwListPref(out);
        return out;
    }

    public List<CwEntry> getContinueWatchingCached() { return readCwListPref(); }

    private CatalogPage parseCatalogPageMixed(String raw) throws Exception {
        CatalogPage page = new CatalogPage();
        JSONArray arr;
        if (raw.trim().startsWith("[")) arr = new JSONArray(raw);
        else arr = firstArray(new JSONObject(raw), "items", "data", "favorites", "results");
        if (arr == null) arr = new JSONArray();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.getJSONObject(i);
            String kind = firstString(o, "kind", "type");
            page.items.add(parseItem(o, kind.isEmpty() ? Item.MOVIE : kind));
        }
        return page;
    }

    // ---------- Caché de catálogo (pintado instantáneo la 2da vez) ----------
    private void putCache(String key, String json) {
        prefs.edit().putString("cache:" + key, json)
                .putLong("cachets:" + key, System.currentTimeMillis()).apply();
    }

    private String getCache(String key, long ttlMs) {
        long ts = prefs.getLong("cachets:" + key, 0);
        if (ts == 0 || System.currentTimeMillis() - ts > ttlMs) return null;
        return prefs.getString("cache:" + key, null);
    }

    private void putFavCache(List<Item> items) {
        Set<String> keys = new HashSet<>();
        for (Item it : items) keys.add(it.favKey());
        prefs.edit().putStringSet("fav_keys", keys).apply();
        writeItemListPref("favs_cache", items);
    }

    // ---------- Serialización de listas de Item en preferencias ----------
    private static JSONObject itemToJson(Item it) throws Exception {
        JSONObject o = new JSONObject();
        o.put("kind", it.kind); o.put("id", it.id); o.put("name", it.name);
        o.put("icon", it.icon); o.put("categoryId", it.categoryId); o.put("categoryName", it.categoryName);
        o.put("channelNumber", it.channelNumber);
        o.put("year", it.year); o.put("durationMin", it.durationMin);
        o.put("rating", it.rating); o.put("synopsis", it.synopsis); o.put("genre", it.genre);
        o.put("seasons", it.seasons); o.put("episodeCount", it.episodeCount);
        o.put("added", it.added);
        return o;
    }

    private static Item itemFromJson(JSONObject o) {
        Item it = new Item();
        it.kind = o.optString("kind");
        it.id = o.optString("id");
        it.name = o.optString("name");
        it.icon = o.optString("icon");
        it.categoryId = o.optString("categoryId");
        it.categoryName = o.optString("categoryName");
        it.channelNumber = o.optInt("channelNumber", 0);
        it.year = o.optString("year");
        it.durationMin = o.optInt("durationMin", 0);
        it.rating = o.optString("rating");
        it.synopsis = o.optString("synopsis");
        it.genre = o.optString("genre");
        it.seasons = o.optInt("seasons", 0);
        it.episodeCount = o.optInt("episodeCount", 0);
        it.added = o.optLong("added", 0);
        return it;
    }

    private void writeItemListPref(String key, List<Item> items) {
        try {
            JSONArray arr = new JSONArray();
            for (Item it : items) arr.put(itemToJson(it));
            prefs.edit().putString(key, arr.toString()).apply();
        } catch (Exception ignored) {}
    }

    private List<Item> readItemListPref(String key) {
        List<Item> out = new ArrayList<>();
        String raw = prefs.getString(key, null);
        if (raw == null) return out;
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) out.add(itemFromJson(arr.getJSONObject(i)));
        } catch (Exception ignored) {}
        return out;
    }

    private void writeCwListPref(List<CwEntry> list) {
        try {
            JSONArray arr = new JSONArray();
            for (CwEntry e : list) {
                JSONObject o = itemToJson(e.item);
                o.put("_pos", e.positionMs);
                o.put("_dur", e.durationMs);
                arr.put(o);
            }
            prefs.edit().putString("continue_cache", arr.toString()).apply();
        } catch (Exception ignored) {}
    }

    private List<CwEntry> readCwListPref() {
        List<CwEntry> out = new ArrayList<>();
        String raw = prefs.getString("continue_cache", null);
        if (raw == null) return out;
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                CwEntry e = new CwEntry();
                e.item = itemFromJson(o);
                e.positionMs = o.optLong("_pos", 0);
                e.durationMs = o.optLong("_dur", 0);
                out.add(e);
            }
        } catch (Exception ignored) {}
        return out;
    }

    // ---------- Último canal (continuidad de zapping entre sesiones) ----------
    public void saveLastLive(Item it) {
        try { prefs.edit().putString("last_live", itemToJson(it).toString()).apply(); }
        catch (Exception ignored) {}
    }

    public Item getLastLive() {
        String raw = prefs.getString("last_live", null);
        if (raw == null) return null;
        try { return itemFromJson(new JSONObject(raw)); }
        catch (Exception e) { return null; }
    }

    // ---------- Categorías fijadas (preferencia local) ----------
    public Set<String> getPinnedCats() {
        return new HashSet<>(prefs.getStringSet("pinned_cats", new HashSet<>()));
    }

    public boolean togglePinnedCat(String key) {
        Set<String> p = getPinnedCats();
        boolean now;
        if (p.contains(key)) { p.remove(key); now = false; }
        else { p.add(key); now = true; }
        prefs.edit().putStringSet("pinned_cats", p).apply();
        return now;
    }

    // ---------- Posición local de reproducción (respaldo instantáneo) ----------
    public void savePosition(String key, long positionMs, long durationMs) {
        if (durationMs > 0 && positionMs > durationMs * 0.95) {
            prefs.edit().remove("pos:" + key).apply();
        } else if (positionMs > 15000) {
            prefs.edit().putLong("pos:" + key, positionMs).apply();
        }
    }

    public long getPosition(String key) {
        return prefs.getLong("pos:" + key, 0);
    }
}
