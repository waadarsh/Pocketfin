package dev.waadarsh.pocketfin;

import org.junit.Assert;
import org.junit.Test;

import java.nio.charset.StandardCharsets;

public class JellyfinNetworkConfigTest {

    private static String updated(String xml) {
        return JellyfinNetworkConfig.updated(xml.getBytes(StandardCharsets.UTF_8));
    }

    private static String config(String body) {
        return "<?xml version=\"1.0\" encoding=\"utf-8\"?><NetworkConfiguration>" + body + "</NetworkConfiguration>";
    }

    @Test
    public void writesDefaultsWhenThereIsNoUsableFile() {
        Assert.assertEquals(JellyfinNetworkConfig.DEFAULT_XML, JellyfinNetworkConfig.updated(null));
        Assert.assertEquals(JellyfinNetworkConfig.DEFAULT_XML, updated(""));
        Assert.assertEquals(JellyfinNetworkConfig.DEFAULT_XML, updated("<NetworkConfiguration><Requ"));
        Assert.assertEquals(JellyfinNetworkConfig.DEFAULT_XML, updated("<Other/>"));
    }

    @Test
    public void leavesTheUsersSettingsAlone() {
        Assert.assertNull(updated(JellyfinNetworkConfig.DEFAULT_XML));
        Assert.assertNull(updated(config("<InternalHttpPort>8096</InternalHttpPort>"
                + "<EnableRemoteAccess>false</EnableRemoteAccess><PublicHttpPort>80</PublicHttpPort>"
                + "<KnownProxies><string>10.0.0.2</string></KnownProxies>"
                + "<LocalNetworkAddresses><string>127.0.0.1</string><string>100.64.0.1</string></LocalNetworkAddresses>")));
    }

    @Test
    public void putsBackOnlyWhatTheAppNeeds() {
        String result = updated(config("<InternalHttpPort>9000</InternalHttpPort><RequireHttps>true</RequireHttps>"
                + "<EnableIPv4>false</EnableIPv4><BaseUrl>/jf</BaseUrl>"
                + "<KnownProxies><string>10.0.0.2</string></KnownProxies>"));
        Assert.assertTrue(result.contains("<InternalHttpPort>8096</InternalHttpPort>"));
        Assert.assertTrue(result.contains("<RequireHttps>false</RequireHttps>"));
        Assert.assertTrue(result.contains("<EnableIPv4>true</EnableIPv4>"));
        Assert.assertFalse(result.contains("/jf"));
        Assert.assertTrue(result.contains("<string>10.0.0.2</string>"));
        Assert.assertNull(updated(result));
    }

    @Test
    public void addsLoopbackToAListOfAddresses() {
        String result = updated(config(
                "<LocalNetworkAddresses><string>192.168.1.5</string></LocalNetworkAddresses>"));
        Assert.assertTrue(result.contains("<string>192.168.1.5</string>"));
        Assert.assertTrue(result.contains("<string>127.0.0.1</string>"));
        Assert.assertNull(updated(result));
    }
}
