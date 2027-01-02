package dev.waadarsh.pocketfin;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Locale;

/** An item's pictures: listing, finding online, uploading and deleting them. */
final class ItemImages {

    /** The largest picture uploaded. As text it is a third larger, and the server stops at about 30 MB. */
    static final int MAX_UPLOAD = 10 * 1024 * 1024;
    private static final int MAX_PREVIEW = 8 * 1024 * 1024;
    static final int ONLINE_LIMIT = 30;
    private static final List<String> TYPES = Arrays.asList("image/jpeg", "image/png", "image/webp", "image/gif");

    private ItemImages() {}

    static final class Image {
        String type;
        /** Null for the kinds an item has one of. */
        Integer index;
        String tag;
        int width;
        int height;
    }

    static final class Online {
        String url;
        String preview;
        String source;
        String language;
        int width;
        int height;
    }

    /** A picture on its way to the server: base64 text, under the picture's own content type. */
    static final class Upload {
        final String path;
        final String contentType;
        final byte[] body;

        Upload(String path, String contentType, byte[] body) {
            this.path = path;
            this.contentType = contentType;
            this.body = body;
        }
    }

    static ServerApi.Request list(String itemId) {
        return new ServerApi.Request("GET", "/Items/" + itemId + "/Images", null);
    }

    static List<Image> images(JSONArray infos) throws JSONException {
        List<Image> found = new ArrayList<>();
        for (int i = 0; i < infos.length(); i++) {
            JSONObject json = infos.getJSONObject(i);
            Image image = new Image();
            image.type = json.getString("ImageType");
            image.index = json.isNull("ImageIndex") ? null : json.getInt("ImageIndex");
            image.tag = json.isNull("ImageTag") ? "" : json.optString("ImageTag");
            image.width = json.optInt("Width");
            image.height = json.optInt("Height");
            found.add(image);
        }
        return found;
    }

    /** A copy small enough to show. */
    static String preview(String itemId, Image image) {
        return ServerApi.query("/Items/" + itemId + "/Images/" + image.type
                        + (image.index == null ? "" : "/" + image.index),
                "tag", image.tag, "maxWidth", "600", "maxHeight", "600", "quality", "85");
    }

    static ServerApi.Request delete(String itemId, String type, Integer index) {
        return new ServerApi.Request("DELETE",
                "/Items/" + itemId + "/Images/" + type + (index == null ? "" : "/" + index), null);
    }

    static ServerApi.Request online(String itemId, String type) {
        return new ServerApi.Request("GET", ServerApi.query("/Items/" + itemId + "/RemoteImages",
                "type", type, "limit", String.valueOf(ONLINE_LIMIT)), null);
    }

    static List<Online> online(JSONObject result) throws JSONException {
        List<Online> found = new ArrayList<>();
        JSONArray images = result.optJSONArray("Images");
        for (int i = 0; images != null && i < images.length(); i++) {
            JSONObject json = images.getJSONObject(i);
            Online image = new Online();
            image.url = json.isNull("Url") ? "" : json.optString("Url");
            if (image.url.isEmpty()) continue;
            image.preview = json.isNull("ThumbnailUrl") ? "" : json.optString("ThumbnailUrl");
            if (image.preview.isEmpty()) image.preview = image.url;
            image.source = json.isNull("ProviderName") ? "" : json.optString("ProviderName");
            image.language = json.isNull("Language") ? "" : json.optString("Language");
            image.width = json.optInt("Width");
            image.height = json.optInt("Height");
            found.add(image);
        }
        return found;
    }

    /** Has the server fetch that picture. A backdrop is added; the other kinds are replaced. */
    static ServerApi.Request download(String itemId, String type, String url) {
        return new ServerApi.Request("POST", ServerApi.query("/Items/" + itemId + "/RemoteImages/Download",
                "type", type, "imageUrl", url), null);
    }

    static String size(int width, int height) {
        return width > 0 && height > 0 ? width + " × " + height : "";
    }

    static Upload upload(String itemId, String type, String contentType, byte[] picture) throws IOException {
        String kind = contentType == null ? "" : contentType.toLowerCase(Locale.ROOT);
        if (!TYPES.contains(kind)) throw new IOException("Choose a JPEG, PNG, WebP or GIF picture.");
        if (picture.length == 0) throw new IOException("That file is empty.");
        if (picture.length > MAX_UPLOAD) throw new IOException("That picture is over 10 MB.");
        return new Upload("/Items/" + itemId + "/Images/" + type, kind, Base64.getEncoder().encode(picture));
    }

    /** The whole stream, or null when it holds more than {@code limit} bytes. */
    static byte[] read(InputStream in, int limit) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        for (int n; (n = in.read(buffer)) > 0; ) {
            if (out.size() + n > limit) return null;
            out.write(buffer, 0, n);
        }
        return out.toByteArray();
    }

    static void send(Upload upload, String key) throws IOException {
        HttpURLConnection connection = (HttpURLConnection)
                new URL("http://" + ServerApi.HOST + ":" + ServerApi.PORT + upload.path).openConnection();
        try {
            connection.setRequestMethod("POST");
            connection.setConnectTimeout(3000);
            connection.setReadTimeout(120000);
            connection.setRequestProperty("Authorization", ServerApi.authorization(key));
            connection.setRequestProperty("Content-Type", upload.contentType);
            connection.setDoOutput(true);
            connection.setFixedLengthStreamingMode(upload.body.length);
            try (OutputStream out = connection.getOutputStream()) {
                out.write(upload.body);
            }
            int code = connection.getResponseCode();
            if (code >= 300) throw new ServerApi.Refused("POST", ServerApi.shownPath(upload.path), code, "");
        } finally {
            connection.disconnect();
        }
    }

    /** A picture from this phone's server. Null when it cannot be had. */
    static Bitmap own(String path, String key) {
        return fetch("http://" + ServerApi.HOST + ":" + ServerApi.PORT + path, ServerApi.authorization(key));
    }

    /** A preview from the online database. The key is never sent there. */
    static Bitmap remote(String url) {
        return url.startsWith("http://") || url.startsWith("https://") ? fetch(url, null) : null;
    }

    private static Bitmap fetch(String url, String authorization) {
        try {
            HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
            try {
                connection.setConnectTimeout(3000);
                connection.setReadTimeout(15000);
                if (authorization != null) connection.setRequestProperty("Authorization", authorization);
                if (connection.getResponseCode() != 200) return null;
                byte[] data;
                try (InputStream in = connection.getInputStream()) {
                    data = read(in, MAX_PREVIEW);
                }
                if (data == null) return null;
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(data, 0, data.length, options);
                options.inSampleSize = 1;
                while (Math.max(options.outWidth, options.outHeight) / options.inSampleSize > 900) {
                    options.inSampleSize *= 2;
                }
                options.inJustDecodeBounds = false;
                return BitmapFactory.decodeByteArray(data, 0, data.length, options);
            } finally {
                connection.disconnect();
            }
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }
}
