package dev.waadarsh.pocketfin;

import android.widget.Toast;

import androidx.activity.ComponentDialog;

import dev.waadarsh.pocketfin.ui.FoundRow;
import dev.waadarsh.pocketfin.ui.SubtitlesActions;
import dev.waadarsh.pocketfin.ui.SubtitlesUi;
import dev.waadarsh.pocketfin.ui.SubtitlesViews;
import dev.waadarsh.pocketfin.ui.TrackRow;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** The screen of one film's or episode's subtitles. */
final class ServerSubtitlesScreen implements SubtitlesActions {

    /** How often, and how far apart, the tracks are read while a download is waited for. */
    private static final int CHECKS = 15;
    private static final long PAUSE = 2000;

    private static final String NO_PROVIDER = "The server has no subtitle provider, so it cannot search. Add the "
            + "Open Subtitles plugin on the Plugins screen, then restart the server. It also needs a free opensubtitles.com "
            + "account, entered in the plugin's settings in the web dashboard.";
    private static final String NOTHING = "Nothing came back. There may be none in this language. The server also "
            + "answers this way when the provider refuses: check the account in the plugin's settings in the web "
            + "dashboard, and that the daily limit is not used up.";
    private static final String NOT_ARRIVED = "No new subtitle has appeared. The provider may have refused, often "
            + "because of a daily limit or a wrong account. The server's log says why. Reload to look again.";

    private final ServerAdminActivity activity;
    /** A thread of its own: waiting for a download would hold the item list up. */
    private final ServerAsk server;

    private final SubtitlesUi ui = new SubtitlesUi();
    private ComponentDialog dialog;
    private String itemId;
    private ServerSubtitles.Languages languages;
    private List<ServerSubtitles.Track> tracks = new ArrayList<>();
    private List<ServerSubtitles.Found> found = new ArrayList<>();
    private volatile boolean closed;

    ServerSubtitlesScreen(ServerAdminActivity activity) {
        this.activity = activity;
        this.server = new ServerAsk(activity);
    }

    void show(String itemId, String title) {
        this.itemId = itemId;
        ui.setTitle(title);
        dialog = SubtitlesViews.show(activity, ui, this);
        dialog.setOnDismissListener(d -> {
            closed = true;
            server.close();
        });
        reload();
    }

    void dismiss() {
        if (dialog != null && dialog.isShowing()) dialog.dismiss();
    }

    private void ask(ServerAdminActivity.Work work) {
        if (closed) return;
        ui.setBusy(true);
        ui.setProblem("");
        server.ask(work, message -> {
            ui.setBusy(false);
            ui.setProblem(message);
        }, this::dismiss);
    }

    private List<ServerSubtitles.Track> read(ServerApi api) throws IOException, JSONException {
        return ServerSubtitles.tracks(new JSONObject(api.send(ServerSubtitles.item(itemId))), itemId);
    }

    private void showTracks(List<ServerSubtitles.Track> read) {
        tracks = read;
        List<TrackRow> rows = new ArrayList<>();
        for (ServerSubtitles.Track track : read) {
            rows.add(new TrackRow(languages.name(track.language), ServerSubtitles.detail(track), track.removable()));
        }
        ui.setTracks(rows);
    }

    @Override
    public void reload() {
        ask(api -> {
            ServerSubtitles.Languages read = languages != null ? languages
                    : ServerSubtitles.languages(new JSONArray(api.get("/Localization/Cultures")));
            String configured = new JSONObject(api.get("/System/Configuration")).optString("PreferredMetadataLanguage");
            List<ServerSubtitles.Track> now = read(api);
            // Unknown is not "none": a search still tells
            boolean none = false;
            try {
                none = ServerSubtitles.providers(new JSONObject(api.send(ServerSubtitles.options()))).isEmpty();
            } catch (ServerApi.Refused | JSONException e) {
                if (e instanceof ServerApi.Refused && ((ServerApi.Refused) e).code == 401) throw (ServerApi.Refused) e;
            }
            boolean noProvider = none;
            activity.onUi(() -> {
                languages = read;
                if (ui.getLanguageCode().isEmpty()) choose(read.preferred(configured));
                showTracks(now);
                ui.setAdvice(noProvider ? NO_PROVIDER : "");
                ui.setCanSearch(!noProvider);
                ui.setBusy(false);
            });
        });
    }

    private void choose(String code) {
        ui.setLanguageCode(code);
        ui.setLanguage(languages.name(code));
    }

    @Override
    public void language() {
        if (languages == null || ui.getBusy()) return;
        ServerSettingsScreen.pick(activity, "Subtitle language", languages.choices, ui.getLanguageCode(), choice -> {
            choose(choice.code);
            ui.setFound(null);
        });
    }

    @Override
    public void search() {
        if (languages == null || ui.getBusy()) return;
        ServerApi.Request request = ServerSubtitles.search(itemId, ui.getLanguageCode());
        ui.setFound(null);
        ui.setAdvice("");
        ask(api -> {
            api.patient();
            List<ServerSubtitles.Found> results = ServerSubtitles.found(new JSONArray(api.send(request)));
            activity.onUi(() -> {
                found = results;
                List<FoundRow> rows = new ArrayList<>();
                for (ServerSubtitles.Found one : results) {
                    rows.add(new FoundRow(one.name, ServerSubtitles.detail(one)));
                }
                ui.setFound(rows);
                ui.setAdvice(rows.isEmpty() ? NOTHING : "");
                ui.setBusy(false);
            });
        });
    }

    @Override
    public void download(int index) {
        if (ui.getBusy() || index >= found.size()) return;
        ServerApi.Request request = ServerSubtitles.download(itemId, found.get(index).id);
        ui.setAdvice("");
        ask(api -> {
            api.patient();
            Set<String> before = new HashSet<>();
            for (ServerSubtitles.Track track : read(api)) before.add(track.path);
            api.send(request);
            // The server answers the same whether it worked or not, and lists the file a little later
            List<ServerSubtitles.Track> now = read(api);
            for (int i = 0; i < CHECKS && !closed && !ServerSubtitles.added(before, now); i++) {
                pause();
                now = read(api);
            }
            List<ServerSubtitles.Track> last = now;
            boolean arrived = ServerSubtitles.added(before, now);
            activity.onUi(() -> {
                showTracks(last);
                ui.setBusy(false);
                if (closed) return;
                if (arrived) Toast.makeText(activity, "Subtitle added", Toast.LENGTH_SHORT).show();
                else ui.setAdvice(NOT_ARRIVED);
            });
        });
    }

    private static void pause() throws IOException {
        try {
            Thread.sleep(PAUSE);
        } catch (InterruptedException e) {
            throw new java.io.InterruptedIOException();
        }
    }

    @Override
    public void remove(int index) {
        if (ui.getBusy() || index >= tracks.size() || !tracks.get(index).removable()) return;
        ServerSubtitles.Track track = tracks.get(index);
        activity.confirm("Remove this subtitle?", languages.name(track.language) + "\n" + track.path
                + "\n\nThe file is erased from storage. This cannot be undone.", "Remove", () -> ask(api -> {
                    ServerSubtitles.Track current = ServerSubtitles.sameFile(read(api), track);
                    if (current != null) api.send(ServerSubtitles.remove(itemId, current.index));
                    List<ServerSubtitles.Track> now = read(api);
                    activity.onUi(() -> {
                        showTracks(now);
                        ui.setBusy(false);
                        Toast.makeText(activity, current != null ? "Removed" : "It was already gone",
                                Toast.LENGTH_SHORT).show();
                    });
                }));
    }

    @Override
    public void close() {
        dismiss();
    }
}
