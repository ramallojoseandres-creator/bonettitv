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
 * Cliente OTT "black box". La app SOLO conoce estos endpoints (/api/ott).
 * Nunca ve el proveedor, ni URLs base, ni credenciales Xtream, ni los
 * stream_id reales: maneja tokens opacos que solo el servidor traduce.
 */
public class ApiClient {

    // ============================================================
    // URL DE TU SERVIDOR — cambia solo esta línea
    // ============================================================
    public static final String BASE_URL = "http://87.121.52.23:3000";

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
            // Cuenta vencida, desactivada o sesión revocada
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

    /** Error de autenticación/autorización (cuenta vencida o desactivada). */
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

    public void serverLogout() {
        try { http("POST", "/api/auth/logout", "{}"); } catch (Exception ignored) {}
        logout();
    }

    // ---------- Modelos ----------
    public static class Category {
        public String id; public String name;
    }

    /** Item OTT: canal, película o serie. 'token' es el ID opaco. */
    public static class Item {
        public static final String LIVE = "live", MOVIE = "movie", SERIES = "series";
        public String kind;
        public String token;   // ID opaco (reemplaza id + sourceId + credenciales)
        public String name;
        public String icon;
        public String categoryId;
        public String rating;
        public long added;

        public String favKey() { return kind + ":" + token; }
    }

    public static class Episode {
        public String token;
        public String title;
        public int season;
        public int num;
    }

    // ---------- Cuenta ----------
    public static class Account {
        public String username; public String expiresAt; public boolean blockAdult;
    }

    public Account getAccount() throws Exception {
        JSONObject o = new JSONObject(http("GET", "/api/ott/me", null));
        Account a = new Account();
        a.username = o.optString("username", getUsername());
        a.expiresAt = o.isNull("expiresAt") ? null : o.optString("expiresAt", null);
        a.blockAdult = o.optBoolean("blockAdult", true);
        return a;
    }

    // ---------- Catálogo (todo ya filtrado por el servidor) ----------
    public List<Category> getCategories(String kind) throws Exception {
        JSONArray arr = new JSONArray(http("GET", "/api/ott/categories/" + kind, null));
        List<Category> out = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.getJSONObject(i);
            Category c = new Category();
            c.id = o.optString("id");
            c.name = o.optString("name", "Sin nombre");
            out.add(c);
        }
        return out;
    }

    public List<Item> getItems(String kind, String categoryId) throws Exception {
        String path = "/api/ott/items/" + kind;
        if (categoryId != null && !categoryId.isEmpty()) path += "?categoryId=" + enc(categoryId);
        JSONArray arr = new JSONArray(http("GET", path, null));
        List<Item> out = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.getJSONObject(i);
            Item it = new Item();
            it.kind = kind;
            it.token = o.optString("token");
            it.name = o.optString("name", "");
            it.icon = o.optString("icon", "");
            it.categoryId = o.optString("categoryId", "");
            it.rating = o.optString("rating", "");
            it.added = o.optLong("added", 0);
            out.add(it);
        }
        return out;
    }

    public List<Episode> getEpisodes(Item series) throws Exception {
        JSONArray arr = new JSONArray(http("GET", "/api/ott/episodes/" + enc(series.token), null));
        List<Episode> out = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.getJSONObject(i);
            Episode ep = new Episode();
            ep.token = o.optString("token");
            ep.season = o.optInt("season", 0);
            ep.num = o.optInt("num", i + 1);
            ep.title = o.optString("title", "Episodio " + (i + 1));
            out.add(ep);
        }
        return out;
    }

    /** Resuelve la URL de reproducción just-in-time (el video va directo del CDN). */
    public String resolvePlayUrl(String token) throws Exception {
        JSONObject res = new JSONObject(http("GET", "/api/ott/play/" + enc(token), null));
        return res.getString("url");
    }


    // ---------- Caché de catálogo (pintado instantáneo la 2da vez) ----------
    private static final long CACHE_TTL_MS = 6 * 60 * 60 * 1000L; // 6 horas

    private void putCache(String key, String json) {
        prefs.edit().putString("cache:" + key, json)
                .putLong("cachets:" + key, System.currentTimeMillis()).apply();
    }

    private String getCache(String key) {
        long ts = prefs.getLong("cachets:" + key, 0);
        if (ts == 0 || System.currentTimeMillis() - ts > CACHE_TTL_MS) return null;
        return prefs.getString("cache:" + key, null);
    }

    /** Categorías con caché: devuelve al instante lo cacheado si existe y está fresco. */
    public List<Category> getCategoriesCached(String kind) throws Exception {
        String cached = getCache("cats:" + kind);
        if (cached != null) {
            try { return parseCategories(cached); } catch (Exception ignored) {}
        }
        String raw = http("GET", "/api/ott/categories/" + kind, null);
        putCache("cats:" + kind, raw);
        return parseCategories(raw);
    }

    /** Ítems con caché por categoría. */
    public List<Item> getItemsCached(String kind, String categoryId) throws Exception {
        String ckey = "items:" + kind + ":" + (categoryId == null ? "all" : categoryId);
        String cached = getCache(ckey);
        if (cached != null) {
            try { return parseItems(cached, kind); } catch (Exception ignored) {}
        }
        String path = "/api/ott/items/" + kind;
        if (categoryId != null && !categoryId.isEmpty()) path += "?categoryId=" + enc(categoryId);
        String raw = http("GET", path, null);
        putCache(ckey, raw);
        return parseItems(raw, kind);
    }

    private List<Category> parseCategories(String raw) throws Exception {
        JSONArray arr = new JSONArray(raw);
        List<Category> out = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.getJSONObject(i);
            Category c = new Category();
            c.id = o.optString("id");
            c.name = o.optString("name", "Sin nombre");
            out.add(c);
        }
        return out;
    }

    private List<Item> parseItems(String raw, String kind) throws Exception {
        JSONArray arr = new JSONArray(raw);
        List<Item> out = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.getJSONObject(i);
            Item it = new Item();
            it.kind = kind;
            it.token = o.optString("token");
            it.name = o.optString("name", "");
            it.icon = o.optString("icon", "");
            it.categoryId = o.optString("categoryId", "");
            it.rating = o.optString("rating", "");
            it.added = o.optLong("added", 0);
            out.add(it);
        }
        return out;
    }

    // ---------- Mi Lista (favoritos por dispositivo) ----------
    public Set<String> getFavKeys() {
        return new HashSet<>(prefs.getStringSet("favs", new HashSet<String>()));
    }

    public boolean isFav(Item it) { return getFavKeys().contains(it.favKey()); }

    public boolean toggleFav(Item it) {
        Set<String> keys = getFavKeys();
        boolean nowFav;
        if (keys.contains(it.favKey())) { keys.remove(it.favKey()); nowFav = false; }
        else { keys.add(it.favKey()); nowFav = true; }

        SharedPreferences.Editor e = prefs.edit().putStringSet("favs", keys);
        try {
            if (nowFav) e.putString("favitem:" + it.favKey(), itemToJson(it).toString());
            else e.remove("favitem:" + it.favKey());
        } catch (Exception ignored) {}
        e.apply();
        return nowFav;
    }

    public List<Item> getFavItems() {
        List<Item> out = new ArrayList<>();
        for (String key : getFavKeys()) {
            String raw = prefs.getString("favitem:" + key, null);
            if (raw == null) continue;
            try { out.add(itemFromJson(new JSONObject(raw))); } catch (Exception ignored) {}
        }
        out.sort((a, b) -> a.name.compareToIgnoreCase(b.name));
        return out;
    }

    // ---------- Serialización ----------
    public static JSONObject itemToJson(Item it) throws Exception {
        JSONObject o = new JSONObject();
        o.put("kind", it.kind); o.put("token", it.token); o.put("name", it.name);
        o.put("icon", it.icon); o.put("categoryId", it.categoryId);
        o.put("rating", it.rating == null ? "" : it.rating);
        o.put("added", it.added);
        return o;
    }

    public static Item itemFromJson(JSONObject o) {
        Item it = new Item();
        it.kind = o.optString("kind");
        it.token = o.optString("token");
        it.name = o.optString("name");
        it.icon = o.optString("icon");
        it.categoryId = o.optString("categoryId");
        it.rating = o.optString("rating");
        it.added = o.optLong("added", 0);
        return it;
    }

    // ---------- Último canal ----------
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

    // ---------- Continuar viendo ----------
    public static class CwEntry {
        public Item item; public String posKey; public long ts;
    }

    public void recordContinueWatching(Item displayItem, String posKey) {
        if (displayItem == null || posKey == null) return;
        try {
            JSONObject o = itemToJson(displayItem);
            o.put("_posKey", posKey);
            o.put("_ts", System.currentTimeMillis());
            prefs.edit().putString("cwitem:" + posKey, o.toString()).apply();
        } catch (Exception ignored) {}
    }

    public List<CwEntry> getContinueWatching() {
        List<CwEntry> out = new ArrayList<>();
        for (String k : prefs.getAll().keySet()) {
            if (!k.startsWith("cwitem:")) continue;
            String posKey = k.substring("cwitem:".length());
            if (getPosition(posKey) <= 0) continue;
            try {
                JSONObject o = new JSONObject(prefs.getString(k, "{}"));
                CwEntry e = new CwEntry();
                e.item = itemFromJson(o);
                e.posKey = posKey;
                e.ts = o.optLong("_ts", 0);
                out.add(e);
            } catch (Exception ignored) {}
        }
        out.sort((a, b) -> Long.compare(b.ts, a.ts));
        if (out.size() > 15) out = out.subList(0, 15);
        return out;
    }

    public void savePosition(String key, long positionMs, long durationMs) {
        if (durationMs > 0 && positionMs > durationMs * 0.95) {
            prefs.edit().remove("pos:" + key).remove("cwitem:" + key).apply();
        } else if (positionMs > 15000) {
            prefs.edit().putLong("pos:" + key, positionMs).apply();
        }
    }

    public long getPosition(String key) {
        return prefs.getLong("pos:" + key, 0);
    }

    // ---------- Categorías fijadas ----------
    public Set<String> getPinnedCats() {
        return new HashSet<>(prefs.getStringSet("pinned_cats", new HashSet<String>()));
    }

    public boolean togglePinnedCat(String key) {
        Set<String> p = getPinnedCats();
        boolean now;
        if (p.contains(key)) { p.remove(key); now = false; }
        else { p.add(key); now = true; }
        prefs.edit().putStringSet("pinned_cats", p).apply();
        return now;
    }
}
