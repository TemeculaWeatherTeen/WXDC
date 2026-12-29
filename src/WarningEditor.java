import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/** Independent warning-authoring workspace; it never reparents the Radar tab's map. */
public class WarningEditor extends JPanel {
    private static final ZoneId PACIFIC = ZoneId.of("America/Los_Angeles");
    private static final String[] EVENTS = {
            "Severe Thunderstorm Warning", "Winter Storm Warning", "Tornado Warning",
            "Special Marine Warning", "Dust Storm Warning", "High Wind Warning",
            "Snow Squall Warning", "Blizzard Warning", "Flash Flood Warning",
            "Special Weather Statement", "Blowing Dust Advisory", "Wind Advisory",
            "High Wind Watch", "Tornado Watch", "Severe Thunderstorm Watch",
            "Flood Watch", "Blizzard Watch"
    };
    private final RadarView radar;
    private final MapPanel map = new MapPanel();
    private final List<double[]> polygon = new ArrayList<>();
    private final DefaultListModel<String> vertexModel = new DefaultListModel<>();
    private final JLabel status = new JLabel("Choose Draw Polygon, then click four map points.");
    private final JComboBox<String> event = new JComboBox<>(EVENTS);
    private final JComboBox<String> threat = new JComboBox<>(new String[]{
            "None", "Minor", "Moderate", "Severe", "Extreme", "Devastating",
            "Catastrophic", "Life-threatening"});
    private final JSpinner speed = new JSpinner(new SpinnerNumberModel(25, 0, 300, 5));
    private final JTextField movement = new JTextField("ENE", 7);
    private final JTextField location = new JTextField("", 18);
    private final JTextArea preview = new JTextArea(9, 36);
    private final JButton draw = new JButton("Draw Polygon (4 points)");
    private final JButton clear = new JButton("Clear Polygon");

    public WarningEditor(RadarView radar) {
        super(new BorderLayout(8, 8));
        this.radar = radar;
        setBorder(new EmptyBorder(8, 8, 8, 8));
        setBackground(Ui.BG);

        JPanel editor = new JPanel();
        editor.setBackground(Ui.PANEL);
        editor.setBorder(new EmptyBorder(10, 10, 10, 10));
        editor.setLayout(new BoxLayout(editor, BoxLayout.Y_AXIS));

        JLabel heading = new JLabel("Warning Editor");
        heading.setFont(heading.getFont().deriveFont(Font.BOLD, 18f));
        heading.setForeground(Ui.TEXT);
        editor.add(heading);
        editor.add(Box.createVerticalStrut(10));

        addField(editor, "Warning type", event);
        addField(editor, "Threat level", threat);
        addField(editor, "Storm location / nearest landmark", location);
        addField(editor, "Movement direction", movement);
        addField(editor, "Movement speed (mph)", speed);

        JPanel polygonButtons = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 2));
        polygonButtons.setOpaque(false);
        polygonButtons.add(draw);
        polygonButtons.add(clear);
        editor.add(polygonButtons);
        editor.add(status);
        JList<String> vertices = new JList<>(vertexModel);
        vertices.setVisibleRowCount(4);
        JScrollPane vertexScroll = new JScrollPane(vertices);
        vertexScroll.setPreferredSize(new Dimension(320, 95));
        editor.add(vertexScroll);

        preview.setLineWrap(true);
        preview.setWrapStyleWord(true);
        preview.setEditable(false);
        preview.setText("Warning text preview will appear here.");
        editor.add(Box.createVerticalStrut(8));
        editor.add(new JLabel("Description preview"));
        editor.add(new JScrollPane(preview));

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        actions.setOpaque(false);
        JButton cancel = new JButton("Cancel");
        JButton send = new JButton("Send Warning");
        actions.add(cancel);
        actions.add(send);
        editor.add(Box.createVerticalStrut(8));
        editor.add(actions);

        map.setView(33.5, -117.15, 7);
        map.setAttribution("WXDC warning authoring · independent Temecula Weather Service");
        map.setPreferredSize(new Dimension(700, 600));
        JPanel mapPanel = new JPanel(new BorderLayout(4, 4));
        mapPanel.setOpaque(false);
        mapPanel.add(map, BorderLayout.CENTER);
        JLabel mapTitle = new JLabel("Warning polygon map · " + radar.selectedRadarSite());
        mapPanel.add(mapTitle, BorderLayout.NORTH);

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT,
                new JScrollPane(editor), mapPanel);
        split.setResizeWeight(0.42);
        split.setContinuousLayout(true);
        add(split, BorderLayout.CENTER);

        draw.addActionListener(e -> beginPolygon());
        clear.addActionListener(e -> clearPolygon());
        cancel.addActionListener(e -> {
            clearPolygon();
            status.setText("Warning authoring cancelled.");
        });
        send.addActionListener(e -> JOptionPane.showMessageDialog(this,
                "The authoring form is not connected to the authenticated WarningsData publisher yet. No warning was sent.",
                "Publisher not configured", JOptionPane.INFORMATION_MESSAGE));

        javax.swing.Timer sync = new javax.swing.Timer(1000, e -> syncRadar());
        sync.start();
        syncRadar();
        refreshPreview();
        event.addActionListener(e -> refreshPreview());
        threat.addActionListener(e -> refreshPreview());
        movement.addActionListener(e -> refreshPreview());
        speed.addChangeListener(e -> refreshPreview());
        location.addActionListener(e -> refreshPreview());
    }

    private static void addField(JPanel panel, String label, JComponent input) {
        JLabel title = new JLabel(label);
        title.setAlignmentX(Component.LEFT_ALIGNMENT);
        input.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));
        panel.add(title);
        panel.add(input);
        panel.add(Box.createVerticalStrut(6));
    }

    private void syncRadar() {
        RadarSweep sweep = radar.currentRadarSweep();
        if (sweep == null) {
            mapTitleText("National Mosaic selected in Radar; choose a single radar site to mirror reflectivity.");
            return;
        }
        double[] view = radar.map().viewState();
        map.applyView(view[0], view[1], (int) view[2]);
        map.setRadar(sweep);
        map.setCaption(sweep.site + " · " + sweep.kind + " · warning workspace");
        mapTitleText("Warning polygon map · " + sweep.site + " · " + sweep.kind);
    }

    private void mapTitleText(String value) {
        Component parent = map.getParent();
        if (parent instanceof JPanel p && p.getComponentCount() > 0
                && p.getComponent(0) instanceof JLabel label) label.setText(value);
    }

    private void beginPolygon() {
        polygon.clear();
        vertexModel.clear();
        draw.setEnabled(false);
        status.setText("Click map point 1 of 4.");
        map.setMapClickListener(ll -> {
            if (polygon.size() >= 4) return;
            polygon.add(ll);
            vertexModel.addElement(String.format("%d. %.5f, %.5f", polygon.size(), ll[0], ll[1]));
            List<MapPanel.Marker> markers = new ArrayList<>();
            for (int i = 0; i < polygon.size(); i++) {
                double[] p = polygon.get(i);
                markers.add(new MapPanel.Marker("warning-vertex-" + i, p[0], p[1]));
            }
            map.setMarkers(markers);
            if (polygon.size() == 4) {
                map.setMapClickListener(null);
                draw.setEnabled(true);
                status.setText("Four vertices captured. Polygon coordinates are ready for review.");
                refreshPreview();
            } else {
                status.setText("Click map point " + (polygon.size() + 1) + " of 4.");
            }
        });
    }

    private void clearPolygon() {
        map.setMapClickListener(null);
        polygon.clear();
        vertexModel.clear();
        map.setMarkers(List.of());
        draw.setEnabled(true);
        status.setText("Polygon cleared. Choose Draw Polygon to start again.");
        refreshPreview();
    }

    private void refreshPreview() {
        StringBuilder b = new StringBuilder();
        b.append(event.getSelectedItem()).append("\nTemecula Weather Service\n");
        b.append("Threat: ").append(threat.getSelectedItem()).append("\n");
        b.append("The Temecula Weather Service has issued a ").append(event.getSelectedItem()).append(".\n");
        if (!location.getText().isBlank())
            b.append("Storm location: ").append(location.getText().trim()).append(".\n");
        b.append("Storm movement: ").append(movement.getText().trim()).append(" at ")
                .append(speed.getValue()).append(" mph.\n");
        b.append("Polygon vertices: ").append(polygon.size()).append("/4\n");
        b.append("Issue time (Pacific): ").append(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm z")
                .withZone(PACIFIC).format(Instant.now()));
        preview.setText(b.toString());
    }

    /** Returns the four vertices in GeoJSON order [longitude, latitude], closed ring. */
    public List<double[]> geoJsonRing() {
        if (polygon.size() != 4) return List.of();
        List<double[]> ring = new ArrayList<>();
        for (double[] p : polygon) ring.add(new double[]{p[1], p[0]});
        ring.add(new double[]{polygon.get(0)[1], polygon.get(0)[0]});
        return List.copyOf(ring);
    }
}
