package dev.waadarsh.pocketfin;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The server's library items: listing and searching them, matching one to the right entry of an
 * online database, refreshing it and deleting it.
 */
final class ServerItems {

    static final int PAGE = 50;

    private ServerItems() {}

    static final class Item {
        String id;
        String type;
        String name;
        /** By series and number for an episode, with the year otherwise. */
        String title;
        String path;
        String overview;
        String album;
        int year;
    }

    static final class Page {
        final List<Item> items = new ArrayList<>();
        int total;
    }

    /** One answer of a search for the right match. {@link #json} goes back to the server as it came. */
    static final class Match {
        String name;
        int year;
        String source;
        String overview;
        String ids;
        JSONObject json;
    }

    /** An id a database knows an item by, such as IMDb's. */
    static final class ExternalId {
        String key;
        String name;
    }

    // Listing

    /** The kinds of item a library of that type is browsed by; null asks for a search of everything. */
    static String typesIn(String libraryType) {
        if (libraryType == null) return "Movie,Series,Episode,Video,MusicVideo,MusicAlbum,Audio,Book,AudioBook,BoxSet";
        switch (libraryType) {
            case "movies":
                return "Movie";
            case "tvshows":
                return "Series";
            case "music":
                return "MusicAlbum";
            case "homevideos":
                return "Video";
            case "musicvideos":
                return "MusicVideo";
            case "books":
                return "Book,AudioBook";
            case "boxsets":
                return "BoxSet";
            default:
                return "Movie,Series,Video,MusicAlbum";
        }
    }

    /** What is inside an item of that type, or null when nothing is listed under it. */
    static String childTypes(String type) {
        if ("Series".equals(type)) return "Episode";
        if ("MusicAlbum".equals(type)) return "Audio";
        return null;
    }

    /**
     * Items under {@code parent} (null for every library), by name, from {@code start}. A search looks
     * through all of {@code types}.
     */
    static ServerApi.Request list(String parent, String types, String search, int start) {
        boolean episodes = "Episode".equals(types);
        List<String> query = new ArrayList<>(Arrays.asList(
                "recursive", "true",
                "includeItemTypes", types,
                "excludeLocationTypes", "Virtual",
                "sortBy", episodes ? "ParentIndexNumber,IndexNumber"
                        : "Audio".equals(types) ? "ParentIndexNumber,IndexNumber,SortName" : "SortName",
                "sortOrder", "Ascending",
                "fields", "Path,Overview",
                "enableImages", "false",
                "startIndex", String.valueOf(start),
                "limit", String.valueOf(PAGE)));
        if (parent != null) query.addAll(Arrays.asList("parentId", parent));
        if (search != null && !search.trim().isEmpty()) query.addAll(Arrays.asList("searchTerm", search.trim()));
        return new ServerApi.Request("GET", ServerApi.query("/Items", query.toArray(new String[0])), null);
    }

    private static String text(JSONObject object, String name) {
        return object.isNull(name) ? "" : object.optString(name);
    }

    static Page page(JSONObject result) throws JSONException {
        Page page = new Page();
        page.total = result.optInt("TotalRecordCount");
        JSONArray items = result.getJSONArray("Items");
        for (int i = 0; i < items.length(); i++) {
            JSONObject json = items.getJSONObject(i);
            Item item = new Item();
            item.id = json.getString("Id");
            item.type = text(json, "Type");
            item.name = text(json, "Name");
            item.title = ServerData.title(json);
            item.path = text(json, "Path");
            item.overview = text(json, "Overview");
            item.album = text(json, "Album");
            item.year = json.optInt("ProductionYear");
            // A file not matched yet is named after itself, year and all
            if (item.year > 0 && item.name.endsWith("(" + item.year + ")")) item.title = item.name;
            page.items.add(item);
        }
        return page;
    }

    /** "MusicAlbum" as "Music album". */
    static String typeName(String type) {
        if ("BoxSet".equals(type)) return "Collection";
        if ("Audio".equals(type)) return "Song";
        if (type.isEmpty()) return "Item";
        String words = ServerData.words(type);
        return Character.toUpperCase(words.charAt(0)) + words.substring(1);
    }

    // Identify

    /** The name of the remote search for that type, or null when the server has none. */
    static String searchKind(String type) {
        switch (type) {
            case "Movie":
            case "Series":
            case "BoxSet":
            case "MusicVideo":
            case "MusicAlbum":
            case "MusicArtist":
            case "Book":
            case "Trailer":
                return type;
            default:
                return null;
        }
    }

    private static final Pattern YEAR = Pattern.compile("^(.+)[ ._]*[(\\[ ._]((?:19|20)\\d\\d)(?:[)\\] ._].*)?$");

    /**
     * What to search for first: the name in the file or folder, as the name the item has now is the
     * one that is wrong. The year is 0 when the path holds none.
     */
    static String[] guess(String path, String type, String name, int year) {
        String[] parts = path.split("[/\\\\]");
        String file = parts.length == 0 ? "" : parts[parts.length - 1];
        // A film or show is a folder or a file; only a file has an extension to drop
        file = file.replaceFirst("\\.(?i:mkv|mp4|m4v|avi|mov|ts|webm|wmv|mpg|mpeg|iso|epub|pdf|cbz|cbr)$", "");
        if (file.isEmpty() || "BoxSet".equals(type)) {
            return new String[] {name, year > 0 ? String.valueOf(year) : ""};
        }
        Matcher match = YEAR.matcher(file);
        String title = match.matches() ? match.group(1) : file;
        // Dots and underscores stand for spaces only in names that have none
        if (!title.contains(" ")) title = title.replace('.', ' ').replace('_', ' ');
        return new String[] {title.trim(), match.matches() ? match.group(2) : ""};
    }

    static ServerApi.Request externalIds(String itemId) {
        return new ServerApi.Request("GET", "/Items/" + itemId + "/ExternalIdInfos", null);
    }

    /** The ids worth typing in to find a match: a collection's own is not one. */
    static List<ExternalId> externalIds(JSONArray infos) throws JSONException {
        List<ExternalId> ids = new ArrayList<>();
        for (int i = 0; i < infos.length(); i++) {
            JSONObject info = infos.getJSONObject(i);
            ExternalId id = new ExternalId();
            id.key = text(info, "Key");
            String kind = text(info, "Type");
            id.name = text(info, "Name") + " id";
            if (!id.key.isEmpty() && !"BoxSet".equals(kind)) ids.add(id);
        }
        return ids;
    }

    /** {@code ids} holds keys and typed values in turn; empty values are left out. */
    static ServerApi.Request search(String kind, String itemId, String name, String year, String... ids)
            throws JSONException {
        JSONObject providers = new JSONObject();
        for (int i = 0; i + 1 < ids.length; i += 2) {
            if (!ids[i + 1].trim().isEmpty()) providers.put(ids[i], ids[i + 1].trim());
        }
        JSONObject info = new JSONObject().put("Name", name.trim()).put("ProviderIds", providers);
        int number = number(year);
        if (number > 0) info.put("Year", number);
        return new ServerApi.Request("POST", "/Items/RemoteSearch/" + kind,
                new JSONObject().put("SearchInfo", info).put("ItemId", itemId).toString());
    }

    private static int number(String text) {
        try {
            return Integer.parseInt(text.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    static List<Match> matches(JSONArray results) throws JSONException {
        List<Match> matches = new ArrayList<>();
        for (int i = 0; i < results.length(); i++) {
            JSONObject json = results.getJSONObject(i);
            Match match = new Match();
            match.name = text(json, "Name");
            match.year = json.optInt("ProductionYear");
            match.source = text(json, "SearchProviderName");
            match.overview = text(json, "Overview");
            JSONObject providers = json.optJSONObject("ProviderIds");
            List<String> ids = new ArrayList<>();
            if (providers != null) {
                for (java.util.Iterator<String> keys = providers.keys(); keys.hasNext(); ) {
                    String key = keys.next();
                    ids.add(key + " " + providers.optString(key));
                }
            }
            java.util.Collections.sort(ids);
            match.ids = String.join(", ", ids);
            match.json = json;
            matches.add(match);
        }
        return matches;
    }

    /** Gives the item the match's ids and reads all its details again. */
    static ServerApi.Request apply(String itemId, JSONObject match, boolean replaceImages) {
        return new ServerApi.Request("POST", ServerApi.query("/Items/RemoteSearch/Apply/" + itemId,
                "replaceAllImages", String.valueOf(replaceImages)), match.toString());
    }

    // Refresh

    enum Refresh {
        /** New and changed files only. */
        SCAN("Default", false),
        /** Asks the sources again for what is missing. */
        MISSING("FullRefresh", false),
        /** Replaces the details there are. */
        ALL("FullRefresh", true);

        final String mode;
        final boolean replace;

        Refresh(String mode, boolean replace) {
            this.mode = mode;
            this.replace = replace;
        }
    }

    static ServerApi.Request refresh(String itemId, Refresh how, boolean replaceImages) {
        return new ServerApi.Request("POST", ServerApi.query("/Items/" + itemId + "/Refresh",
                "metadataRefreshMode", how.mode, "imageRefreshMode", how.mode,
                "replaceAllMetadata", String.valueOf(how.replace),
                "replaceAllImages", String.valueOf(how.replace && replaceImages)), null);
    }

    // Delete

    /** Kinds that stand for files. A collection, an artist or a library is never deleted from here. */
    private static final List<String> FILES = Arrays.asList(
            "Movie", "Series", "Episode", "Video", "MusicVideo", "MusicAlbum", "Audio", "Book", "AudioBook", "Trailer");

    /**
     * Whether the item may be deleted: it is one of files, and its path is not a library's folder or
     * one above it, which would take the whole library with it (loose songs make such an "album").
     */
    static boolean canDelete(String type, String path, List<String> libraryFolders) {
        if (!FILES.contains(type) || path.isEmpty()) return false;
        String own = trim(path);
        for (String folder : libraryFolders) {
            if (trim(folder).equals(own) || trim(folder).startsWith(own + "/")) return false;
        }
        return true;
    }

    private static String trim(String path) {
        return path.replace('\\', '/').replaceAll("/+$", "");
    }

    /** What the confirmation says: which item, that its file is erased, and what goes with it. */
    static String deleteWarning(String type, String title, String path) {
        String goes;
        switch (type) {
            case "Series":
                goes = "The whole folder of this show is erased from storage: every season and episode in it.";
                break;
            case "MusicAlbum":
                goes = "The album's folder is erased from storage, with every song in it.";
                break;
            case "Episode":
            case "Audio":
                goes = "Its file is erased from storage, along with subtitle or picture files named after it.";
                break;
            default:
                goes = "Its file is erased from storage. If it has a folder to itself, the whole folder goes, "
                        + "with everything in it; otherwise files beside it whose names begin the same go too.";
        }
        return "\"" + title + "\"\n" + path + "\n\n" + goes + " This cannot be undone.";
    }

    /** Jellyfin deletes the files along with the entry. */
    static ServerApi.Request delete(String itemId) {
        return new ServerApi.Request("DELETE", "/Items/" + itemId, null);
    }
}
