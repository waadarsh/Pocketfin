package dev.waadarsh.pocketfin;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * The two calls {@link ServerApi} is not made for: an install, which answers only once the plugin
 * has been downloaded, and a log file, which is too large to read whole.
 */
final class ServerExtrasCall {

    private ServerExtrasCall() {}

    static void install(String key, ServerApi.Request request) throws IOException {
        HttpURLConnection connection = open(key, request, 10 * 60_000);
        try {
            connection.setDoOutput(true);
            connection.setFixedLengthStreamingMode(0);
            try (OutputStream out = connection.getOutputStream()) {
                out.flush();
            }
            check(connection, request);
        } finally {
            connection.disconnect();
        }
    }

    static ServerLogFiles.Tail log(String key, String name) throws IOException {
        ServerApi.Request request = ServerLogFiles.read(name);
        HttpURLConnection connection = open(key, request, 30_000);
        try {
            check(connection, request);
            try (InputStream in = connection.getInputStream()) {
                return ServerLogFiles.tail(in, ServerLogFiles.SHOWN);
            }
        } finally {
            connection.disconnect();
        }
    }

    private static HttpURLConnection open(String key, ServerApi.Request request, int readTimeout) throws IOException {
        HttpURLConnection connection = (HttpURLConnection)
                new URL("http://" + ServerApi.HOST + ":" + ServerApi.PORT + request.path).openConnection();
        connection.setRequestMethod(request.method);
        connection.setConnectTimeout(3000);
        connection.setReadTimeout(readTimeout);
        connection.setRequestProperty("Authorization", ServerApi.authorization(key));
        return connection;
    }

    private static void check(HttpURLConnection connection, ServerApi.Request request) throws IOException {
        int code = connection.getResponseCode();
        if (code >= 300) {
            throw new ServerApi.Refused(request.method, ServerApi.shownPath(request.path), code, "");
        }
    }
}
