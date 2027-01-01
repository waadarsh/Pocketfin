package dev.waadarsh.pocketfin;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * A library's language, country and the sources its details and pictures come from. What is saved is
 * the options just read with only the changed fields replaced, so everything not shown stays.
 */
final class ServerLibrarySources {

    private ServerLibrarySources() {}

    /** The two lists a kind of item has. */
    enum Kind {
        DETAILS("MetadataFetchers", "MetadataFetcherOrder", "DisabledMetadataFetchers"),
        PICTURES("ImageFetchers", "ImageFetcherOrder", "DisabledImageFetchers");

        final String enabled;
        final String order;
        final String globallyDisabled;

        Kind(String enabled, String order, String globallyDisabled) {
            this.enabled = enabled;
            this.order = order;
            this.globallyDisabled = globallyDisabled;
        }
    }

    static final class Source {
        final String name;
        final boolean on;

        Source(String name, boolean on) {
            this.name = name;
            this.on = on;
        }
    }

    /** One list for one kind of item, such as where an episode's pictures come from. */
    static final class SourceList {
        final String type;
        final Kind kind;
        final List<Source> sources;

        SourceList(String type, Kind kind, List<Source> sources) {
            this.type = type;
            this.kind = kind;
            this.sources = sources;
        }
    }

    static ServerApi.Request available(String libraryType) {
        // A mixed library has no type of its own to ask for
        String path = "/Libraries/AvailableOptions";
        if (!libraryType.isEmpty() && !"mixed".equals(libraryType)) {
            path = ServerApi.query(path, "libraryContentType", libraryType);
        }
        return new ServerApi.Request("GET", path, null);
    }

    private static JSONObject byType(JSONArray array, String field, String type) {
        for (int i = 0; array != null && i < array.length(); i++) {
            JSONObject item = array.optJSONObject(i);
            if (item != null && type.equalsIgnoreCase(item.optString(field))) return item;
        }
        return null;
    }

    private static List<String> names(JSONArray array) {
        List<String> names = new ArrayList<>();
        for (int i = 0; array != null && i < array.length(); i++) names.add(array.optString(i));
        return names;
    }

    /**
     * The lists as the server applies them now.
     *
     * @param options   the library's options
     * @param available the answer of {@link #available}
     * @param server    the server's configuration, whose order stands where a library sets none
     */
    static List<SourceList> lists(JSONObject options, JSONObject available, JSONObject server) {
        List<SourceList> lists = new ArrayList<>();
        JSONArray types = available.optJSONArray("TypeOptions");
        for (int i = 0; types != null && i < types.length(); i++) {
            JSONObject offered = types.optJSONObject(i);
            if (offered == null) continue;
            String type = offered.optString("Type");
            JSONObject saved = byType(options.optJSONArray("TypeOptions"), "Type", type);
            JSONObject global = byType(server.optJSONArray("MetadataOptions"), "ItemType", type);
            for (Kind kind : Kind.values()) {
                JSONArray found = offered.optJSONArray(kind.enabled);
                if (found == null || found.length() == 0) continue;
                Set<String> names = new LinkedHashSet<>();
                Set<String> defaults = new LinkedHashSet<>();
                for (int f = 0; f < found.length(); f++) {
                    JSONObject source = found.optJSONObject(f);
                    if (source == null) continue;
                    names.add(source.optString("Name"));
                    if (source.optBoolean("DefaultEnabled")) defaults.add(source.optString("Name"));
                }
                JSONObject ordering = saved != null ? saved : global;
                Set<String> ordered = new LinkedHashSet<>(names(ordering == null ? null : ordering.optJSONArray(kind.order)));
                ordered.retainAll(names);
                ordered.addAll(names);
                List<String> enabled = saved == null ? new ArrayList<>(defaults) : names(saved.optJSONArray(kind.enabled));
                List<Source> sources = new ArrayList<>();
                for (String name : ordered) sources.add(new Source(name, enabled.contains(name)));
                lists.add(new SourceList(type, kind, sources));
            }
        }
        return lists;
    }

    static boolean same(List<Source> a, List<Source> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) {
            if (!a.get(i).name.equals(b.get(i).name) || a.get(i).on != b.get(i).on) return false;
        }
        return true;
    }

    /**
     * {@code options} with the changes made. A null language or country is left alone; an empty one
     * means the server's own.
     *
     * @param before the lists as they were read, so that only those changed are written
     * @param after  the same lists as the user left them, in the same order
     */
    static JSONObject changed(JSONObject options, String language, String country, List<SourceList> before,
            List<SourceList> after) throws JSONException {
        JSONObject next = new JSONObject(options.toString());
        if (language != null) next.put("PreferredMetadataLanguage", language);
        if (country != null) next.put("MetadataCountryCode", country);
        for (int i = 0; i < after.size(); i++) {
            SourceList list = after.get(i);
            if (same(before.get(i).sources, list.sources)) continue;
            JSONArray types = next.optJSONArray("TypeOptions");
            if (types == null) {
                types = new JSONArray();
                next.put("TypeOptions", types);
            }
            JSONObject entry = byType(types, "Type", list.type);
            if (entry == null) {
                // Once a type has an entry, both its lists count, so both are written as they stand
                entry = new JSONObject().put("Type", list.type);
                types.put(entry);
                for (SourceList other : after) {
                    if (other.type.equals(list.type)) write(entry, other);
                }
            } else {
                write(entry, list);
            }
        }
        return next;
    }

    private static void write(JSONObject entry, SourceList list) throws JSONException {
        Set<String> order = new LinkedHashSet<>();
        Set<String> enabled = new LinkedHashSet<>();
        for (Source source : list.sources) {
            order.add(source.name);
            if (source.on) enabled.add(source.name);
        }
        // A source whose plugin is away for now keeps its place at the end, and stays on if it was
        Set<String> shown = new LinkedHashSet<>(order);
        for (String name : names(entry.optJSONArray(list.kind.order))) {
            if (!shown.contains(name)) order.add(name);
        }
        for (String name : names(entry.optJSONArray(list.kind.enabled))) {
            if (!shown.contains(name)) enabled.add(name);
        }
        entry.put(list.kind.enabled, new JSONArray(enabled));
        entry.put(list.kind.order, new JSONArray(order));
    }

    /** The source at {@code from} moved by {@code by} places; a move off either end changes nothing. */
    static List<Source> moved(List<Source> sources, int from, int by) {
        int to = from + by;
        if (to < 0 || to >= sources.size()) return sources;
        List<Source> next = new ArrayList<>(sources);
        next.add(to, next.remove(from));
        return next;
    }
}
