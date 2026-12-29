import java.net.URI;
import java.net.URLEncoder;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.regex.*;

/** Online lookup (OpenStreetMap, api.weather.gov, FCC) for what is under a warning polygon. */
final class PlaceLookup {
    static final class Result {
        final List<String> areas = new ArrayList<>(), places = new ArrayList<>();
        String near = "";
        boolean failed;
    }
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    private static String get(String url) throws Exception {
        HttpRequest r = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(30))
                .header("User-Agent", "WXDC (github.com/TemeculaWeatherTeen/WXDC)").build();
        HttpResponse<String> res = HTTP.send(r, HttpResponse.BodyHandlers.ofString());
        if (res.statusCode() != 200) throw new java.io.IOException("HTTP " + res.statusCode());
        return res.body();
    }

    private static String overpass(String query) throws Exception {
        return get("https://overpass-api.de/api/interpreter?data=" + URLEncoder.encode(query, StandardCharsets.UTF_8));
    }

    /** polygon points are {lat, lon}. Blocks, so call it off the UI thread. */
    static Result find(List<double[]> polygon) {
        Result out = new Result();
        StringBuilder poly = new StringBuilder();
        double lat = 0, lon = 0;
        for (double[] p : polygon) {
            poly.append(p[0]).append(' ').append(p[1]).append(' ');
            lat += p[0] / polygon.size();
            lon += p[1] / polygon.size();
        }
        String in = "(poly:\"" + poly.toString().trim() + "\");";
        try { // towns, schools, airports, harbors and landmarks inside the polygon
            String csv = overpass("[out:csv(name;false)][timeout:25];("
                    + "node[place~\"^(city|town|village|suburb|island)$\"]" + in
                    + "nwr[aeroway=aerodrome]" + in + "nwr[amenity=school]" + in
                    + "nwr[leisure=marina]" + in + "node[man_made=lighthouse]" + in
                    + "node[natural~\"^(cape|bay|reef)$\"]" + in + ");out 40;");
            for (String line : csv.split("\n")) {
                String name = line.trim();
                if (!name.isEmpty() && !out.places.contains(name)) out.places.add(name);
            }
        } catch (Exception e) { out.failed = true; }
        try { // nearest town to the middle, within 100 km
            String csv = overpass("[out:csv(::lat,::lon,name;false)][timeout:25];node[place~\"^(city|town)$\"](around:100000,"
                    + lat + "," + lon + ");out;");
            double best = Double.MAX_VALUE;
            for (String line : csv.split("\n")) {
                String[] f = line.trim().split("\t");
                if (f.length < 3) continue;
                double north = (lat - Double.parseDouble(f[0])) * 69.0;
                double east = (lon - Double.parseDouble(f[1])) * 69.0 * Math.cos(Math.toRadians(lat));
                double miles = Math.hypot(north, east);
                if (miles >= best) continue;
                best = miles;
                String[] dirs = {"north", "northeast", "east", "southeast", "south", "southwest", "west", "northwest"};
                int d = (int) Math.round(((Math.toDegrees(Math.atan2(east, north)) + 360) % 360) / 45) % 8;
                out.near = miles < 2 ? f[2] : Math.round(miles) + " miles " + dirs[d] + " of " + f[2];
            }
        } catch (Exception e) { out.failed = true; }
        // marine zone names, then counties, at the middle and corners
        List<double[]> points = new ArrayList<>(polygon);
        points.add(0, new double[]{lat, lon});
        for (double[] p : points) {
            String at = String.format(Locale.ROOT, "%.4f,%.4f", p[0], p[1]);
            try {
                addAll(out.areas, "\"name\"\\s*:\\s*\"([^\"]+)\"", get("https://api.weather.gov/zones?type=coastal&point=" + at));
            } catch (Exception e) { out.failed = true; }
            try {
                addAll(out.areas, "\"county_name\"\\s*:\\s*\"([^\"]+)\"",
                        get(String.format(Locale.ROOT, "https://geo.fcc.gov/api/census/area?lat=%.4f&lon=%.4f&format=json", p[0], p[1])));
            } catch (Exception e) { out.failed = true; }
        }
        return out;
    }

    private static void addAll(List<String> list, String regex, String body) {
        Matcher m = Pattern.compile(regex).matcher(body);
        while (m.find()) if (!list.contains(m.group(1))) list.add(m.group(1));
    }
}