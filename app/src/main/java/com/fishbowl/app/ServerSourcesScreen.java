package com.fishbowl.app;

import android.widget.Toast;

import androidx.activity.ComponentDialog;

import com.fishbowl.app.ui.PocketfinDialog;
import com.fishbowl.app.ui.SourceGroup;
import com.fishbowl.app.ui.SourceRow;
import com.fishbowl.app.ui.SourcesActions;
import com.fishbowl.app.ui.SourcesUi;
import com.fishbowl.app.ui.SourcesViews;
import com.fishbowl.app.ui.FieldBlock;
import com.fishbowl.app.ui.Tone;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** One library's metadata language and country, and where its details and pictures come from. */
final class ServerSourcesScreen implements SourcesActions {

    private final ServerAdminActivity activity;
    private final ServerAsk server;

    private SourcesUi ui;
    private ComponentDialog dialog;
    private String libraryId;
    private List<ServerSettings.Choice> languages = new ArrayList<>();
    private List<ServerSettings.Choice> countries = new ArrayList<>();
    private List<ServerLibrarySources.SourceList> before = new ArrayList<>();
    private List<ServerLibrarySources.SourceList> after = new ArrayList<>();
    /** What was picked; null while untouched. */
    private String language;
    private String country;

    ServerSourcesScreen(ServerAdminActivity activity, ServerAsk server) {
        this.activity = activity;
        this.server = server;
    }

    void show(String name) {
        ui = new SourcesUi();
        language = null;
        country = null;
        dialog = SourcesViews.show(activity, name, ui, this);
        SourcesUi shown = ui;
        server.ask(api -> {
            ServerData.Library library = find(api, name, null);
            JSONObject available = new JSONObject(api.send(ServerLibrarySources.available(library.type)));
            JSONObject configuration = new JSONObject(api.get("/System/Configuration"));
            List<ServerSettings.Choice> foundLanguages =
                    ServerSettings.languages(new JSONArray(api.get("/Localization/Cultures")));
            List<ServerSettings.Choice> foundCountries =
                    ServerSettings.countries(new JSONArray(api.get("/Localization/Countries")));
            List<ServerLibrarySources.SourceList> lists =
                    ServerLibrarySources.lists(library.options, available, configuration);
            activity.onUi(() -> {
                libraryId = library.id;
                languages = withDefault(foundLanguages);
                countries = withDefault(foundCountries);
                before = lists;
                after = new ArrayList<>(lists);
                shown.setLanguage(ServerSettings.nameOf(languages,
                        library.options.optString("PreferredMetadataLanguage")));
                shown.setCountry(ServerSettings.nameOf(countries, library.options.optString("MetadataCountryCode")));
                showGroups();
                shown.setLoading(false);
            });
        }, message -> {
            shown.setLoading(false);
            shown.setProblem(message);
        }, this::dismiss);
    }

    void dismiss() {
        if (dialog != null && dialog.isShowing()) dialog.dismiss();
    }

    /** By id once known, as the name may have changed elsewhere. */
    private static ServerData.Library find(ServerApi api, String name, String id)
            throws IOException, JSONException {
        for (ServerData.Library library : ServerData.libraries(new JSONArray(api.get("/Library/VirtualFolders")))) {
            if ((id != null ? library.id.equals(id) : library.name.equals(name)) && library.options != null) {
                return library;
            }
        }
        throw new IOException("That library is no longer there.");
    }

    private static List<ServerSettings.Choice> withDefault(List<ServerSettings.Choice> choices) {
        List<ServerSettings.Choice> all = new ArrayList<>();
        all.add(new ServerSettings.Choice("", "Server's own"));
        all.addAll(choices);
        return all;
    }

    private void showGroups() {
        List<SourceGroup> groups = new ArrayList<>();
        for (ServerLibrarySources.SourceList list : after) {
            List<SourceRow> rows = new ArrayList<>();
            for (ServerLibrarySources.Source source : list.sources) rows.add(new SourceRow(source.name, source.on));
            String what = list.kind == ServerLibrarySources.Kind.DETAILS ? " details from" : " pictures from";
            groups.add(new SourceGroup(ServerItems.typeName(list.type) + what, rows));
        }
        ui.setGroups(groups);
    }

    @Override
    public void language() {
        pick("Details language", languages, choice -> {
            language = choice.code;
            ui.setLanguage(choice.name);
        });
    }

    @Override
    public void country() {
        pick("Details country", countries, choice -> {
            country = choice.code;
            ui.setCountry(choice.name);
        });
    }

    private void pick(String title, List<ServerSettings.Choice> choices, Consumer<ServerSettings.Choice> picked) {
        PocketfinDialog d = new PocketfinDialog(activity).title(title);
        FieldBlock filter = d.field("Search");
        int mark = d.mark();
        Runnable fill = () -> {
            d.cutTo(mark);
            String wanted = filter.getValue().trim().toLowerCase(Locale.ROOT);
            for (ServerSettings.Choice choice : choices) {
                if (!choice.name.toLowerCase(Locale.ROOT).contains(wanted)) continue;
                d.row(choice.name, "", "", Tone.NORMAL, () -> {
                    d.dismiss();
                    picked.accept(choice);
                });
            }
        };
        filter.setOnChange(fill);
        fill.run();
        d.button("Cancel");
        d.show();
    }

    @Override
    public void turn(int group, int source, boolean on) {
        ServerLibrarySources.SourceList list = after.get(group);
        List<ServerLibrarySources.Source> sources = new ArrayList<>(list.sources);
        sources.set(source, new ServerLibrarySources.Source(sources.get(source).name, on));
        replace(group, sources);
    }

    @Override
    public void move(int group, int source, int by) {
        replace(group, ServerLibrarySources.moved(after.get(group).sources, source, by));
    }

    private void replace(int group, List<ServerLibrarySources.Source> sources) {
        ServerLibrarySources.SourceList list = after.get(group);
        after.set(group, new ServerLibrarySources.SourceList(list.type, list.kind, sources));
        showGroups();
    }

    @Override
    public void save() {
        String id = libraryId;
        String chosenLanguage = language;
        String chosenCountry = country;
        List<ServerLibrarySources.SourceList> read = before;
        List<ServerLibrarySources.SourceList> left = new ArrayList<>(after);
        dismiss();
        // Read again, so that a change made elsewhere in the meantime is not undone
        activity.change(api -> api.send(ServerApi.libraryOptions(id, ServerLibrarySources.changed(
                find(api, null, id).options, chosenLanguage, chosenCountry, read, left))));
    }

    @Override
    public void close() {
        dismiss();
    }
}
