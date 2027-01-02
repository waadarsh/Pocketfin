package dev.waadarsh.pocketfin;

import android.graphics.Bitmap;
import android.net.Uri;
import android.widget.Toast;

import androidx.activity.ComponentDialog;

import dev.waadarsh.pocketfin.ui.ArtRow;
import dev.waadarsh.pocketfin.ui.ButtonKind;
import dev.waadarsh.pocketfin.ui.ItemEditActions;
import dev.waadarsh.pocketfin.ui.ItemEditUi;
import dev.waadarsh.pocketfin.ui.ItemEditViews;
import dev.waadarsh.pocketfin.ui.ItemForm;
import dev.waadarsh.pocketfin.ui.OnlinePictures;
import dev.waadarsh.pocketfin.ui.OnlineRow;
import dev.waadarsh.pocketfin.ui.PocketfinDialog;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/** The screen that edits one item's details and artwork. */
final class ItemEditScreen implements ItemEditActions {

    private final ServerAdminActivity activity;
    private final ServerAsk server;
    /** Told of the item as the server has it after a save. */
    private final Consumer<JSONObject> saved;
    private final Runnable signedOut;

    private ItemEditUi ui;
    private ComponentDialog dialog;
    private String itemId;
    private String userId;
    private List<ServerItems.ExternalId> offered = new ArrayList<>();
    private List<ItemImages.Online> online = new ArrayList<>();
    /** Previews are read apart from the calls, which they must not hold up. */
    private ExecutorService previews;
    /** Go up when a list of pictures is replaced, so that late previews are dropped. */
    private volatile int imagesAsked;
    private volatile int onlineAsked;

    ItemEditScreen(ServerAdminActivity activity, ServerAsk server, Consumer<JSONObject> saved, Runnable signedOut) {
        this.activity = activity;
        this.server = server;
        this.saved = saved;
        this.signedOut = signedOut;
    }

    void show(String id, String title) {
        dismiss();
        itemId = id;
        ui = new ItemEditUi();
        ui.setHeading(title);
        ui.setBusy(true);
        previews = Executors.newSingleThreadExecutor();
        dialog = ItemEditViews.show(activity, ui, this);
        ItemEditUi shown = ui;
        ask(api -> {
            userId = LibraryPosters.admin(new JSONArray(api.get("/Users")));
            if (userId == null) throw new IOException("The server has no administrator");
            offered = ServerItems.externalIds(new JSONArray(api.send(ServerItems.externalIds(id))));
            ItemForm form = ItemEdit.form(read(api, id), offered);
            activity.onUi(() -> {
                shown.setSaved(form);
                shown.setForm(form);
                shown.setBusy(false);
            });
            readImages(api, shown, id);
        });
    }

    void dismiss() {
        imagesAsked++;
        onlineAsked++;
        if (previews != null) previews.shutdownNow();
        if (dialog != null && dialog.isShowing()) dialog.dismiss();
        dialog = null;
    }

    private void ask(ServerAdminActivity.Work work) {
        ItemEditUi shown = ui;
        server.ask(work, message -> {
            shown.setBusy(false);
            shown.setProblem(message);
            // A list that could not be read is closed, not left blank
            OnlinePictures pictures = shown.getOnline();
            if (pictures != null && pictures.getRows() == null) shown.setOnline(null);
        }, signedOut);
    }

    /**
     * Calls take the item's id with them: one still waiting when another item is opened must not act
     * on that one.
     */
    private JSONObject read(ServerApi api, String id) throws IOException, JSONException {
        return new JSONObject(api.send(ItemEdit.read(id, userId)));
    }

    /** Marks the screen busy, unless it already is. */
    private boolean begin() {
        if (ui.getBusy()) return false;
        ui.setProblem("");
        ui.setBusy(true);
        return true;
    }

    @Override
    public void back() {
        ui.setProblem("");
        if (ui.getOnline() != null) {
            onlineAsked++;
            ui.setOnline(null);
        } else if (ui.getChanged()) {
            PocketfinDialog d = new PocketfinDialog(activity).title("Discard changes?");
            d.text("The details you changed have not been saved.");
            d.button("Keep editing");
            d.button("Discard", ButtonKind.DANGER, this::dismiss);
            d.show();
        } else {
            dismiss();
        }
    }

    // Details

    @Override
    public void save() {
        ItemForm before = ui.getSaved();
        ItemForm after = ui.getForm();
        if (before == null || after == null) return;
        String wrong = ItemEdit.check(after);
        if (!wrong.isEmpty()) {
            ui.setProblem(wrong);
            return;
        }
        if (!begin()) return;
        ItemEditUi shown = ui;
        String id = itemId;
        List<ServerItems.ExternalId> ids = offered;
        ask(api -> {
            api.patient();
            // Read again, so that what changed on the server meanwhile is not undone
            api.send(ItemEdit.save(id, ItemEdit.changed(read(api, id), before, after)));
            JSONObject now = read(api, id);
            ItemForm form = ItemEdit.form(now, ids);
            activity.onUi(() -> {
                // What was typed while saving stays, and still counts as unsaved
                if (after.equals(shown.getForm())) shown.setForm(form);
                shown.setSaved(form);
                shown.setHeading(form.getName());
                shown.setBusy(false);
                Toast.makeText(activity, "Saved", Toast.LENGTH_SHORT).show();
                saved.accept(now);
            });
        });
    }

    // Artwork

    /** Runs on the server's thread. */
    private void readImages(ServerApi api, ItemEditUi shown, String id) throws IOException, JSONException {
        List<ItemImages.Image> found = ItemImages.images(new JSONArray(api.send(ItemImages.list(id))));
        List<ArtRow> rows = new ArrayList<>();
        List<ItemImages.Image> kept = new ArrayList<>();
        for (ItemImages.Image image : found) {
            if (!"Primary".equals(image.type) && !"Backdrop".equals(image.type) && !"Logo".equals(image.type)) continue;
            kept.add(image);
            rows.add(new ArtRow(image.type, image.index, ItemImages.size(image.width, image.height), null));
        }
        String key = AdminKey.load(activity);
        activity.onUi(() -> {
            if (ui != shown || dialog == null) return;
            int mine = ++imagesAsked;
            shown.setImages(rows);
            for (int i = 0; i < kept.size(); i++) {
                int at = i;
                String path = ItemImages.preview(id, kept.get(i));
                previews.execute(() -> {
                    if (mine != imagesAsked) return;
                    Bitmap picture = ItemImages.own(path, key);
                    activity.onUi(() -> {
                        if (mine != imagesAsked) return;
                        List<ArtRow> next = new ArrayList<>(shown.getImages());
                        ArtRow row = next.get(at);
                        next.set(at, new ArtRow(row.getType(), row.getIndex(), row.getDetail(), picture));
                        shown.setImages(next);
                    });
                });
            }
        });
    }

    @Override
    public void findOnline(String type) {
        if (!begin()) return;
        ItemEditUi shown = ui;
        int mine = ++onlineAsked;
        String id = itemId;
        shown.setOnline(new OnlinePictures(type, null));
        ask(api -> {
            api.patient();
            List<ItemImages.Online> found = ItemImages.online(
                    new JSONObject(api.send(ItemImages.online(id, type))));
            activity.onUi(() -> {
                shown.setBusy(false);
                if (mine != onlineAsked) return;
                online = found;
                List<OnlineRow> rows = new ArrayList<>();
                for (ItemImages.Online image : found) {
                    String size = ItemImages.size(image.width, image.height);
                    String detail = size.isEmpty() || image.language.isEmpty()
                            ? size + image.language : size + " · " + image.language;
                    rows.add(new OnlineRow(image.source, detail, null));
                }
                shown.setOnline(new OnlinePictures(type, rows));
                for (int i = 0; i < found.size(); i++) {
                    int at = i;
                    String url = found.get(i).preview;
                    previews.execute(() -> {
                        if (mine != onlineAsked) return;
                        Bitmap picture = ItemImages.remote(url);
                        activity.onUi(() -> {
                            if (mine != onlineAsked || shown.getOnline() == null) return;
                            List<OnlineRow> next = new ArrayList<>(shown.getOnline().getRows());
                            OnlineRow row = next.get(at);
                            next.set(at, new OnlineRow(row.getTitle(), row.getDetail(), picture));
                            shown.setOnline(new OnlinePictures(type, next));
                        });
                    });
                }
            });
        });
    }

    @Override
    public void useOnline(int index) {
        OnlinePictures pictures = ui.getOnline();
        if (pictures == null || ui.getBusy() || index >= online.size()) return;
        String type = pictures.getType();
        String url = online.get(index).url;
        PocketfinDialog d = new PocketfinDialog(activity).title("Use this picture?");
        d.text("Backdrop".equals(type) ? "It is added to the backdrops." : "It replaces the one there is now.");
        d.button("Cancel");
        d.button("Use it", ButtonKind.PRIMARY, () -> {
            if (!begin()) return;
            ItemEditUi shown = ui;
            String id = itemId;
            ask(api -> {
                api.patient();
                api.send(ItemImages.download(id, type, url));
                activity.onUi(() -> {
                    onlineAsked++;
                    shown.setOnline(null);
                });
                readImages(api, shown, id);
                done(shown, "Picture saved");
            });
        });
        d.show();
    }

    @Override
    public void upload(String type, String uri) {
        // The picker is not held back by a call still running, so this one waits its turn behind it
        ItemEditUi shown = ui;
        shown.setProblem("");
        shown.setBusy(true);
        String id = itemId;
        ask(api -> {
            Uri file = Uri.parse(uri);
            byte[] picture;
            try (InputStream in = activity.getContentResolver().openInputStream(file)) {
                if (in == null) throw new IOException("That file cannot be read.");
                picture = ItemImages.read(in, ItemImages.MAX_UPLOAD);
            } catch (SecurityException e) {
                throw new IOException("That file cannot be read.", e);
            }
            if (picture == null) throw new IOException("That picture is over 10 MB.");
            ItemImages.send(ItemImages.upload(id, type, activity.getContentResolver().getType(file), picture),
                    AdminKey.load(activity));
            readImages(api, shown, id);
            done(shown, "Picture saved");
        });
    }

    @Override
    public void deleteImage(String type, Integer index) {
        if (ui.getBusy()) return;
        PocketfinDialog d = new PocketfinDialog(activity).title("Delete this picture?");
        d.text("It is removed from the server. This cannot be undone.");
        d.button("Cancel");
        d.button("Delete", ButtonKind.DANGER, () -> {
            if (!begin()) return;
            ItemEditUi shown = ui;
            String id = itemId;
            ask(api -> {
                api.send(ItemImages.delete(id, type, index));
                readImages(api, shown, id);
                done(shown, "Picture deleted");
            });
        });
        d.show();
    }

    private void done(ItemEditUi shown, String message) {
        activity.onUi(() -> {
            shown.setBusy(false);
            Toast.makeText(activity, message, Toast.LENGTH_SHORT).show();
        });
    }
}
