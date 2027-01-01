package dev.waadarsh.pocketfin.security;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.security.KeyStore;

import javax.crypto.spec.SecretKeySpec;

import dev.waadarsh.pocketfin.LegacyNames;

/** Saved passwords stay readable after an update: the key they were encrypted with is still used. */
public class PocketfinKeystoreCryptoTest {

    @Test
    public void aNewInstallGetsThePresentKeyName() throws Exception {
        KeyStore keys = KeyStore.getInstance("JCEKS");
        keys.load(null);
        assertEquals(PocketfinKeystoreCrypto.KEY_ALIAS, PocketfinKeystoreCrypto.keyAlias(keys));
    }

    @Test
    public void anExistingOldKeyIsKept() throws Exception {
        KeyStore keys = KeyStore.getInstance("JCEKS");
        keys.load(null);
        keys.setKeyEntry(LegacyNames.KEYSTORE_ALIAS, new SecretKeySpec(new byte[32], "AES"),
                new char[0], null);
        assertEquals("fishbowl_credential_master_key_v1", PocketfinKeystoreCrypto.keyAlias(keys));
    }
}
