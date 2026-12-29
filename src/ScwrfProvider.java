import java.awt.image.BufferedImage;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.DoubleConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import ucar.ma2.Array;
import ucar.nc2.Attribute;
import ucar.nc2.NetcdfFile;
import ucar.nc2.NetcdfFiles;
import ucar.nc2.Variable;

/** SCWRF NetCDF frames, listed by the manifest on models.temeculaweatherservice.com. */
public class ScwrfProvider implements Models.Provider {

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15)).followRedirects(HttpClient.Redirect.NORMAL).build();

    private static final String BASE = "https://models.temeculaweatherservice.com";
    private static final DateTimeFormatter CYCLE = DateTimeFormatter.ofPattern("yyyyMMddHH");

    private static final float KNOTS = 1.943844f;

    private record Manifest(LocalDateTime cycle, int hours, Map<Integer, String> urls) {}

    private static volatile Manifest manifest;
    private static volatile double[] projection;   // stand_lon, truelat1, truelat2

    static int forecastHours() {
        Manifest m = manifest;
        return m == null ? 48 : m.hours();
    }

    /** Products that can be made from the fields in the SCWRF NetCDF files. */
    static boolean supports(String product) {
        return switch (product) {
            case "Composite Reflectivity", "2 m Temperature", "2 m Dewpoint", "2 m Relative Humidity",
                 "10 m Wind", "Surface Pressure", "1 h Precipitation", "3 h Precipitation",
                 "6 h Precipitation", "12 h Precipitation", "24 h Precipitation" -> true;
            default -> false;
        };
    }

    @Override
    public BufferedImage fetch(Models.Spec spec, Models.Product product, LocalDateTime run, int hour,
                               DoubleConsumer progress) throws Exception {
        progress.accept(5);
        String name = product.name;
        int span = name.endsWith("h Precipitation") ? Integer.parseInt(name.substring(0, name.indexOf(' '))) : 0;
        if (span > hour) throw new IOException("A " + span + " h total is not available before F" + span);

        Grib2 grid;
        float[] out;
        try (NetcdfFile nf = open(run, hour)) {
            progress.accept(40);
            grid = grid(nf);
            switch (name) {
                case "Composite Reflectivity" -> out = read(nf, "composite_reflectivity");
                case "2 m Temperature" -> out = scale(read(nf, "air_temperature_2m"), 1.8f, -459.67f);
                case "2 m Dewpoint" -> out = scale(read(nf, "dew_point_temperature_2m"), 1.8f, -459.67f);
                case "2 m Relative Humidity" -> out = humidity(read(nf, "air_temperature_2m"),
                        read(nf, "dew_point_temperature_2m"));
                case "Surface Pressure" -> out = scale(read(nf, "surface_air_pressure"), 0.01f, 0);
                case "10 m Wind" -> {
                    float[] u = read(nf, "eastward_wind_10m"), v = read(nf, "northward_wind_10m");
                    for (int i = 0; i < u.length; i++) u[i] = (float) Math.hypot(u[i], v[i]) * KNOTS;
                    out = u;
                }
                default -> {
                    if (span == 0 || !supports(name)) throw new IOException("SCWRF files have no " + name);
                    out = read(nf, "precipitation_accumulated");
                }
            }
        }
        if (span > 0) {
            // The files hold the total since the start of the run.
            try (NetcdfFile before = open(run, hour - span)) {
                float[] start = read(before, "precipitation_accumulated");
                for (int i = 0; i < out.length; i++) out[i] = Math.max(0, out[i] - start[i]) / 25.4f;
            }
        }
        grid.values = out;
        progress.accept(85);
        BufferedImage img = ModelImage.of(grid, name, out, null, 60);
        progress.accept(100);
        return img;
    }

    private static NetcdfFile open(LocalDateTime run, int hour) throws Exception {
        return NetcdfFiles.openInMemory("scwrf", bytes(frameUrl(run, hour)));
    }

    private static float[] read(NetcdfFile nf, String name) throws IOException {
        Variable v = nf.findVariable(name);
        if (v == null) throw new IOException("This SCWRF file has no " + name);
        Array a = v.read();
        Attribute fill = v.findAttribute("_FillValue");
        float missing = fill == null ? -9999f : fill.getNumericValue().floatValue();
        float[] out = new float[(int) a.getSize()];
        for (int i = 0; i < out.length; i++) {
            float x = a.getFloat(i);
            out[i] = x == missing ? Float.NaN : x;
        }
        return out;
    }

    private static float[] scale(float[] v, float m, float b) {
        for (int i = 0; i < v.length; i++) v[i] = v[i] * m + b;
        return v;
    }

    private static float[] humidity(float[] t, float[] td) {
        float[] out = new float[t.length];
        for (int i = 0; i < t.length; i++) {
            double c = t[i] - 273.15, d = td[i] - 273.15;
            out[i] = (float) Math.min(100, 100 * Math.exp(17.67 * d / (d + 243.5) - 17.67 * c / (c + 243.5)));
        }
        return out;
    }

    /** The files carry 2-D latitude/longitude on a Lambert grid. */
    static Grib2 grid(NetcdfFile nf) throws Exception {
        Variable lat = nf.findVariable("latitude");
        if (lat == null || lat.getRank() != 2) throw new IOException("This SCWRF file has no 2-D latitude grid");
        int ny = lat.getShape()[0], nx = lat.getShape()[1];
        Attribute dx = nf.findGlobalAttribute("DX_m"), dy = nf.findGlobalAttribute("DY_m");
        if (dx == null || dy == null) throw new IOException("This SCWRF file has no grid spacing");
        double[] p = projection();
        return Grib2.lambert(nx, ny, read(nf, "latitude")[0], read(nf, "longitude")[0], p[0], p[1], p[2],
                dx.getNumericValue().doubleValue(), dy.getNumericValue().doubleValue());
    }

    private static double[] projection() throws Exception {
        double[] p = projection;
        if (p == null) {
            String body = text(BASE + "/SCWRF/domain.json");
            p = new double[]{number(body, "stand_lon"), number(body, "truelat1"), number(body, "truelat2")};
            projection = p;
        }
        return p;
    }

    private static double number(String json, String key) throws IOException {
        Matcher m = Pattern.compile("\"" + key + "\"\\s*:\\s*(-?[0-9.]+)").matcher(json);
        if (!m.find()) throw new IOException("SCWRF domain.json has no " + key);
        return Double.parseDouble(m.group(1));
    }

    private static Manifest parse(String body) throws IOException {
        Matcher cycle = Pattern.compile("\"cycle\"\\s*:\\s*\"(\\d{10})\"").matcher(body);
        if (!cycle.find()) throw new IOException("SCWRF manifest has no cycle");
        Map<Integer, String> urls = new ConcurrentHashMap<>();
        Matcher file = Pattern.compile("\"url\"\\s*:\\s*\"([^\"]*scwrf_f(\\d+)\\.nc)\"").matcher(body);
        int last = 0;
        while (file.find()) {
            int hour = Integer.parseInt(file.group(2));
            urls.put(hour, file.group(1));
            last = Math.max(last, hour);
        }
        if (urls.isEmpty()) throw new IOException("SCWRF manifest lists no NetCDF files");
        return new Manifest(LocalDateTime.parse(cycle.group(1), CYCLE), last, urls);
    }

    private static String frameUrl(LocalDateTime run, int hour) throws Exception {
        Manifest m = manifest;
        if (m == null || !m.cycle().equals(run)) {
            activeCycle();
            m = manifest;
        }
        if (!m.cycle().equals(run)) throw new IOException("A newer SCWRF run is out. Press Refresh runs.");
        String url = m.urls().get(hour);
        if (url == null) throw new IOException("SCWRF frame F" + hour + " not posted yet.");
        return url;
    }

    private static String text(String url) throws IOException, InterruptedException {
        return new String(bytes(url), StandardCharsets.UTF_8);
    }

    private static byte[] bytes(String url) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(60)).header("User-Agent", "WXDC/1.0").GET().build();
        for (int attempt = 1; ; attempt++) {
            HttpResponse<byte[]> response = HTTP.send(request, HttpResponse.BodyHandlers.ofByteArray());
            int status = response.statusCode();
            if (status == 200) return response.body();
            if (status == 404) throw new IOException("Not posted yet: " + url);
            if (status >= 500 && attempt < 3) {
                Thread.sleep(1000L * attempt);
                continue;
            }
            throw new IOException("SCWRF server returned HTTP " + status);
        }
    }

    @Override
    public String downloadRun(Models.Spec spec, LocalDateTime run, int hour, Models.Product product) throws Exception {
        Path target = Path.of(System.getProperty("user.home"), ".wxdc", "scwrf",
                String.format("scwrf_%s_f%03d.nc", run.format(CYCLE), hour));
        if (Files.exists(target)) return target.toString();
        Files.createDirectories(target.getParent());
        Files.write(target, bytes(frameUrl(run, hour)));
        return target.toString();
    }

    public static LocalDateTime activeCycle() throws Exception {
        Manifest m = parse(text(BASE + "/latest/SCWRF.json"));
        manifest = m;
        System.err.println("[SCWRF] active cycle: " + m.cycle().format(CYCLE) + ", F00-F" + m.hours());
        return m.cycle();
    }
}
