import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

/** Sends warning records to the private localhost publisher. No GitHub token is stored in WXDC. */
final class WarningPublisherClient {
    private static final URI ENDPOINT = URI.create("http://127.0.0.1:8765/warnings");
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    private WarningPublisherClient() {}

    /** The launcher's key file comes first; TWS_LOCAL_API_KEY is the fallback. */
    private static String localKey() throws IOException {
        Path file = Path.of(System.getProperty("user.home"), ".wxdc", "publisher.key");
        String key = Files.exists(file) ? Files.readString(file).trim() : "";
        if (key.isEmpty()) key = System.getenv().getOrDefault("TWS_LOCAL_API_KEY", "").trim();
        if (key.isEmpty()) {
            throw new IOException("No publisher key found. Run Start-Publisher.bat once, then send again.");
        }
        return key;
    }

    static String publish(String json) throws IOException, InterruptedException {
        String key = localKey();
        HttpRequest request = HttpRequest.newBuilder(ENDPOINT)
                .timeout(Duration.ofSeconds(45))
                .header("Content-Type", "application/json; charset=utf-8")
                .header("Accept", "application/json")
                .header("X-TWS-Local-Key", key.trim())
                .POST(HttpRequest.BodyPublishers.ofString(json))
                .build();
        HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IOException("Publisher returned HTTP " + response.statusCode()
                    + (response.body().isBlank() ? "" : ": " + response.body()));
        }
        return response.body().isBlank()
                ? "The local publisher accepted the warning."
                : response.body();
    }
}