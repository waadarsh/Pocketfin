package dev.waadarsh.pocketfin;

import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONException;

import java.io.IOException;

import dev.waadarsh.pocketfin.ui.ButtonKind;
import dev.waadarsh.pocketfin.ui.FieldBlock;
import dev.waadarsh.pocketfin.ui.PlayAction;
import dev.waadarsh.pocketfin.ui.PlayingRow;
import dev.waadarsh.pocketfin.ui.PocketfinDialog;
import dev.waadarsh.pocketfin.ui.Tone;

/** Pause, stop and message for the devices on the dashboard. */
final class ServerPlayControl {

    private final ServerAdminActivity activity;
    private final ServerAsk asker;

    ServerPlayControl(ServerAdminActivity activity) {
        this.activity = activity;
        asker = new ServerAsk(activity);
    }

    void run(PlayingRow row, PlayAction action) {
        switch (action) {
            case STOP:
                activity.confirm("Stop playback?", "Stops \"" + row.getTitle() + "\" on " + row.getDevice() + ".",
                        "Stop", () -> send(PlayControl.playstate(row.getSessionId(), action), "Stop sent"));
                break;
            case MESSAGE:
                write(row, "", null);
                break;
            default:
                send(PlayControl.playstate(row.getSessionId(), action),
                        action == PlayAction.PAUSE ? "Pause sent" : "Resume sent");
        }
    }

    private void write(PlayingRow row, String typed, String problem) {
        PocketfinDialog d = new PocketfinDialog(activity).title("Send a message")
                .subtitle("To " + row.getDevice());
        if (problem != null) d.text(problem, Tone.BAD);
        FieldBlock field = d.field("Message", typed);
        field.setOnChange(() -> field.setValue(PlayControl.shorten(field.getValue())));
        d.text("Up to " + PlayControl.MESSAGE_MAX + " characters.");
        d.button("Cancel");
        d.button("Send", ButtonKind.PRIMARY, () -> {
            String text = PlayControl.cleanMessage(field.getValue());
            if (text == null) {
                write(row, "", "Type a message first.");
                return;
            }
            try {
                send(PlayControl.message(row.getSessionId(), text), "Message sent");
            } catch (JSONException e) {
                activity.notice("Message not sent", e.getMessage());
            }
        });
        d.show();
    }

    private void send(ServerApi.Request request, String done) {
        asker.ask(api -> {
            try {
                api.send(request);
            } catch (ServerApi.Refused e) {
                if (e.code == 401) throw e;
                throw new IOException(PlayControl.problem(e));
            }
            activity.onUi(() -> Toast.makeText(activity, done, Toast.LENGTH_SHORT).show());
            refresh(api);
        }, message -> {
            activity.notice("The device was not reached", message);
            asker.ask(this::refresh, ignored -> { }, () -> { });
        }, () -> { });
    }

    /** The list again; the live connection keeps it up to date after this. */
    private void refresh(ServerApi api) throws IOException, JSONException {
        activity.showPlaying(new JSONArray(api.get("/Sessions?activeWithinSeconds=960")));
    }

    void close() {
        asker.close();
    }
}
