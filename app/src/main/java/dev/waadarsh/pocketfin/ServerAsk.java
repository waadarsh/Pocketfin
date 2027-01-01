package dev.waadarsh.pocketfin;

import org.json.JSONException;

import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * Calls to the server for the item and source screens, on a thread of their own: a search of the
 * online databases is slow, and would hold the pages behind up.
 */
final class ServerAsk {

    private final ServerAdminActivity activity;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();

    ServerAsk(ServerAdminActivity activity) {
        this.activity = activity;
    }

    /**
     * @param failed    told why, on the main thread
     * @param signedOut run on the main thread when the server no longer takes the key
     */
    void ask(ServerAdminActivity.Work work, Consumer<String> failed, Runnable signedOut) {
        worker.execute(() -> {
            String key = AdminKey.load(activity);
            if (key == null) {
                activity.onUi(() -> signIn(signedOut));
                return;
            }
            try {
                work.run(new ServerApi(key));
            } catch (ServerApi.Refused e) {
                if (e.code == 401) {
                    AdminKey.clear(activity);
                    activity.onUi(() -> signIn(signedOut));
                } else {
                    activity.onUi(() -> failed.accept(e.getMessage()));
                }
            } catch (java.net.SocketTimeoutException e) {
                activity.onUi(() -> failed.accept("The server has not answered yet. It may still be working."));
            } catch (IOException | JSONException e) {
                activity.onUi(() -> failed.accept(String.valueOf(e.getMessage())));
            }
        });
    }

    private void signIn(Runnable signedOut) {
        signedOut.run();
        activity.ui.setStage(dev.waadarsh.pocketfin.ui.AdminStage.SIGN_IN);
    }

    void close() {
        worker.shutdown();
    }
}
