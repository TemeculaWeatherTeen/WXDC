import java.awt.image.BufferedImage;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import ucar.ma2.Array;
import ucar.nc2.Attribute;
import ucar.nc2.NetcdfFile;
import ucar.nc2.Variable;
import ucar.nc2.NetcdfFiles;

public class ScwrfProvider implements Models.Provider {

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15)).followRedirects(HttpClient.Redirect.NORMAL).build();

    private static final String BASE = "https://raw.githubusercontent.com/TWS-Models/SCWRF/refs/heads/live";

    private static final List<String> REFLECTIVITY = List.of("REFLECTIVITY", "REFC", "REFL", "reflectivity", "refc", "refl", "dbz", "composite_reflectivity");
    private static final List<String> TEMP = List.of("TMP", "TEMP", "T2", "t2", "temperature", "temp", "2m_temperature", "t2m", "temperature_2m", "air_temperature");
    private static final List<String> DEWPOINT = List.of("DPT", "Dewpoint", "TD2", "td2", "dewpoint", "dew", "td", "dpt", "2m_dewpoint", "2m_dew", "dewpoint_2m");
    private static final List<String> RH = List.of("RH", "rh", "relative_humidity", "RH2", "rh2", "relative_humidity_2m");
    private static final List<String> PRESSURE = List.of("PRES", "PRESS", "PS", "ps", "PSFC", "psfc", "surface_pressure", "pressure", "surface_pressure");
    private static final List<String> MSLP = List.of("MSLP", "PRMSL", "MSL", "SLP", "slp", "prmsl", "pressure", "sea_level_pressure", "mslp");
    private static final List<String> CAPE = List.of("CAPE", "cape", "CAPE2D", "cape2d", "sbcape", "mlcape", "convective_available_potential_energy");
    private static final List<String> CIN = List.of("CIN", "cin", "CIN2D", "cin2d", "sbcin", "convective_inhibition");
    private static final List<String> HLCY = List.of("HLCY", "hlcy", "srhs", "u_helicity", "storm_relative_helicity");
    private static final List<String> PWAT = List.of("PWAT", "TPW", "PW", "pw", "precipitable_water", "pwat", "total_precipitable_water");
    private static final List<String> PRECIP = List.of("PRECIP", "PR", "APCP", "RAIN", "rain", "precip", "pr", "RAINNC", "RAINC", "rainc", "rainnc", "precipitation");
    private static final List<String> CLOUD = List.of("TCDC", "TCC", "CLDFRA", "cldfra", "cloud", "clt", "tcdc", "tcc", "cloud_fraction", "cloud_area_fraction");
    private static final List<String> WIND_U = List.of("UGRD", "U", "u", "U10", "u10", "ugrd", "uwnd", "eastward_wind");
    private static final List<String> WIND_V = List.of("VGRD", "V", "v", "V10", "v10", "vgrd", "vwnd", "northward_wind");
    private static final List<String> GUST = List.of("GUST", "gust", "gusts", "wspd_max", "wind_gust", "wind_speed_gust");
    private static final List<String> HGT = List.of("HGT", "H", "hgt", "gh", "z", "geopotential_height", "height");
    private static final List<String> LAT = List.of("latitude", "lat", "XLAT", "XLAT_U", "y");
    private static final List<String> LON = List.of("longitude", "lon", "XLONG", "XLONG_U", "x");

    @Override
    public BufferedImage fetch(Models.Spec spec, Models.Product product, LocalDateTime run, int hour,
                               DoubleConsumer progress) throws Exception {
        progress.accept(5);
        String url = frameUrl(run, hour);
        byte[] nc = bytes(url);
        progress.accept(40);
        NetcdfFile nf = NetcdfFiles.openInMemory("scwrf", nc);
        try {
            Variable data = findVariable(nf, varNames(product.name));
            if (data == null) {
                throw new IOException("SCWRF " + url + " has no variable for " + product.name + ". Available: " + allVariableNames(nf));
            }
            Array arr = data.read();
            int[] shape = arr.getShape();
            int ny, nx;
            float[] values;
            if (shape.length == 3 && shape[0] == 1) {
                ny = shape[1];
                nx = shape[2];
                values = layer(arr, 0, ny, nx);
            } else if (shape.length == 2) {
                ny = shape[0];
                nx = shape[1];
                values = toFloatArray(arr);
            } else {
                throw new IOException("SCWRF " + product.name + " has unexpected rank " + shape.length);
            }
            Grib2 grid = grid(nf, nx, ny);
            grid.values = applyScale(data, values);
            double interval = interval(product.name);
            progress.accept(85);
            return ModelImage.of(grid, product.name, grid.values, null, interval);
        } finally {
            nf.close();
        }
    }

    private static List<String> varNames(String name) {
        return switch (name) {
            case "Composite Reflectivity" -> REFLECTIVITY;
            case "2 m Temperature" -> TEMP;
            case "2 m Dewpoint" -> DEWPOINT;
            case "10 m Wind Gust" -> GUST;
            case "MSLP" -> MSLP;
            case "Surface Pressure" -> PRESSURE;
            case "SBCAPE" -> CAPE;
            case "SBCIN" -> CIN;
            case "0-3 km SRH" -> HLCY;
            case "Total Precipitable Water" -> PWAT;
            case "1 h Precipitation", "3 h Precipitation", "6 h Precipitation",
                 "12 h Precipitation", "24 h Precipitation", "48 h Precipitation" -> PRECIP;
            case "Total Cloud Cover" -> CLOUD;
            case "10 m Wind", "500 mb Wind" -> concat(WIND_U, WIND_V);
            case "700 mb Temperature", "850 mb Temperature", "500 mb Temperature" -> TEMP;
            case "700 mb Relative Humidity", "850 mb Relative Humidity", "500 mb Relative Humidity",
                 "2 m Relative Humidity" -> RH;
            case "500 mb Heights / Wind" -> concat(HGT, concat(WIND_U, WIND_V));
            default -> List.of();
        };
    }

    private static List<String> concat(List<String> a, List<String> b) {
        List<String> out = new ArrayList<>(a);
        out.addAll(b);
        return out;
    }

    private static Variable findVariable(NetcdfFile nf, List<String> names) {
        for (String n : names) {
            Variable v = nf.findVariable(n);
            if (v != null) return v;
            Variable ci = findVariableIgnoreCase(nf, n);
            if (ci != null) return ci;
        }
        return null;
    }

    private static Variable findVariableIgnoreCase(NetcdfFile nf, String name) {
        String target = name.toLowerCase(java.util.Locale.ROOT);
        for (Variable v : nf.getVariables()) {
            if (v.getShortName().toLowerCase(java.util.Locale.ROOT).equals(target)) return v;
        }
        return null;
    }

    private static List<String> allVariableNames(NetcdfFile nf) {
        List<String> out = new ArrayList<>();
        for (Variable v : nf.getVariables()) out.add(v.getShortName());
        return out;
    }

    private static float[] layer(Array arr, int t, int ny, int nx) throws IOException {
        Object flat = arr.get1DJavaArray(arr.getDataType());
        int total = ny * nx;
        float[] out = new float[total];
        if (flat instanceof float[]) {
            float[] f = (float[]) flat;
            System.arraycopy(f, 0, out, 0, total);
        } else if (flat instanceof double[]) {
            double[] d = (double[]) flat;
            for (int i = 0; i < total; i++) out[i] = (float) d[i];
        } else if (flat instanceof int[]) {
            int[] i = (int[]) flat;
            for (int k = 0; k < total; k++) out[k] = i[k];
        } else {
            throw new IOException("Unsupported SCWRF data array type: " + flat.getClass().getName());
        }
        return out;
    }

    private static float[] toFloatArray(Array arr) throws IOException {
        Object flat = arr.get1DJavaArray(arr.getDataType());
        int n = (int) arr.getSize();
        float[] out = new float[n];
        if (flat instanceof float[]) {
            System.arraycopy((float[]) flat, 0, out, 0, n);
        } else if (flat instanceof double[]) {
            double[] d = (double[]) flat;
            for (int i = 0; i < n; i++) out[i] = (float) d[i];
        } else if (flat instanceof int[]) {
            int[] i = (int[]) flat;
            for (int k = 0; k < n; k++) out[k] = i[k];
        } else {
            throw new IOException("Unsupported SCWRF data array type: " + flat.getClass().getName());
        }
        return out;
    }

    private static float[] applyScale(Variable v, float[] values) {
        Double scale = attrDouble(v, "scale_factor");
        Double offset = attrDouble(v, "add_offset");
        if (scale == null && offset == null) return values;
        float s = scale == null ? 1f : scale.floatValue();
        float b = offset == null ? 0f : offset.floatValue();
        for (int i = 0; i < values.length; i++) values[i] = values[i] * s + b;
        return values;
    }

    private static Double attrDouble(Variable v, String... names) {
        for (Attribute at : v.attributes()) {
            for (String n : names) {
                if (n.equals(at.getName())) {
                    Array values = at.getValues();
                    if (values.getSize() == 0) return null;
                    return firstNumber(values.get1DJavaArray(values.getDataType()));
                }
            }
        }
        return null;
    }

    private static Double firstNumber(Object value) {
        if (value instanceof Number) return ((Number) value).doubleValue();
        if (value instanceof double[]) {
            double[] a = (double[]) value;
            return a.length > 0 ? a[0] : null;
        }
        if (value instanceof float[]) {
            float[] a = (float[]) value;
            return a.length > 0 ? (double) a[0] : null;
        }
        if (value instanceof int[]) {
            int[] a = (int[]) value;
            return a.length > 0 ? (double) a[0] : null;
        }
        return null;
    }

    private static Grib2 grid(NetcdfFile nf, int nx, int ny) throws IOException {
        double[] lat = coord1D(nf, LAT, ny);
        double[] lon = coord1D(nf, LON, nx);
        return Grib2.latLon(nx, ny, lat[0], lon[0],
                ny > 1 ? (lat[ny - 1] - lat[0]) / (ny - 1) : 1,
                nx > 1 ? (lon[nx - 1] - lon[0]) / (nx - 1) : 1);
    }

    private static double[] coord1D(NetcdfFile nf, List<String> names, int count) throws IOException {
        for (String n : names) {
            Variable v = nf.findVariable(n);
            if (v != null) {
                Array arr = v.read();
                float[] f = toFloatArray(arr);
                if (f.length == count) {
                    double[] d = new double[count];
                    for (int i = 0; i < count; i++) d[i] = f[i];
                    return d;
                }
            }
        }
        throw new IOException("SCWRF has no 1D lat/lon coordinate variable");
    }

    private static double interval(String name) {
        return switch (name) {
            case "MSLP" -> 4;
            default -> 60;
        };
    }

    private static byte[] bytes(String url) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(30)).header("User-Agent", "WXDC/1.0").GET().build();
        for (int attempt = 1; ; attempt++) {
            HttpResponse<byte[]> response = HTTP.send(request, HttpResponse.BodyHandlers.ofByteArray());
            int status = response.statusCode();
            if (status == 404) throw new IOException("SCWRF frame F" + hourFrom(url) + " not posted yet.");
            if (status == 200) return response.body();
            if (status >= 500 && attempt < 3) {
                System.err.println("[SCWRF] HTTP " + status + " on " + url + ", retrying (" + attempt + "/3)");
                Thread.sleep(1000L * attempt);
                continue;
            }
            throw new IOException("SCWRF server returned HTTP " + status);
        }
    }

    private static int hourFrom(String url) {
        Matcher m = Pattern.compile("f(\\d+)\\.nc$").matcher(url);
        return m.find() ? Integer.parseInt(m.group(1)) : -1;
    }

    @Override
    public String downloadRun(Models.Spec spec, LocalDateTime run, int hour, Models.Product product) throws Exception {
        String file = String.format("scwrf_f%03d.nc", hour);
        Path target = Path.of(System.getProperty("user.home"), ".wxdc", "scwrf", file);
        if (Files.exists(target)) return target.toString();
        Files.createDirectories(target.getParent());
        Files.write(target, bytes(frameUrl(run, hour)));
        return target.toString();
    }

    private static String frameUrl(LocalDateTime run, int hour) {
        return BASE + "/runs/" + run.format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd"))
                + "/" + String.format("%02dz", run.getHour()) + "/netcdf/scwrf_f%03d.nc".formatted(hour);
    }

    public static LocalDateTime activeCycle() throws Exception {
        String body = new String(bytes(BASE + "/latest.json"), java.nio.charset.StandardCharsets.UTF_8);
        System.err.println("[SCWRF] latest.json body: " + body);
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\"cycle\"\\s*:\\s*\"(\\d{10})\"").matcher(body);
        if (!m.find()) {
            System.err.println("[SCWRF] no cycle field found in latest.json");
            return null;
        }
        String s = m.group(1);
        System.err.println("[SCWRF] active cycle: " + s);
        return LocalDateTime.of(
                Integer.parseInt(s.substring(0, 4)),
                Integer.parseInt(s.substring(4, 6)),
                Integer.parseInt(s.substring(6, 8)),
                Integer.parseInt(s.substring(8, 10)), 0);
    }
}
