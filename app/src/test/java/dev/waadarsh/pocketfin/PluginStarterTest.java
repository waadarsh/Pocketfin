package dev.waadarsh.pocketfin;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Assert;
import org.junit.Test;

public class PluginStarterTest {

    @Test
    public void addsTheRepositoryAfterTheOnesAlreadyThere() throws Exception {
        JSONArray current = new JSONArray().put(new JSONObject().put("Name", "Jellyfin Stable")
                .put("Url", "https://repo.jellyfin.org/manifest.json").put("Enabled", false));
        JSONArray next = PluginStarter.withRepository(current, "Intro Skipper", "https://example.org/m.json");
        Assert.assertEquals(2, next.length());
        Assert.assertEquals("Jellyfin Stable", next.getJSONObject(0).getString("Name"));
        Assert.assertFalse(next.getJSONObject(0).getBoolean("Enabled"));
        Assert.assertEquals("https://example.org/m.json", next.getJSONObject(1).getString("Url"));
        Assert.assertNull(PluginStarter.withRepository(next, "Again", "https://example.org/m.json"));
    }

    @Test
    public void findsAnInstalledPlugin() throws Exception {
        JSONArray plugins = new JSONArray().put(new JSONObject().put("Name", "Intro Skipper"));
        Assert.assertTrue(PluginStarter.isInstalled(plugins, "Intro Skipper"));
        Assert.assertFalse(PluginStarter.isInstalled(plugins, "Playback Reporting"));
    }

    @Test
    public void asksForThePluginByNameAndItsRepository() throws Exception {
        Assert.assertEquals("/Packages/Installed/Playback%20Reporting",
                PluginStarter.installPath(PluginStarter.PACK[0]));
        Assert.assertEquals("/Packages/Installed/Intro%20Skipper"
                        + "?repositoryUrl=https%3A%2F%2Fintro-skipper.org%2Fmanifest.json",
                PluginStarter.installPath(PluginStarter.PACK[1]));
    }
}
