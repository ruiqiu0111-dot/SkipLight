package cn.skiplight.app;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLConnection;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.zip.GZIPInputStream;

/** Downloads a community feed only after the user requests a rule update. */
final class RuleFetch {
    static final int MAX_BYTES = 3 * 1024 * 1024;
    private static final String[] SOURCES = {
            "https://gkd-subscription-667.pages.dev/gkd.json5",
            "https://raw.githubusercontent.com/Lin-arm/GKD_subscription/main/dist/gkd.json5"
    };
    private static final int CONNECT_TIMEOUT_MS = 10_000;
    private static final int READ_TIMEOUT_MS = 15_000;

    private RuleFetch() {}

    static RuleBook fetch(int minimumVersion) throws IOException {
        if (minimumVersion < 0) throw new IllegalArgumentException("minimumVersion");
        for (String source : SOURCES) {
            try {
                String text = download(source);
                RuleBook book = RuleBook.fromFeed(text);
                if (book != null && book.version > 0 && book.version >= minimumVersion) {
                    return book;
                }
            } catch (IOException | RuntimeException ignored) {
                // A failed or invalid endpoint must not prevent trying the fixed fallback.
            }
        }
        throw new IOException("无法获取有效规则，请检查网络后重试");
    }

    private static String download(String source) throws IOException {
        HttpURLConnection connection = null;
        try {
            URLConnection opened = new URL(source).openConnection();
            if (!(opened instanceof HttpURLConnection)) throw new IOException("Unsupported connection");
            connection = (HttpURLConnection) opened;
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
            connection.setReadTimeout(READ_TIMEOUT_MS);
            connection.setUseCaches(false);
            connection.setRequestMethod("GET");
            connection.setRequestProperty("Accept", "application/json, text/plain;q=0.9");
            connection.setRequestProperty("Accept-Encoding", "identity");
            // Do not allow a process-wide CookieHandler to attach an account cookie.
            connection.setRequestProperty("Cookie", "");
            connection.setRequestProperty("Cookie2", "");

            if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) {
                throw new IOException("Feed request failed");
            }

            String encoding = connection.getContentEncoding();
            InputStream input = connection.getInputStream();
            if (encoding != null && !encoding.trim().isEmpty()
                    && !"identity".equalsIgnoreCase(encoding.trim())) {
                if (!"gzip".equalsIgnoreCase(encoding.trim())) {
                    input.close();
                    throw new IOException("Unsupported feed encoding");
                }
                input = new GZIPInputStream(input);
            }
            try (InputStream body = input) {
                byte[] bytes = readBounded(body, MAX_BYTES);
                return decodeUtf8(bytes);
            }
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    static byte[] readBounded(InputStream input, int maximumBytes) throws IOException {
        if (input == null) throw new NullPointerException("input");
        if (maximumBytes < 0) throw new IllegalArgumentException("maximumBytes");
        ByteArrayOutputStream output = new ByteArrayOutputStream(Math.min(maximumBytes, 16 * 1024));
        byte[] buffer = new byte[8 * 1024];
        int total = 0;
        while (true) {
            int remaining = maximumBytes - total;
            int allowed = remaining < buffer.length ? remaining + 1 : buffer.length;
            int count = input.read(buffer, 0, allowed);
            if (count < 0) break;
            if (count == 0) {
                int next = input.read();
                if (next < 0) break;
                if (total == maximumBytes) throw new IOException("Feed exceeds size limit");
                output.write(next);
                total++;
                continue;
            }
            if (count > maximumBytes - total) throw new IOException("Feed exceeds size limit");
            output.write(buffer, 0, count);
            total += count;
        }
        return output.toByteArray();
    }

    static String decodeUtf8(byte[] bytes) throws IOException {
        if (bytes == null) throw new NullPointerException("bytes");
        try {
            String text = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes)).toString();
            return text.startsWith("\uFEFF") ? text.substring(1) : text;
        } catch (CharacterCodingException invalidUtf8) {
            throw new IOException("Feed is not valid UTF-8", invalidUtf8);
        }
    }
}
