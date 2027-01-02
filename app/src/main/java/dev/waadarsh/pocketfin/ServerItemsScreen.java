package dev.waadarsh.pocketfin;

import android.widget.Toast;

import androidx.activity.ComponentDialog;

import dev.waadarsh.pocketfin.ui.ButtonKind;
import dev.waadarsh.pocketfin.ui.IdField;
import dev.waadarsh.pocketfin.ui.Identify;
import dev.waadarsh.pocketfin.ui.ItemDetail;
import dev.waadarsh.pocketfin.ui.ItemLibrary;
import dev.waadarsh.pocketfin.ui.ItemRow;
import dev.waadarsh.pocketfin.ui.ItemsActions;
import dev.waadarsh.pocketfin.ui.ItemsUi;
import dev.waadarsh.pocketfin.ui.ItemsViews;
import dev.waadarsh.pocketfin.ui.MatchRow;
import dev.waadarsh.pocketfin.ui.PocketfinDialog;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The screen that browses the libraries' items, fixes a match, refreshes and deletes. */
final class ServerItemsScreen implements ItemsActions {

    private final ServerAdminActivity activity;
    private final ServerAsk server;

    private final ItemEditScreen editor;
    private ItemsUi ui;
    private ComponentDialog dialog;
    /** The library's folders and types, by its id. */
    private List<ServerData.Library> libraries = new ArrayList<>();
    private final Map<String, ServerItems.Item> items = new LinkedHashMap<>();
    private List<ServerItems.Match> matches = new ArrayList<>();
    /** Which list was asked for last, so that a slow answer to an older one is dropped. */
    private int asked;
    private ServerSubtitlesScreen subtitles;

    ServerItemsScreen(ServerAdminActivity activity, ServerAsk server) {
        this.activity = activity;
        this.server = server;
        editor = new ItemEditScreen(activity, server, this::edited, this::dismiss);
    }

    void show() {
        ui = new ItemsUi();
        items.clear();
        dialog = ItemsViews.show(activity, ui, this);
        ui.setBusy(true);
        ItemsUi shown = ui;
        ask(api -> {
            List<ServerData.Library> found = ServerData.libraries(new JSONArray(api.get("/Library/VirtualFolders")));
            activity.onUi(() -> {
                libraries = found;
                List<ItemLibrary> chips = new ArrayList<>();
                for (ServerData.Library library : found) chips.add(new ItemLibrary(library.id, library.name));
                shown.setLibraries(chips);
                load(0);
            });
        });
    }

    void dismiss() {
        editor.dismiss();
        if (subtitles != null) subtitles.dismiss();
        if (dialog != null && dialog.isShowing()) dialog.dismiss();
    }

    /** Asks the server, showing a refusal on the screen. */
    private void ask(ServerAdminActivity.Work work) {
        ItemsUi shown = ui;
        server.ask(work, message -> {
            shown.setBusy(false);
            shown.setProblem(message);
        }, this::dismiss);
    }

    private ServerData.Library library(String id) {
        for (ServerData.Library library : libraries) {
            if (library.id.equals(id)) return library;
        }
        return null;
    }

    private void load(int start) {
        ItemsUi shown = ui;
        ItemDetail parent = shown.getParent();
        String id = shown.getLibrary();
        ServerData.Library library = id == null ? null : library(id);
        String types = parent != null ? ServerItems.childTypes(items.get(parent.getId()).type)
                : ServerItems.typesIn(library == null ? null : library.type);
        ServerApi.Request request = ServerItems.list(parent != null ? parent.getId() : id, types,
                parent != null ? "" : shown.getSearch(), start);
        int mine = ++asked;
        shown.setBusy(true);
        shown.setProblem("");
        if (start == 0) shown.setRows(null);
        ask(api -> {
            ServerItems.Page page = ServerItems.page(new JSONObject(api.send(request)));
            activity.onUi(() -> {
                if (mine != asked) return;
                List<ItemRow> rows = new ArrayList<>();
                if (start > 0 && shown.getRows() != null) rows.addAll(shown.getRows());
                for (ServerItems.Item item : page.items) {
                    // A page read after something changed may repeat one
                    if (start > 0 && has(rows, item.id)) continue;
                    items.put(item.id, item);
                    rows.add(row(item));
                }
                shown.setRows(rows);
                shown.setTotal(page.total);
                shown.setBusy(false);
            });
        });
    }

    private static boolean has(List<ItemRow> rows, String id) {
        for (ItemRow row : rows) {
            if (row.getId().equals(id)) return true;
        }
        return false;
    }

    private static ItemRow row(ServerItems.Item item) {
        String title = item.title;
        if ("Audio".equals(item.type) && !item.album.isEmpty()) title = item.name + " · " + item.album;
        return new ItemRow(item.id, title, ServerItems.typeName(item.type));
    }

    private ItemDetail detail(ServerItems.Item item) {
        List<String> folders = new ArrayList<>();
        for (ServerData.Library library : libraries) folders.addAll(library.folders);
        String children = "Series".equals(item.type) ? "episodes" : "MusicAlbum".equals(item.type) ? "songs" : "";
        return new ItemDetail(item.id, item.title, ServerItems.typeName(item.type), item.path, item.overview,
                ServerItems.searchKind(item.type) != null,
                ServerItems.canDelete(item.type, item.path, folders), children,
                "Movie".equals(item.type) || "Episode".equals(item.type));
    }

    @Override
    public void back() {
        ui.setProblem("");
        if (ui.getIdentify() != null) {
            ui.setIdentify(null);
        } else if (ui.getItem() != null) {
            ui.setItem(null);
        } else if (ui.getParent() != null) {
            ItemDetail parent = ui.getParent();
            ui.setParent(null);
            ui.setItem(parent);
            load(0);
        } else {
            dismiss();
        }
    }

    @Override
    public void chooseLibrary(String id) {
        ui.setLibrary(id);
        load(0);
    }

    @Override
    public void search() {
        load(0);
    }

    @Override
    public void more() {
        if (ui.getRows() != null) load(ui.getRows().size());
    }

    @Override
    public void open(String id) {
        ServerItems.Item item = items.get(id);
        if (item == null) return;
        ui.setProblem("");
        ui.setItem(detail(item));
    }

    @Override
    public void showChildren() {
        ui.setParent(ui.getItem());
        ui.setItem(null);
        load(0);
    }

    // Edit

    @Override
    public void edit() {
        ItemDetail item = ui.getItem();
        if (item != null) editor.show(item.getId(), item.getTitle());
    }

    /** Shows the item as it was saved, and reads the list again. */
    private void edited(JSONObject json) {
        try {
            ServerItems.Item item = ServerItems.page(new JSONObject().put("Items", new JSONArray().put(json))).items.get(0);
            items.put(item.id, item);
            if (ui.getItem() != null && ui.getItem().getId().equals(item.id)) ui.setItem(detail(item));
        } catch (JSONException e) {
            ui.setProblem(String.valueOf(e.getMessage()));
        }
        load(0);
    }

    // Subtitles

    @Override
    public void subtitles() {
        ItemDetail item = ui.getItem();
        if (item == null) return;
        subtitles = new ServerSubtitlesScreen(activity);
        subtitles.show(item.getId(), item.getTitle());
    }

    // Refresh

    @Override
    public void refreshItem() {
        ItemDetail item = ui.getItem();
        if (item == null) return;
        PocketfinDialog d = new PocketfinDialog(activity).title("Refresh details").subtitle(item.getTitle());
        d.row("Scan for changes", "Picks up new and changed files", "",
                dev.waadarsh.pocketfin.ui.Tone.NORMAL, () -> start(d, item, ServerItems.Refresh.SCAN, false));
        d.row("Fetch what is missing", "Keeps what is there", "",
                dev.waadarsh.pocketfin.ui.Tone.NORMAL, () -> start(d, item, ServerItems.Refresh.MISSING, false));
        d.row("Replace all details", "Edits made by hand are lost. Pictures stay", "",
                dev.waadarsh.pocketfin.ui.Tone.NORMAL, () -> start(d, item, ServerItems.Refresh.ALL, false));
        d.row("Replace details and pictures", "Everything is fetched again", "",
                dev.waadarsh.pocketfin.ui.Tone.NORMAL, () -> start(d, item, ServerItems.Refresh.ALL, true));
        d.button("Cancel");
        d.show();
    }

    private void start(PocketfinDialog d, ItemDetail item, ServerItems.Refresh how, boolean images) {
        d.dismiss();
        ask(api -> {
            api.send(ServerItems.refresh(item.getId(), how, images));
            activity.onUi(() -> Toast.makeText(activity, "The server is refreshing it", Toast.LENGTH_SHORT).show());
        });
    }

    // Identify

    @Override
    public void startIdentify() {
        ItemDetail item = ui.getItem();
        if (item == null) return;
        ServerItems.Item read = items.get(item.getId());
        String[] guess = ServerItems.guess(read.path, read.type, read.name, read.year);
        ItemsUi shown = ui;
        shown.setProblem("");
        shown.setBusy(true);
        ask(api -> {
            List<IdField> fields = new ArrayList<>();
            for (ServerItems.ExternalId id : ServerItems.externalIds(
                    new JSONArray(api.send(ServerItems.externalIds(item.getId()))))) {
                fields.add(new IdField(id.key, id.name, ""));
            }
            activity.onUi(() -> {
                shown.setBusy(false);
                if (shown.getItem() == item) shown.setIdentify(new Identify(guess[0], guess[1], fields, true, null));
            });
        });
    }

    @Override
    public void find() {
        ItemDetail item = ui.getItem();
        Identify identify = ui.getIdentify();
        if (item == null || identify == null || ui.getBusy()) return;
        String kind = ServerItems.searchKind(items.get(item.getId()).type);
        List<String> ids = new ArrayList<>();
        for (IdField id : identify.getIds()) {
            ids.add(id.getKey());
            ids.add(id.getValue());
        }
        ItemsUi shown = ui;
        shown.setProblem("");
        shown.setBusy(true);
        ask(api -> {
            api.patient();
            List<ServerItems.Match> found = ServerItems.matches(new JSONArray(api.send(ServerItems.search(
                    kind, item.getId(), identify.getName(), identify.getYear(), ids.toArray(new String[0])))));
            activity.onUi(() -> {
                shown.setBusy(false);
                Identify now = shown.getIdentify();
                if (now == null || shown.getItem() != item) return;
                matches = found;
                List<MatchRow> rows = new ArrayList<>();
                for (ServerItems.Match match : found) {
                    String title = match.year > 0 ? match.name + " (" + match.year + ")" : match.name;
                    String detail = match.source.isEmpty() ? match.ids : match.source + " · " + match.ids;
                    rows.add(new MatchRow(title, detail, match.overview));
                }
                shown.setIdentify(new Identify(now.getName(), now.getYear(), now.getIds(), now.getReplaceImages(), rows));
            });
        });
    }

    @Override
    public void apply(int index) {
        ItemDetail item = ui.getItem();
        Identify identify = ui.getIdentify();
        if (item == null || identify == null || identify.getMatches() == null || ui.getBusy()) return;
        ServerItems.Match match = matches.get(index);
        boolean images = identify.getReplaceImages();
        ItemsUi shown = ui;
        PocketfinDialog d = new PocketfinDialog(activity).title("Use this match?");
        d.text("\"" + item.getTitle() + "\" becomes \"" + identify.getMatches().get(index).getTitle() + "\". Its details"
                + (images ? " and pictures" : "") + " are replaced. The media file is not changed.");
        d.button("Cancel");
        d.button("Apply", ButtonKind.PRIMARY, () -> {
            shown.setProblem("");
            shown.setBusy(true);
            ask(api -> {
                api.patient();
                api.send(ServerItems.apply(item.getId(), match.json, images));
                activity.onUi(() -> {
                    shown.setBusy(false);
                    shown.setIdentify(null);
                    shown.setItem(null);
                    Toast.makeText(activity, "Match applied", Toast.LENGTH_SHORT).show();
                    load(0);
                });
            });
        });
        d.show();
    }

    // Delete

    @Override
    public void delete() {
        ItemDetail item = ui.getItem();
        if (item == null || !item.getCanDelete()) return;
        ServerItems.Item read = items.get(item.getId());
        ItemsUi shown = ui;
        // Asks for the phone's lock too, where one is set
        activity.confirmLocked("Delete " + item.getTitle() + "?",
                ServerItems.deleteWarning(read.type, read.title, read.path), "Delete the files", () -> {
                    shown.setProblem("");
                    shown.setBusy(true);
                    ask(api -> {
                        api.patient();
                        api.send(ServerItems.delete(item.getId()));
                        activity.onUi(() -> {
                            shown.setBusy(false);
                            shown.setItem(null);
                            items.remove(item.getId());
                            Toast.makeText(activity, "Deleted", Toast.LENGTH_SHORT).show();
                            load(0);
                        });
                    });
                });
    }
}
