import javax.swing.*;
import javax.swing.border.*;
import java.awt.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.List;

/** Warning/watch authoring UI. Publishing is intentionally delegated to the local authenticated publisher. */
public class WarningEditor extends JPanel {
    private static final ZoneId PACIFIC = ZoneId.of("America/Los_Angeles");
    private static final String[] EVENTS = {
        "Severe Thunderstorm Warning","Winter Storm Warning","Tornado Warning","Special Marine Warning",
        "Dust Storm Warning","High Wind Warning","Snow Squall Warning","Blizzard Warning",
        "Flash Flood Warning","Special Weather Statement","Blowing Dust Advisory","Wind Advisory",
        "High Wind Watch","Tornado Watch","Severe Thunderstorm Watch","Flood Watch","Blizzard Watch"
    };
    private static final String[] THREATS = {"None","Minor","Moderate","Severe","Extreme","Devastating","Catastrophic","Life-Threatening"};
    private static final String[] HAZARDS = {"Wind Gusts of XX MPH","Hail up to XX inches in diameter","Possible tornado","Custom Message"};
    private static final String[] SOURCES = {"Radar indicated","Trained weather spotters","Law enforcement","Emergency management reported","Storm chasers reported","Webcam reported","Custom message"};
    private static final String[] IMPACTS = {"Roofs","Siding","Windows","Vehicles","Trees","Power lines","Custom message"};
    private static final String[] ACTIONS = {
        "For your protection move to an interior room on the lowest floor of a sturdy building, away from windows.",
        "If you are outdoors, in a mobile home, or in a vehicle, move to the closest substantial shelter and protect yourself from flying debris.",
        "Torrential rainfall may cause localized flash flooding. Do not drive your vehicle through flooded roadways.",
        "People are urged to secure loose objects that could be blown around or damaged by the wind.",
        "You should monitor later forecasts and be alert for possible Flood Warnings. Those living in areas prone to flooding should be prepared to take action and move to higher ground should flooding develop.",
        "You should monitor later forecasts and be alert for possible Severe Thunderstorm Warnings."
    };

    private final RadarView radar;
    private final MapPanel map = new MapPanel();
    private final List<double[]> polygon = new ArrayList<>();
    private final DefaultListModel<String> vertexModel = new DefaultListModel<>();
    private final DefaultListModel<String> eventModel = new DefaultListModel<>();
    private final JList<String> eventList = new JList<>(eventModel);
    private final JComboBox<String> threat = new JComboBox<>(THREATS);
    private final JTextField search = new JTextField();
    private final JSpinner start = dateSpinner(new Date(System.currentTimeMillis()+60_000));
    private final JSpinner end = dateSpinner(new Date(System.currentTimeMillis()+3_600_000));
    private final JPanel hazardCards = cardPanel(), sourceCards = cardPanel(), impactCards = cardPanel();
    private final JPanel actionChecks = new JPanel();
    private final JTextArea preview = new JTextArea(8, 32);
    private final JLabel status = new JLabel("Draw a four-point warning polygon to begin.");
    private final JButton draw = new JButton("Draw 4-Point Polygon");
    private final JButton undoPoint = new JButton("Undo Point");
    private final JButton clearPolygonButton = new JButton("Clear Polygon");
    private final JLabel polygonCount = new JLabel("0 / 4 points");
    private boolean polygonDrawing = false;
    private final JTextField stormLocation = new JTextField(12);
    private final JTextField movementDirection = new JTextField("ENE", 6);
    private final JSpinner movementSpeed = new JSpinner(new SpinnerNumberModel(25,0,300,5));
    private final JSpinner observationTime = dateSpinner(new Date());
    private final List<JCheckBox> actionBoxes = new ArrayList<>();
    private final List<String> hazards = new ArrayList<>(), sources = new ArrayList<>(), impacts = new ArrayList<>();
    private JLabel mapTitle;

    public WarningEditor(RadarView radar) {
        super(new BorderLayout(6,6));
        this.radar=radar;
        setBorder(new EmptyBorder(5,5,5,5));
        setBackground(Ui.BG);
        JPanel editor = new JPanel();
        editor.setBackground(Ui.PANEL);
        editor.setBorder(new EmptyBorder(8,8,8,8));
        editor.setLayout(new BoxLayout(editor,BoxLayout.Y_AXIS));

        JLabel heading=new JLabel("Warning Editor");
        heading.setForeground(Ui.TEXT); heading.setFont(heading.getFont().deriveFont(Font.BOLD,16f));
        heading.setAlignmentX(CENTER_ALIGNMENT);
        editor.add(heading); editor.add(Box.createVerticalStrut(6));

        // Keep the polygon maker at the top of the editor so it is visible without
        // scrolling through the warning fields.
        JPanel polygonMaker = new JPanel(new BorderLayout(6,8));
        polygonMaker.setBackground(new Color(32,42,54));
        polygonMaker.setBorder(new CompoundBorder(new LineBorder(Ui.BORDER,1,true),new EmptyBorder(7,7,7,7)));
        JLabel polygonHeading = new JLabel("WARNING AREA · POLYGON MAKER");
        polygonHeading.setForeground(Ui.TEXT);
        polygonHeading.setFont(polygonHeading.getFont().deriveFont(Font.BOLD,11f));
        polygonMaker.add(polygonHeading,BorderLayout.NORTH);
        JPanel polygonButtons = new JPanel(new GridLayout(1,3,4,0));
        polygonButtons.setOpaque(false);
        draw.setToolTipText("Click four corners on the map to create the warning area.");
        undoPoint.setToolTipText("Remove the most recently placed polygon point.");
        clearPolygonButton.setToolTipText("Remove all polygon points.");
        compactButton(draw); compactButton(undoPoint); compactButton(clearPolygonButton);
        polygonButtons.add(draw); polygonButtons.add(undoPoint); polygonButtons.add(clearPolygonButton);
        polygonMaker.add(polygonButtons,BorderLayout.CENTER);
        JPanel polygonInfo = new JPanel(new BorderLayout(6,0)); polygonInfo.setOpaque(false);
        polygonCount.setForeground(Ui.TEXT);
        status.setForeground(Ui.TEXT);
        polygonInfo.add(polygonCount,BorderLayout.WEST);
        polygonInfo.add(status,BorderLayout.CENTER);
        polygonMaker.add(polygonInfo,BorderLayout.SOUTH);
        polygonMaker.setAlignmentX(CENTER_ALIGNMENT);
        editor.add(polygonMaker); editor.add(Box.createVerticalStrut(4));

        addSection(editor,"Warning Type");
        search.setMaximumSize(new Dimension(Integer.MAX_VALUE,23));
        search.setPreferredSize(new Dimension(180,23));
        search.setFont(search.getFont().deriveFont(11f));
        search.setToolTipText("Filter warning types");
        editor.add(search); editor.add(Box.createVerticalStrut(3));
        for (String name : EVENTS) eventModel.addElement(name);
        eventList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        eventList.setVisibleRowCount(5);
        eventList.setFixedCellHeight(21);
        eventList.setFont(eventList.getFont().deriveFont(11f));
        eventList.setBackground(Ui.PANEL);
        eventList.setForeground(Ui.TEXT);
        eventList.setSelectionBackground(new Color(65,82,101));
        eventList.setSelectionForeground(Color.WHITE);
        eventList.setSelectedIndex(0);
        JScrollPane eventScroll = new JScrollPane(eventList);
        eventScroll.setPreferredSize(new Dimension(220,108));
        eventScroll.setMaximumSize(new Dimension(Integer.MAX_VALUE,108));
        eventScroll.setBorder(new LineBorder(Ui.BORDER));
        eventScroll.setAlignmentX(LEFT_ALIGNMENT);
        editor.add(eventScroll);
        addSection(editor,"Warning Threat"); addControl(editor,threat);
        addSection(editor,"Warning Start Time (Pacific)"); addControl(editor,start);
        addSection(editor,"Warning End Time (Pacific)"); addControl(editor,end);

        addSection(editor,"Warning Hazard"); addCardSection(editor,hazardCards,"+ Add Hazard",HAZARDS,CardKind.HAZARD);
        addSection(editor,"Warning Source"); addCardSection(editor,sourceCards,"+ Add Source",SOURCES,CardKind.SOURCE);
        addSection(editor,"Warning Impact"); addCardSection(editor,impactCards,"+ Add Impact",IMPACTS,CardKind.IMPACT);

        addSection(editor,"Warning Actions");
        actionChecks.setOpaque(false); actionChecks.setLayout(new BoxLayout(actionChecks,BoxLayout.Y_AXIS));
        for(String text:ACTIONS){
            JCheckBox cb=new JCheckBox(text);
            cb.setOpaque(false); cb.setForeground(Ui.TEXT); cb.setAlignmentX(LEFT_ALIGNMENT);
            cb.setFont(cb.getFont().deriveFont(11f)); cb.setMargin(new Insets(1,2,1,2));
            actionBoxes.add(cb); actionChecks.add(cb);
        }
        editor.add(actionChecks);

        JPanel storm = new JPanel(new GridLayout(0,2,5,3)); storm.setOpaque(false);
        storm.add(new JLabel("Storm observation time (Pacific)")); storm.add(observationTime);
        storm.add(new JLabel("Storm location / landmark")); stormLocation.setFont(stormLocation.getFont().deriveFont(11f)); storm.add(stormLocation);
        storm.add(new JLabel("Movement direction")); movementDirection.setFont(movementDirection.getFont().deriveFont(11f)); storm.add(movementDirection);
        storm.add(new JLabel("Movement speed (mph)")); movementSpeed.setFont(movementSpeed.getFont().deriveFont(11f)); storm.add(movementSpeed);
        addSection(editor,"Storm Details (warnings only)"); editor.add(storm);

        addSection(editor,"Description Preview");
        preview.setEditable(false); preview.setLineWrap(true); preview.setWrapStyleWord(true);
        preview.setFont(preview.getFont().deriveFont(11f));
        JScrollPane previewScroll = new JScrollPane(preview);
        previewScroll.setPreferredSize(new Dimension(300,130));
        previewScroll.setMaximumSize(new Dimension(Integer.MAX_VALUE,130));
        editor.add(previewScroll);
        JPanel buttons=new JPanel(new FlowLayout(FlowLayout.RIGHT)); buttons.setOpaque(false);
        JButton cancel=new JButton("Cancel"), send=new JButton("Send Warning");
        compactButton(cancel); compactButton(send);
        buttons.add(cancel); buttons.add(send); editor.add(buttons);

        JPanel mapPanel=new JPanel(new BorderLayout(4,4)); mapPanel.setOpaque(false);
        mapTitle=new JLabel("Warning polygon map · "+radar.selectedRadarSite());
        mapPanel.add(mapTitle,BorderLayout.NORTH);
        map.setView(33.5,-117.15,7); map.setAttribution("WXDC · Temecula Weather Service independent warning workspace");
        mapPanel.add(map,BorderLayout.CENTER);
        JPanel mapControls=new JPanel(new FlowLayout(FlowLayout.LEFT,8,5)); mapControls.setOpaque(false);
        JLabel mapHelp=new JLabel("Click four corners after selecting Draw 4-Point Polygon.");
        mapHelp.setForeground(Ui.TEXT);
        mapControls.add(mapHelp);
        mapPanel.add(mapControls,BorderLayout.SOUTH);

        editor.setAlignmentX(CENTER_ALIGNMENT);
        editor.setMaximumSize(new Dimension(420,Integer.MAX_VALUE));
        JPanel editorHost = new JPanel(new GridBagLayout());
        editorHost.setBackground(Ui.PANEL);
        GridBagConstraints editorConstraints = new GridBagConstraints();
        editorConstraints.gridx=0; editorConstraints.gridy=0; editorConstraints.weightx=1;
        editorConstraints.fill=GridBagConstraints.HORIZONTAL; editorConstraints.anchor=GridBagConstraints.NORTH;
        editorHost.add(editor,editorConstraints);
        JScrollPane editorScroll = new JScrollPane(editorHost);
        editorScroll.setBorder(null);
        editorScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        editorScroll.getVerticalScrollBar().setUnitIncrement(18);
        editorScroll.getViewport().setBackground(Ui.PANEL);

        JSplitPane split=new JSplitPane(JSplitPane.HORIZONTAL_SPLIT,editorScroll,mapPanel);
        split.setResizeWeight(.40); split.setContinuousLayout(true);
        split.setDividerLocation(360); split.setOneTouchExpandable(true);
        add(split,BorderLayout.CENTER);

        search.getDocument().addDocumentListener(new javax.swing.event.DocumentListener(){
            public void insertUpdate(javax.swing.event.DocumentEvent e){filterEvents();}
            public void removeUpdate(javax.swing.event.DocumentEvent e){filterEvents();}
            public void changedUpdate(javax.swing.event.DocumentEvent e){filterEvents();}
        });
        eventList.addListSelectionListener(e->{if(!e.getValueIsAdjusting()){updateStormVisibility();refreshPreview();}});
        threat.addActionListener(e->refreshPreview());
        start.addChangeListener(e->validateTimes());
        end.addChangeListener(e->validateTimes());
        for(JCheckBox cb:actionBoxes)cb.addActionListener(e->refreshPreview());
        draw.addActionListener(e->beginPolygon());
        undoPoint.addActionListener(e->undoPolygonPoint());
        clearPolygonButton.addActionListener(e->clearPolygon());
        cancel.addActionListener(e->{clearPolygon();clearCards();status.setText("Draft cancelled.");});
        send.addActionListener(e -> sendWarning(send));
        javax.swing.Timer sync=new javax.swing.Timer(1200,e->syncRadar()); sync.start();
        syncRadar(); updateStormVisibility(); refreshPreview();
        undoPoint.setEnabled(false);
        clearPolygonButton.setEnabled(false);
    }

    private void sendWarning(JButton sendButton) {
        if (!validateTimes()) return;
        if (polygon.size() != 4) {
            JOptionPane.showMessageDialog(this, "Draw and complete a four-point polygon first.",
                    "Warning area required", JOptionPane.WARNING_MESSAGE);
            return;
        }
        if (hazards.isEmpty() || sources.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Add at least one hazard and one source before sending.",
                    "Warning details required", JOptionPane.WARNING_MESSAGE);
            return;
        }

        String payload = buildPublisherPayload();
        sendButton.setEnabled(false);
        status.setText("Sending warning to local publisher...");
        Thread worker = new Thread(() -> {
            try {
                String response = WarningPublisherClient.publish(payload);
                SwingUtilities.invokeLater(() -> {
                    sendButton.setEnabled(true);
                    status.setText("Warning accepted by local publisher.");
                    JOptionPane.showMessageDialog(this, response, "Warning published",
                            JOptionPane.INFORMATION_MESSAGE);
                });
            } catch (Exception ex) {
                SwingUtilities.invokeLater(() -> {
                    sendButton.setEnabled(true);
                    status.setText("Publisher error · warning not confirmed.");
                    JOptionPane.showMessageDialog(this,
                            "Could not publish the warning.\n\n" + ex.getMessage()
                            + "\n\nMake sure the Python publisher is running and TWS_LOCAL_API_KEY is set.",
                            "Publisher connection failed", JOptionPane.ERROR_MESSAGE);
                });
            }
        }, "WXDC-warning-publish");
        worker.setDaemon(true);
        worker.start();
    }

    private String buildPublisherPayload() {
        Instant now = Instant.now();
        Instant effective = ((Date) start.getValue()).toInstant();
        Instant expires = ((Date) end.getValue()).toInstant();
        String date = DateTimeFormatter.ofPattern("yyyyMMdd").withZone(ZoneOffset.UTC).format(now);
        String id = "TWS-" + date + "-" + now.getEpochSecond();
        String event = selectedEvent();
        List<String> selectedActions = new ArrayList<>();
        for (JCheckBox cb : actionBoxes) if (cb.isSelected()) selectedActions.add(cb.getText());

        StringBuilder json = new StringBuilder(2048);
        json.append("{");
        json.append("\"id\":").append(jsonString(id)).append(",");
        json.append("\"sender\":\"Temecula Weather Service\",");
        json.append("\"event\":").append(jsonString(event)).append(",");
        json.append("\"status\":\"Actual\",\"messageType\":\"Alert\",");
        json.append("\"sent\":").append(jsonString(now.toString())).append(",");
        json.append("\"effective\":").append(jsonString(effective.toString())).append(",");
        json.append("\"expires\":").append(jsonString(expires.toString())).append(",");
        json.append("\"threat\":").append(jsonString(String.valueOf(threat.getSelectedItem()))).append(",");
        json.append("\"geometry\":{\"type\":\"Polygon\",\"coordinates\":[[");
        List<double[]> ring = geoJsonRing();
        for (int i = 0; i < ring.size(); i++) {
            if (i > 0) json.append(",");
            json.append("[").append(ring.get(i)[0]).append(",").append(ring.get(i)[1]).append("]");
        }
        json.append("]]},");
        json.append("\"hazards\":").append(jsonArray(hazards)).append(",");
        json.append("\"sources\":").append(jsonArray(sources)).append(",");
        json.append("\"impacts\":").append(jsonArray(impacts)).append(",");
        json.append("\"actions\":").append(jsonArray(selectedActions)).append(",");
        json.append("\"headline\":").append(jsonString(event + " issued by Temecula Weather Service")).append(",");
        json.append("\"description\":").append(jsonString(description())).append(",");
        json.append("\"instruction\":").append(jsonString(String.join(" ", selectedActions))).append(",");
        json.append("\"areas\":[]");
        if (!isWatch()) {
            json.append(",\"storm\":{");
            json.append("\"observedAt\":").append(jsonString(((Date) observationTime.getValue()).toInstant().toString())).append(",");
            json.append("\"location\":").append(jsonString(stormLocation.getText().trim())).append(",");
            json.append("\"movementDirection\":").append(jsonString(movementDirection.getText().trim())).append(",");
            json.append("\"movementMph\":").append(movementSpeed.getValue());
            json.append("}");
        }
        json.append(",\"revision\":1}");
        return json.toString();
    }

    private static String jsonArray(List<String> values) {
        StringBuilder out = new StringBuilder("[");
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) out.append(",");
            out.append(jsonString(values.get(i)));
        }
        return out.append("]").toString();
    }

    private static String jsonString(String value) {
        StringBuilder out = new StringBuilder("\"");
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            switch (ch) {
                case '\\' -> out.append("\\\\");
                case '"' -> out.append("\\\"");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (ch < 0x20) out.append(String.format(Locale.ROOT, "\\u%04x", (int) ch));
                    else out.append(ch);
                }
            }
        }
        return out.append("\"").toString();
    }

    private enum CardKind { HAZARD,SOURCE,IMPACT }
    private static JSpinner dateSpinner(Date initial){
        JSpinner s=new JSpinner(new SpinnerDateModel(initial,null,null,Calendar.MINUTE));
        s.setEditor(new JSpinner.DateEditor(s,"yyyy-MM-dd HH:mm z"));
        s.setMaximumSize(new Dimension(Integer.MAX_VALUE,23)); s.setFont(s.getFont().deriveFont(11f)); return s;
    }
    private static JPanel cardPanel(){JPanel p=new JPanel();p.setOpaque(false);p.setLayout(new BoxLayout(p,BoxLayout.Y_AXIS));return p;}
    private static void addSection(JPanel p,String name){JLabel l=new JLabel(name);l.setForeground(Ui.TEXT);l.setFont(l.getFont().deriveFont(Font.BOLD,11f));l.setAlignmentX(LEFT_ALIGNMENT);p.add(Box.createVerticalStrut(6));p.add(l);}
    private static void addControl(JPanel p,JComponent c){c.setMaximumSize(new Dimension(Integer.MAX_VALUE,23));c.setFont(c.getFont().deriveFont(11f));p.add(c);}
    private static void compactButton(JButton button){
        button.setFont(button.getFont().deriveFont(11f));
        button.setMargin(new Insets(3,6,3,6));
        button.setFocusable(false);
    }
    private void addCardSection(JPanel editor,JPanel cards,String label,String[] choices,CardKind kind){
        JButton add=new JButton(label);compactButton(add);add.setAlignmentX(LEFT_ALIGNMENT);
        add.addActionListener(e->showAddDialog(choices,kind));
        editor.add(add);editor.add(cards);
    }
    private void filterEvents(){
        String q=search.getText().trim().toLowerCase(Locale.ROOT);
        String selected=eventList.getSelectedValue();
        eventModel.clear();
        int restore=-1;
        for(String name:EVENTS)if(name.toLowerCase(Locale.ROOT).contains(q)){
            eventModel.addElement(name);
            if(name.equals(selected))restore=eventModel.size()-1;
        }
        if(restore>=0)eventList.setSelectedIndex(restore);
        else if(!eventModel.isEmpty())eventList.setSelectedIndex(0);
        updateStormVisibility();
    }
    private String selectedEvent(){return eventList.getSelectedValue()==null?"Severe Thunderstorm Warning":eventList.getSelectedValue();}
    private boolean isWatch(){return selectedEvent().endsWith("Watch");}
    private void updateStormVisibility(){
        boolean show=!isWatch();
        stormLocation.setEnabled(show);movementDirection.setEnabled(show);movementSpeed.setEnabled(show);observationTime.setEnabled(show);
        refreshPreview();
    }
    private void showAddDialog(String[] choices,CardKind kind){
        JComboBox<String> type=new JComboBox<>(choices);
        JPanel fields=new JPanel(new GridLayout(0,1,4,4));fields.add(new JLabel("What to add?"));fields.add(type);
        JTextField value=new JTextField(18);JLabel prompt=new JLabel();
        Runnable change=()->{String t=(String)type.getSelectedItem();prompt.setText(switch(kind){
            case HAZARD -> t.startsWith("Wind")?"Wind gusts of":t.startsWith("Hail")?"Hail up to":t.equals("Possible tornado")?"Possible tornado": "Custom hazard message";
            case SOURCE -> "Custom message".equalsIgnoreCase(t)?"Enter source message":"Source: "+t;
            case IMPACT -> "Custom message".equalsIgnoreCase(t)?"Enter impact message":"Impact: "+t;
        });};
        type.addActionListener(e->change.run());change.run();
        if(kind==CardKind.HAZARD||"Custom message".equalsIgnoreCase((String)type.getSelectedItem())){fields.add(prompt);fields.add(value);}
        else {fields.add(prompt);fields.add(value);}
        int ok=JOptionPane.showConfirmDialog(this,fields,"Add "+kind.name().toLowerCase(Locale.ROOT),JOptionPane.OK_CANCEL_OPTION,JOptionPane.PLAIN_MESSAGE);
        if(ok!=JOptionPane.OK_OPTION)return;
        String selected=(String)type.getSelectedItem(), entered=value.getText().trim(), rendered;
        if(kind==CardKind.HAZARD){
            if(selected.startsWith("Wind")){if(entered.isBlank())return;rendered="Wind gusts of "+entered+" mph";}
            else if(selected.startsWith("Hail")){if(entered.isBlank())return;rendered="Hail up to "+entered+" inches in diameter";}
            else if(selected.equals("Possible tornado"))rendered="Possible tornado";
            else {if(entered.isBlank())return;rendered=entered;}
            addCard(hazardCards,hazards,rendered);
        }else if(kind==CardKind.SOURCE){
            rendered=selected.equalsIgnoreCase("Custom message")?entered:selected;
            if(rendered.isBlank())return;addCard(sourceCards,sources,rendered);
        }else{
            rendered=selected.equalsIgnoreCase("Custom message")?entered:selected.toLowerCase(Locale.ROOT);
            if(rendered.isBlank())return;addCard(impactCards,impacts,rendered);
        }
        refreshPreview();
    }
    private void addCard(JPanel panel,List<String> values,String value){
        values.add(value);JPanel card=new JPanel(new BorderLayout(8,2));card.setBackground(new Color(38,46,58));card.setBorder(new CompoundBorder(new LineBorder(Ui.BORDER),new EmptyBorder(7,8,7,5)));
        JLabel text=new JLabel(value);text.setForeground(Ui.TEXT);JButton remove=new JButton("🗑");remove.setMargin(new Insets(1,5,1,5));remove.setToolTipText("Delete card");
        remove.addActionListener(e->{values.remove(value);panel.remove(card);panel.revalidate();panel.repaint();refreshPreview();});
        card.add(text,BorderLayout.CENTER);card.add(remove,BorderLayout.EAST);card.setAlignmentX(LEFT_ALIGNMENT);card.setMaximumSize(new Dimension(Integer.MAX_VALUE,42));
        panel.add(card);panel.revalidate();panel.repaint();
    }
    private void clearCards(){hazards.clear();sources.clear();impacts.clear();hazardCards.removeAll();sourceCards.removeAll();impactCards.removeAll();for(JCheckBox b:actionBoxes)b.setSelected(false);refreshPreview();}
    private boolean validateTimes(){
        Instant a=((Date)start.getValue()).toInstant(),b=((Date)end.getValue()).toInstant(),now=Instant.now();
        if(!a.isAfter(now)){status.setText("Start time must be in the future.");return false;}
        if(!b.isAfter(a)){status.setText("End time must be after start time.");return false;}
        status.setText("Times valid · Pacific time");refreshPreview();return true;
    }
    private void syncRadar(){
        RadarSweep sweep=radar.currentRadarSweep();
        if(sweep==null){mapTitle.setText("National Mosaic selected · choose an individual radar site");return;}
        double[] v=radar.map().viewState();map.applyView(v[0],v[1],(int)v[2]);map.setRadar(sweep);
        map.setCaption(sweep.site+" · "+sweep.kind+" · warning workspace");
        mapTitle.setText("Warning polygon map · "+sweep.site+" · "+sweep.kind);
    }
    private void beginPolygon(){
        polygon.clear();
        vertexModel.clear();
        polygonDrawing = true;
        map.setAuthoringPolygon(polygon);
        draw.setEnabled(false);
        undoPoint.setEnabled(false);
        clearPolygonButton.setEnabled(true);
        updatePolygonStatus("Click map point 1 of 4.");
        map.setMapClickListener(this::addPolygonPoint);
    }
    private void addPolygonPoint(double[] ll){
        if(!polygonDrawing || polygon.size()>=4)return;
        if(!polygon.isEmpty() && distanceSquared(polygon.get(polygon.size()-1),ll)<1.0e-10){
            updatePolygonStatus("That point is too close to the previous point. Choose another spot.");
            return;
        }
        if(polygon.size()==3 && wouldSelfIntersect(ll)){
            updatePolygonStatus("That fourth point would cross an existing edge. Choose another point.");
            return;
        }
        polygon.add(ll);
        vertexModel.addElement(String.format(Locale.ROOT,"%d. %.5f, %.5f",polygon.size(),ll[0],ll[1]));
        map.setAuthoringPolygon(polygon);
        undoPoint.setEnabled(!polygon.isEmpty());
        if(polygon.size()==4){
            polygonDrawing=false;
            map.setMapClickListener(null);
            draw.setEnabled(true);
            undoPoint.setEnabled(true);
            updatePolygonStatus("Polygon complete · four edges connected · no crossings.");
        } else {
            updatePolygonStatus("Point "+polygon.size()+" placed · click point "+(polygon.size()+1)+" of 4.");
        }
        refreshPreview();
    }
    private static double distanceSquared(double[] a,double[] b){
        double dx=a[1]-b[1],dy=a[0]-b[0];return dx*dx+dy*dy;
    }
    private boolean wouldSelfIntersect(double[] fourth){
        double[] p1=polygon.get(0),p2=polygon.get(1),p3=polygon.get(2);
        // Candidate edges are p3->p4 and p4->p1. Neither may cross
        // either of the already-created non-adjacent edges.
        return segmentsIntersect(p1,p2,p3,fourth) || segmentsIntersect(p2,p3,fourth,p1);
    }
    private static boolean segmentsIntersect(double[] a,double[] b,double[] c,double[] d){
        double o1=orientation(a,b,c),o2=orientation(a,b,d);
        double o3=orientation(c,d,a),o4=orientation(c,d,b);
        double eps=1.0e-10;
        if(Math.abs(o1)<eps && onSegment(a,b,c))return true;
        if(Math.abs(o2)<eps && onSegment(a,b,d))return true;
        if(Math.abs(o3)<eps && onSegment(c,d,a))return true;
        if(Math.abs(o4)<eps && onSegment(c,d,b))return true;
        return (o1>0)!=(o2>0) && (o3>0)!=(o4>0);
    }
    private static double orientation(double[] a,double[] b,double[] c){
        double ax=a[1],ay=a[0],bx=b[1],by=b[0],cx=c[1],cy=c[0];
        return (bx-ax)*(cy-ay)-(by-ay)*(cx-ax);
    }
    private static boolean onSegment(double[] a,double[] b,double[] p){
        return p[1]>=Math.min(a[1],b[1])-1e-10 && p[1]<=Math.max(a[1],b[1])+1e-10
            && p[0]>=Math.min(a[0],b[0])-1e-10 && p[0]<=Math.max(a[0],b[0])+1e-10;
    }
    private void undoPolygonPoint(){
        if(polygon.isEmpty())return;
        polygon.remove(polygon.size()-1);
        vertexModel.clear();
        for(int i=0;i<polygon.size();i++){
            double[] p=polygon.get(i);
            vertexModel.addElement(String.format(Locale.ROOT,"%d. %.5f, %.5f",i+1,p[0],p[1]));
        }
        polygonDrawing=true;
        draw.setEnabled(false);
        map.setAuthoringPolygon(polygon);
        map.setMapClickListener(this::addPolygonPoint);
        undoPoint.setEnabled(!polygon.isEmpty());
        updatePolygonStatus("Point removed · click map point "+(polygon.size()+1)+" of 4.");
        refreshPreview();
    }
    private void updatePolygonStatus(String message){
        polygonCount.setText(polygon.size()+" / 4 points");
        status.setText(message);
    }
    private void clearPolygon(){
        polygonDrawing=false;
        map.setMapClickListener(null);
        polygon.clear();
        vertexModel.clear();
        map.setAuthoringPolygon(List.of());
        draw.setEnabled(true);
        undoPoint.setEnabled(false);
        clearPolygonButton.setEnabled(false);
        updatePolygonStatus("Polygon cleared · ready to draw.");
        refreshPreview();
    }
    private String joined(List<String> values){if(values.isEmpty())return "";if(values.size()==1)return values.get(0);if(values.size()==2)return values.get(0)+" and "+values.get(1);return String.join(", ",values.subList(0,values.size()-1))+", and "+values.get(values.size()-1);}
    private String description(){
        String e=selectedEvent();StringBuilder b=new StringBuilder();
        b.append(e).append("\nTemecula Weather Service\n").append(DateTimeFormatter.ofPattern("MMMM d, yyyy 'at' h:mm a z").withZone(PACIFIC).format(Instant.now())).append("\n\n");
        b.append("The Temecula Weather Service has issued a\n\n* ").append(e).append(" for...\n  [Affected counties, cities, and areas]\n\n");
        b.append("* Until ").append(DateTimeFormatter.ofPattern("h:mm a z 'on' MMMM d").withZone(PACIFIC).format(((Date)end.getValue()).toInstant())).append(".\n\n");
        if(!isWatch()){
            b.append("* At ").append(DateTimeFormatter.ofPattern("h:mm a z").withZone(PACIFIC).format(((Date)observationTime.getValue()).toInstant()))
             .append(", a storm was located near ").append(stormLocation.getText().isBlank()?"[location]":stormLocation.getText().trim())
             .append(", moving ").append(movementDirection.getText().trim()).append(" at ").append(movementSpeed.getValue()).append(" mph.\n\n");
        }
        if(!hazards.isEmpty())b.append("HAZARD... ").append(joined(hazards)).append(".\n\n");
        if(!sources.isEmpty())b.append("SOURCE... ").append(joined(sources)).append(".\n\n");
        if(!impacts.isEmpty())b.append("IMPACT... Damage to ").append(joined(impacts)).append(" is expected. Flying debris may be dangerous.\n\n");
        b.append("* Locations impacted include...\n  [Cities, towns, neighborhoods, highways, airports, schools, and landmarks]\n\n");
        List<String> selected=new ArrayList<>();for(JCheckBox cb:actionBoxes)if(cb.isSelected())selected.add(cb.getText());
        if(!selected.isEmpty()){b.append("PRECAUTIONARY/PREPAREDNESS ACTIONS...\n\n");for(String a:selected)b.append(a).append("\n\n");}
        b.append("&&\n\n");
        if(!isWatch()){
            b.append("LAT...LON [polygon coordinates]\n");
            b.append("TIME...MOT...LOC [storm time, movement, and location]\n");
            if(hazards.stream().anyMatch(x->x.toLowerCase(Locale.ROOT).contains("hail"))){b.append("HAIL THREAT... [Radar indicated / Observed]\n");b.append("MAX HAIL SIZE... [size]\n");}
            if(hazards.stream().anyMatch(x->x.toLowerCase(Locale.ROOT).contains("wind"))){b.append("WIND THREAT... [Radar indicated / Observed]\n");b.append("MAX WIND GUST... [speed] MPH\n");}
        } else b.append("LAT...LON [polygon coordinates]\n");
        b.append("\n$$");return b.toString();
    }
    private void refreshPreview(){if(preview!=null)preview.setText(description());}
    /** Closed GeoJSON ring, in [longitude, latitude] order. */
    public List<double[]> geoJsonRing(){
        if(polygon.size()!=4)return List.of();List<double[]> ring=new ArrayList<>();
        for(double[] p:polygon)ring.add(new double[]{p[1],p[0]});
        ring.add(new double[]{polygon.get(0)[1],polygon.get(0)[0]});return List.copyOf(ring);
    }
}
