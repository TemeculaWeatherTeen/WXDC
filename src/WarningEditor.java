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
    private static final String[] THREATS = {"None","Minor","Moderate","Severe","Extreme","Devastating","Catastrophic","Life-threatening"};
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

    private MapPanel source;
    private final MapPanel map = new MapPanel();
    private final List<double[]> polygon = new ArrayList<>();
    private final DefaultListModel<String> vertexModel = new DefaultListModel<>();
    private final DefaultListModel<String> eventModel = new DefaultListModel<>();
    private final JList<String> eventList = new JList<>(eventModel);
    private final JComboBox<String> threat = new JComboBox<>(THREATS);
    private final JTextField search = new JTextField();
    // Short checkbox labels, in the same order as ACTIONS. The full sentence is what gets sent.
    private static final String[] ACTION_LABELS = {
            "Move to an interior room", "Outdoors or driving: take shelter",
            "Don't drive through flooded roads", "Secure loose objects",
            "Watch for Flood Warnings", "Watch for Severe T-Storm Warnings"
    };
    private static final String FULL_TEXT = "wxdc.fullText";

    private final DateTimePicker start = DateTimePicker.startingNow();
    private final DateTimePicker end = new DateTimePicker(new Date(System.currentTimeMillis()+3_600_000));
    private final JPanel hazardCards = cardPanel(), sourceCards = cardPanel(), impactCards = cardPanel();
    private final JPanel actionChecks = new JPanel();
    private final JTextArea preview = new JTextArea(8, 20);
    private final JTextArea status = new JTextArea("Draw a four-point warning polygon to begin.");
    private final JButton draw = new JButton("Draw");
    private final JButton undoPoint = new JButton("Undo");
    private final JButton clearPolygonButton = new JButton("Clear");
    private final JLabel polygonCount = new JLabel("0 / 4 points");
    private boolean polygonDrawing = false;
    private final JTextField stormLocation = new JTextField(12);
    private final JTextField movementDirection = new JTextField("ENE", 6);
    private final JSpinner movementSpeed = new JSpinner(new SpinnerNumberModel(25,0,300,5));
    private final DateTimePicker observationTime = new DateTimePicker(new Date());
    private final List<JCheckBox> actionBoxes = new ArrayList<>();
    private final List<String> hazards = new ArrayList<>(), sources = new ArrayList<>(), impacts = new ArrayList<>();
    private JLabel mapTitle;

    public WarningEditor() {
        super(new BorderLayout(6,6));
        setBorder(new EmptyBorder(5,5,5,5));
        setBackground(Ui.BG);
        JPanel editor = new WidthTrackingPanel();
        editor.setBackground(Ui.PANEL);
        editor.setBorder(new EmptyBorder(6,8,8,8));
        editor.setLayout(new BoxLayout(editor,BoxLayout.Y_AXIS));

        // The polygon maker stays pinned above the scrolling sections.
        JPanel polygonMaker = new JPanel(new BorderLayout(4,4));
        polygonMaker.setBorder(new CompoundBorder(new LineBorder(Ui.BORDER,1,true),new EmptyBorder(6,6,6,6)));
        JPanel polygonHeader = new JPanel(new BorderLayout()); polygonHeader.setOpaque(false);
        JLabel polygonHeading = new JLabel("Warning area");
        polygonHeading.setForeground(Ui.TEXT);
        polygonHeading.setFont(polygonHeading.getFont().deriveFont(Font.BOLD,12f));
        polygonCount.setForeground(Ui.TEXT);
        polygonHeader.add(polygonHeading,BorderLayout.WEST);
        polygonHeader.add(polygonCount,BorderLayout.EAST);
        polygonMaker.add(polygonHeader,BorderLayout.NORTH);
        JPanel polygonButtons = new JPanel(new GridLayout(1,3,4,0));
        polygonButtons.setOpaque(false);
        draw.setToolTipText("Click four corners on the map to create the warning area.");
        undoPoint.setToolTipText("Remove the most recently placed polygon point.");
        clearPolygonButton.setToolTipText("Remove all polygon points.");
        compactButton(draw); compactButton(undoPoint); compactButton(clearPolygonButton);
        polygonButtons.add(draw); polygonButtons.add(undoPoint); polygonButtons.add(clearPolygonButton);
        polygonMaker.add(polygonButtons,BorderLayout.CENTER);
        status.setEditable(false); status.setFocusable(false); status.setOpaque(false);
        status.setLineWrap(true); status.setWrapStyleWord(true); status.setRows(2);
        status.setForeground(Ui.TEXT); status.setFont(polygonCount.getFont().deriveFont(11f));
        polygonMaker.add(status,BorderLayout.SOUTH);

        JPanel typeBody = column();
        search.setFont(search.getFont().deriveFont(11f));
        search.setToolTipText("Type to filter warning types");
        addRow(typeBody,search);
        for (String name : EVENTS) eventModel.addElement(name);
        eventList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        eventList.setVisibleRowCount(4);
        eventList.setFixedCellHeight(19);
        eventList.setFont(eventList.getFont().deriveFont(11f));
        eventList.setBackground(Ui.PANEL);
        eventList.setForeground(Ui.TEXT);
        eventList.setSelectionBackground(new Color(65,82,101));
        eventList.setSelectionForeground(Color.WHITE);
        eventList.setSelectedIndex(0);
        JScrollPane eventScroll = new JScrollPane(eventList);
        eventScroll.setBorder(new LineBorder(Ui.BORDER));
        addRow(typeBody,eventScroll);
        JPanel timing = form();
        addField(timing,"Threat",threat);
        addField(timing,"Start (PT)",start);
        addField(timing,"End (PT)",end);
        addRow(typeBody,timing);
        addSection(editor,"Type and timing",typeBody,true);

        JPanel details = column();
        addCardSection(details,hazardCards,"Hazard",HAZARDS,CardKind.HAZARD);
        addCardSection(details,sourceCards,"Source",SOURCES,CardKind.SOURCE);
        addCardSection(details,impactCards,"Impact",IMPACTS,CardKind.IMPACT);
        addSection(editor,"Hazard, source, impact",details,true);

        actionChecks.setOpaque(false); actionChecks.setLayout(new BoxLayout(actionChecks,BoxLayout.Y_AXIS));
        for(int i=0;i<ACTIONS.length;i++){
            JCheckBox cb=new JCheckBox(ACTION_LABELS[i]);
            cb.putClientProperty(FULL_TEXT,ACTIONS[i]);
            cb.setToolTipText("<html><body width='260'>"+ACTIONS[i]+"</body></html>");
            cb.setOpaque(false); cb.setForeground(Ui.TEXT); cb.setAlignmentX(LEFT_ALIGNMENT);
            cb.setFont(cb.getFont().deriveFont(11f)); cb.setMargin(new Insets(0,2,0,2));
            actionBoxes.add(cb); actionChecks.add(cb);
        }
        addSection(editor,"Actions",actionChecks,false);

        JPanel storm = form();
        addField(storm,"Observed",observationTime);
        addField(storm,"Location",stormLocation);
        addField(storm,"Direction",movementDirection);
        addField(storm,"Speed (mph)",movementSpeed);
        addSection(editor,"Storm details (warnings only)",storm,false);

        preview.setEditable(false); preview.setLineWrap(true); preview.setWrapStyleWord(true);
        preview.setFont(preview.getFont().deriveFont(11f));
        addSection(editor,"Description preview",new JScrollPane(preview),false);

        JPanel buttons=new JPanel(new GridLayout(1,2,6,0)); buttons.setOpaque(false);
        JButton cancel=new JButton("Cancel"), send=new JButton("Send Warning");
        compactButton(cancel); compactButton(send);
        buttons.add(cancel); buttons.add(send);

        JScrollPane editorScroll = new JScrollPane(editor);
        editorScroll.setBorder(null);
        editorScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        editorScroll.getVerticalScrollBar().setUnitIncrement(18);
        editorScroll.getViewport().setBackground(Ui.PANEL);

        JPanel sidebar = new JPanel(new BorderLayout(0,4));
        sidebar.add(polygonMaker,BorderLayout.NORTH);
        sidebar.add(editorScroll,BorderLayout.CENTER);
        sidebar.add(buttons,BorderLayout.SOUTH);
        sidebar.setMinimumSize(new Dimension(260,200));

        JPanel mapPanel=new JPanel(new BorderLayout(4,4)); mapPanel.setOpaque(false);
        mapTitle=new JLabel("Warning polygon map");
        mapPanel.add(mapTitle,BorderLayout.NORTH);
        map.setView(33.5,-117.15,7); map.setAttribution("WXDC · Temecula Weather Service independent warning workspace");
        mapPanel.add(map,BorderLayout.CENTER);
        JPanel mapControls=new JPanel(new FlowLayout(FlowLayout.LEFT,8,5)); mapControls.setOpaque(false);
        JLabel mapHelp=new JLabel("Press Draw, then click four corners.");
        mapHelp.setForeground(Ui.TEXT);
        mapControls.add(mapHelp);
        mapPanel.add(mapControls,BorderLayout.SOUTH);

        JSplitPane split=new JSplitPane(JSplitPane.HORIZONTAL_SPLIT,sidebar,mapPanel);
        split.setResizeWeight(0); split.setContinuousLayout(true);
        split.setDividerLocation(320); split.setOneTouchExpandable(true);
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
        observationTime.addChangeListener(e->refreshPreview());
        for(JCheckBox cb:actionBoxes)cb.addActionListener(e->refreshPreview());
        draw.addActionListener(e->beginPolygon());
        undoPoint.addActionListener(e->undoPolygonPoint());
        clearPolygonButton.addActionListener(e->clearPolygon());
        cancel.addActionListener(e->{clearPolygon();clearCards();start.useNow();status.setText("Draft cancelled.");});
        send.addActionListener(e -> sendWarning(send));
        // Keeps new frames and scans coming in without moving the map.
        javax.swing.Timer sync=new javax.swing.Timer(1200,e->{if(source!=null&&isShowing())map.copyImageryFrom(source);}); sync.start();
        updateStormVisibility(); refreshPreview();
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
                                    + "\n\nMake sure the publisher window from Start-Publisher.bat is open.",
                            "Publisher connection failed", JOptionPane.ERROR_MESSAGE);
                });
            }
        }, "WXDC-warning-publish");
        worker.setDaemon(true);
        worker.start();
    }

    private String buildPublisherPayload() {
        Instant now = Instant.now();
        Instant effective = start.isNow() ? now : start.getValue().toInstant();
        Instant expires = ((Date) end.getValue()).toInstant();
        String date = DateTimeFormatter.ofPattern("yyyyMMdd").withZone(ZoneOffset.UTC).format(now);
        String id = "TWS-" + date + "-" + now.getEpochSecond();
        String event = selectedEvent();
        List<String> selectedActions = new ArrayList<>();
        for (JCheckBox cb : actionBoxes) if (cb.isSelected()) selectedActions.add((String) cb.getClientProperty(FULL_TEXT));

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
    private static JPanel cardPanel(){JPanel p=new JPanel();p.setOpaque(false);p.setLayout(new BoxLayout(p,BoxLayout.Y_AXIS));return p;}
    private static JPanel column(){JPanel p=cardPanel();p.setBorder(new EmptyBorder(2,0,4,0));return p;}
    private static JPanel form(){JPanel p=new JPanel(new GridBagLayout());p.setOpaque(false);return p;}
    private static void addRow(JPanel column,JComponent c){
        c.setAlignmentX(LEFT_ALIGNMENT);
        column.add(c);column.add(Box.createVerticalStrut(3));
    }
    private static void addField(JPanel form,String name,JComponent field){
        JLabel label=new JLabel(name);label.setForeground(Ui.TEXT);label.setFont(label.getFont().deriveFont(11f));
        field.setFont(field.getFont().deriveFont(11f));
        GridBagConstraints c=new GridBagConstraints();
        c.gridy=form.getComponentCount()/2;c.insets=new Insets(1,0,1,6);c.anchor=GridBagConstraints.WEST;
        form.add(label,c);
        c.weightx=1;c.fill=GridBagConstraints.HORIZONTAL;c.insets=new Insets(1,0,1,0);
        form.add(field,c);
    }
    /** A header button that shows or hides its section. */
    private static void addSection(JPanel editor,String name,JComponent body,boolean open){
        JToggleButton header=new JToggleButton((open?"\u2212  ":"+  ")+name,open);
        header.setFont(header.getFont().deriveFont(Font.BOLD,11f));
        header.setHorizontalAlignment(SwingConstants.LEFT);
        header.setMargin(new Insets(3,6,3,6));
        header.setFocusPainted(false);
        header.setMaximumSize(new Dimension(Integer.MAX_VALUE,header.getPreferredSize().height));
        header.setAlignmentX(LEFT_ALIGNMENT);
        body.setAlignmentX(LEFT_ALIGNMENT);
        body.setVisible(open);
        header.addActionListener(e->{
            body.setVisible(header.isSelected());
            header.setText((header.isSelected()?"\u2212  ":"+  ")+name);
            editor.revalidate();
        });
        editor.add(header);editor.add(body);editor.add(Box.createVerticalStrut(4));
    }
    private static void compactButton(JButton button){
        button.setFont(button.getFont().deriveFont(11f));
        button.setMargin(new Insets(3,6,3,6));
        button.setFocusable(false);
    }
    private void addCardSection(JPanel column,JPanel cards,String name,String[] choices,CardKind kind){
        JPanel row=new JPanel(new BorderLayout());row.setOpaque(false);
        JLabel label=new JLabel(name);label.setForeground(Ui.TEXT);label.setFont(label.getFont().deriveFont(11f));
        JButton add=new JButton("+ Add");compactButton(add);
        add.setToolTipText("Add "+name.toLowerCase(Locale.ROOT));
        add.addActionListener(e->showAddDialog(choices,kind));
        row.add(label,BorderLayout.WEST);row.add(add,BorderLayout.EAST);
        addRow(column,row);
        addRow(column,cards);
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
        values.add(value);
        JPanel card=new JPanel(new BorderLayout(6,0));
        card.setBorder(new CompoundBorder(new LineBorder(Ui.BORDER),new EmptyBorder(1,6,1,1)));
        // One line per card; long text is cut with "..." and shown in full on hover.
        JLabel text=new JLabel(value);text.setForeground(Ui.TEXT);text.setFont(text.getFont().deriveFont(11f));
        text.setToolTipText(value);text.setMinimumSize(new Dimension(0,0));
        JButton remove=new JButton("\u00d7");compactButton(remove);remove.setToolTipText("Remove");
        remove.addActionListener(e->{values.remove(value);panel.remove(card);panel.revalidate();panel.repaint();refreshPreview();});
        card.add(text,BorderLayout.CENTER);card.add(remove,BorderLayout.EAST);card.setAlignmentX(LEFT_ALIGNMENT);
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE,card.getPreferredSize().height));
        panel.add(card);panel.revalidate();panel.repaint();
    }
    private void clearCards(){hazards.clear();sources.clear();impacts.clear();hazardCards.removeAll();sourceCards.removeAll();impactCards.removeAll();for(JCheckBox b:actionBoxes)b.setSelected(false);refreshPreview();}
    private boolean validateTimes(){
        Instant a=((Date)start.getValue()).toInstant(),b=((Date)end.getValue()).toInstant(),now=Instant.now();
        refreshPreview();
        if(!start.isNow()&&!a.isAfter(now)){status.setText("Start time must be in the future.");return false;}
        if(!b.isAfter(a)){status.setText("End time must be after start time.");return false;}
        status.setText("Times valid · Pacific time");return true;
    }
    /** Picks which tab's map to show. The view moves only when moveView is true, so panning here sticks. */
    public void follow(MapPanel tabMap,String tabName,boolean moveView){
        source=tabMap;
        mapTitle.setText("Warning polygon map · from "+tabName+" tab");
        if(moveView){double[] v=tabMap.viewState();map.applyView(v[0],v[1],(int)v[2]);}
        map.copyImageryFrom(tabMap);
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
        List<String> selected=new ArrayList<>();for(JCheckBox cb:actionBoxes)if(cb.isSelected())selected.add((String)cb.getClientProperty(FULL_TEXT));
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
    private void refreshPreview(){if(preview!=null){preview.setText(description());preview.setCaretPosition(0);}}
    /** Keeps the form exactly as wide as its scroll pane, so nothing is cut off sideways. */
    private static final class WidthTrackingPanel extends JPanel implements Scrollable {
        public Dimension getPreferredScrollableViewportSize(){return getPreferredSize();}
        public int getScrollableUnitIncrement(Rectangle r,int o,int d){return 18;}
        public int getScrollableBlockIncrement(Rectangle r,int o,int d){return r.height;}
        public boolean getScrollableTracksViewportWidth(){return true;}
        public boolean getScrollableTracksViewportHeight(){return false;}
    }
    /** Closed GeoJSON ring, in [longitude, latitude] order. */
    public List<double[]> geoJsonRing(){
        if(polygon.size()!=4)return List.of();List<double[]> ring=new ArrayList<>();
        for(double[] p:polygon)ring.add(new double[]{p[1],p[0]});
        ring.add(new double[]{polygon.get(0)[1],polygon.get(0)[0]});return List.copyOf(ring);
    }
}