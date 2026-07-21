package io.ganadores.senal.player;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;

/**
 * Cliente OTT real: login, y la playlist M3U (que trae canales, películas
 * y series juntos, agrupados por "group-title"). La playlist se descarga
 * una vez, se cachea en disco y todo el catálogo (categorías, items,
 * episodios, URL de reproducción) se sirve desde esa copia local.
 */
public class ApiClient {

    // ============================================================
    // URL DE TU SERVIDOR — cambia solo esta línea
    // ============================================================
    public static final String BASE_URL = "http://185.192.20.245:3000";

    private static final String PREFS = "senal_player";
    private final SharedPreferences prefs;

    public ApiClient(Context ctx) {
        prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public String getToken() { return prefs.getString("token", null); }
    public boolean isLoggedIn() { return getToken() != null; }

    public void logout() {
        prefs.edit().remove("token").remove("playlist_raw").remove("playlist_ts").apply();
        parsedCache = null;
    }

    public String getUsername() { return prefs.getString("username", ""); }

    // ---------- HTTP (JSON) ----------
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

    /** Item OTT: canal, película o "carpeta" de serie. 'token' es la URL
     *  directa del stream (o, para series, un id local del contenedor). */
    public static class Item {
        public static final String LIVE = "live", MOVIE = "movie", SERIES = "series";
        public String kind;
        public String token;
        public String name;
        public String icon;
        public String categoryId;
        public String rating;
        public long added;

        public String favKey() { return kind + ":" + token; }
    }

    public static class Episode {
        public String token;   // URL directa del stream del episodio
        public String title;
        public int season;
        public int num;
    }

    // ---------- Playlist M3U: única fuente del catálogo ----------
    private static final long PLAYLIST_TTL_MS = 6 * 60 * 60 * 1000L; // 6 horas

    private static final Pattern ATTR_GROUP = Pattern.compile("group-title=\"([^\"]*)\"", Pattern.CASE_INSENSITIVE);
    private static final Pattern ATTR_LOGO = Pattern.compile("tvg-logo=\"([^\"]*)\"", Pattern.CASE_INSENSITIVE);
    private static final Pattern SXXEXX = Pattern.compile("(?i)^(.*?)[\\s._-]*S(\\d{1,2})[\\s._-]*E(\\d{1,3})\\b(.*)$");

    private static class Parsed {
        final Map<String, List<Category>> catsByKind = new LinkedHashMap<>();
        final Map<String, List<Item>> itemsByKindCat = new LinkedHashMap<>();
        final Map<String, List<Item>> itemsByKindAll = new LinkedHashMap<>();
        final Map<String, List<Episode>> episodesBySeries = new LinkedHashMap<>();
    }

    private Parsed parsedCache;

    private synchronized Parsed ensurePlaylist() throws Exception {
        if (parsedCache != null) return parsedCache;
        String raw = getCachedPlaylist();
        if (raw == null) {
            raw = fetchPlaylistM3U();
            putCachedPlaylist(raw);
        }
        parsedCache = parseM3U(raw);
        return parsedCache;
    }

    private String getCachedPlaylist() {
        long ts = prefs.getLong("playlist_ts", 0);
        if (ts == 0 || System.currentTimeMillis() - ts > PLAYLIST_TTL_MS) return null;
        return prefs.getString("playlist_raw", null);
    }

    private void putCachedPlaylist(String raw) {
        prefs.edit().putString("playlist_raw", raw)
                .putLong("playlist_ts", System.currentTimeMillis()).apply();
    }

    private String fetchPlaylistM3U() throws Exception {
        URL url = new URL(BASE_URL + "/playlist.m3u");
        HttpURLConnection c = (HttpURLConnection) url.openConnection();
        c.setRequestMethod("GET");
        c.setConnectTimeout(15000);
        c.setReadTimeout(40000);
        c.setRequestProperty("Accept-Encoding", "gzip");
        String token = getToken();
        if (token != null) c.setRequestProperty("Authorization", "Bearer " + token);

        int code = c.getResponseCode();
        if (code == 401 || code == 403) throw new AuthException(code, "Sesión no válida");
        if (code >= 400) throw new Exception("Error " + code + " al descargar la playlist");

        InputStream raw = c.getInputStream();
        InputStream in = "gzip".equalsIgnoreCase(c.getContentEncoding()) ? new GZIPInputStream(raw) : raw;

        BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = br.readLine()) != null) sb.append(line).append('\n');
        br.close();
        c.disconnect();
        return sb.toString();
    }

    /** Clasifica una entrada como canal en vivo, película o serie según su
     *  group-title (y, si no es concluyente, el propio nombre). */
    private static String classify(String group, String name) {
        String g = group == null ? "" : group.toUpperCase();
        if (SXXEXX.matcher(name == null ? "" : name).matches() || g.contains("SERIE")) {
            return Item.SERIES;
        }
        if (g.contains("PELICULA") || g.contains("PELÍCULA") || g.contains("MOVIE")
                || g.contains("FILM") || g.contains("CINE") || g.contains("VOD")) {
            return Item.MOVIE;
        }
        return Item.LIVE;
    }

    private static String clean(String s) {
        return s == null ? "" : s.replaceAll("^[\\s._-]+", "").replaceAll("[\\s._-]+$", "").trim();
    }

    private static String seriesToken(String group, String seriesName) {
        return "series:" + group + ":" + seriesName;
    }

    private static void addItem(Map<String, List<Item>> byKindAll,
                                 Map<String, Map<String, List<Item>>> byKindCat,
                                 String kind, String group, Item it) {
        List<Item> allList = byKindAll.get(kind);
        if (allList == null) { allList = new ArrayList<>(); byKindAll.put(kind, allList); }
        allList.add(it);

        Map<String, List<Item>> catMap = byKindCat.get(kind);
        if (catMap == null) { catMap = new LinkedHashMap<>(); byKindCat.put(kind, catMap); }
        List<Item> catList = catMap.get(group);
        if (catList == null) { catList = new ArrayList<>(); catMap.put(group, catList); }
        catList.add(it);
    }

    private Parsed parseM3U(String raw) {
        Map<String, Map<String, List<Item>>> byKindCat = new LinkedHashMap<>();
        Map<String, List<Item>> byKindAll = new LinkedHashMap<>();
        Map<String, List<Episode>> bySeries = new LinkedHashMap<>();
        Map<String, Item> seriesItems = new LinkedHashMap<>();

        String pendingGroup = null, pendingLogo = null, pendingName = null;

        for (String rawLine : raw.split("\n")) {
            String line = rawLine.trim();
            if (line.isEmpty()) continue;

            if (line.startsWith("#EXTINF")) {
                Matcher mg = ATTR_GROUP.matcher(line);
                pendingGroup = mg.find() ? mg.group(1).trim() : "General";
                if (pendingGroup.isEmpty()) pendingGroup = "General";
                Matcher ml = ATTR_LOGO.matcher(line);
                pendingLogo = ml.find() ? ml.group(1).trim() : "";
                int comma = line.lastIndexOf(',');
                pendingName = comma >= 0 ? line.substring(comma + 1).trim() : "Sin nombre";
            } else if (line.startsWith("#")) {
                // otras directivas (#EXTM3U, #EXTGRP, etc.) — se ignoran
            } else if (pendingName != null) {
                String url = line;
                String group = pendingGroup;
                String kind = classify(group, pendingName);

                if (Item.SERIES.equals(kind)) {
                    Matcher me = SXXEXX.matcher(pendingName);
                    String seriesName; int season; int num; String epTitle;
                    if (me.matches()) {
                        seriesName = clean(me.group(1));
                        if (seriesName.isEmpty()) seriesName = group;
                        season = Integer.parseInt(me.group(2));
                        num = Integer.parseInt(me.group(3));
                        epTitle = clean(me.group(4));
                        if (epTitle.isEmpty()) epTitle = "Episodio " + num;
                    } else {
                        seriesName = group;
                        season = 1;
                        List<Episode> existing = bySeries.get(seriesToken(group, seriesName));
                        num = existing == null ? 1 : existing.size() + 1;
                        epTitle = pendingName;
                    }

                    String sToken = seriesToken(group, seriesName);
                    Episode ep = new Episode();
                    ep.token = url;
                    ep.title = epTitle;
                    ep.season = season;
                    ep.num = num;
                    List<Episode> epList = bySeries.get(sToken);
                    if (epList == null) { epList = new ArrayList<>(); bySeries.put(sToken, epList); }
                    epList.add(ep);

                    if (!seriesItems.containsKey(sToken)) {
                        Item series = new Item();
                        series.kind = Item.SERIES;
                        series.token = sToken;
                        series.name = seriesName;
                        series.icon = pendingLogo == null ? "" : pendingLogo;
                        series.categoryId = group;
                        seriesItems.put(sToken, series);
                    }
                } else {
                    Item it = new Item();
                    it.kind = kind;
                    it.token = url;
                    it.name = pendingName;
                    it.icon = pendingLogo == null ? "" : pendingLogo;
                    it.categoryId = group;
                    addItem(byKindAll, byKindCat, kind, group, it);
                }

                pendingGroup = null; pendingLogo = null; pendingName = null;
            }
        }

        for (Item series : seriesItems.values()) {
            addItem(byKindAll, byKindCat, Item.SERIES, series.categoryId, series);
        }

        Parsed p = new Parsed();
        for (Map.Entry<String, Map<String, List<Item>>> e : byKindCat.entrySet()) {
            List<Category> catList = new ArrayList<>();
            for (String groupName : e.getValue().keySet()) {
                Category c = new Category();
                c.id = groupName;
                c.name = groupName;
                catList.add(c);
            }
            p.catsByKind.put(e.getKey(), catList);
            for (Map.Entry<String, List<Item>> ce : e.getValue().entrySet()) {
                p.itemsByKindCat.put(e.getKey() + "|" + ce.getKey(), ce.getValue());
            }
        }
        p.itemsByKindAll.putAll(byKindAll);
        p.episodesBySeries.putAll(bySeries);
        return p;
    }

    // ---------- Catálogo (servido desde la playlist ya cacheada) ----------
    public List<Category> getCategoriesCached(String kind) throws Exception {
        List<Category> out = ensurePlaylist().catsByKind.get(kind);
        return out == null ? new ArrayList<>() : out;
    }

    public List<Item> getItemsCached(String kind, String categoryId) throws Exception {
        Parsed p = ensurePlaylist();
        List<Item> out = (categoryId == null || categoryId.isEmpty())
                ? p.itemsByKindAll.get(kind)
                : p.itemsByKindCat.get(kind + "|" + categoryId);
        return out == null ? new ArrayList<>() : out;
    }

    public List<Episode> getEpisodes(Item series) throws Exception {
        List<Episode> eps = ensurePlaylist().episodesBySeries.get(series.token);
        List<Episode> out = eps == null ? new ArrayList<>() : new ArrayList<>(eps);
        Collections.sort(out, (a, b) -> a.season != b.season
                ? Integer.compare(a.season, b.season) : Integer.compare(a.num, b.num));
        return out;
    }

    /** El token ya es la URL reproducible: viene directo de la playlist M3U. */
    public String resolvePlayUrl(String token) throws Exception {
        return token;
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
        Collections.sort(out, (a, b) -> a.name.compareToIgnoreCase(b.name));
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
        Collections.sort(out, (a, b) -> Long.compare(b.ts, a.ts));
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
