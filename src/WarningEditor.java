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
    private final JComboBox<String> event = new JComboBox<>(EVENTS);
    private final JComboBox<String> threat = new JComboBox<>(THREATS);
    private final JTextField search = new JTextField();
    private final JSpinner start = dateSpinner(new Date(System.currentTimeMillis()+60_000));
    private final JSpinner end = dateSpinner(new Date(System.currentTimeMillis()+3_600_000));
    private final JPanel hazardCards = cardPanel(), sourceCards = cardPanel(), impactCards = cardPanel();
    private final JPanel actionChecks = new JPanel();
    private final JTextArea preview = new JTextArea(12, 40);
    private final JLabel status = new JLabel("Draw a four-point warning polygon to begin.");
    private final JButton draw = new JButton("Draw Polygon (4 points)");
    private final JTextField stormLocation = new JTextField(20);
    private final JTextField movementDirection = new JTextField("ENE", 6);
    private final JSpinner movementSpeed = new JSpinner(new SpinnerNumberModel(25,0,300,5));
    private final JSpinner observationTime = dateSpinner(new Date());
    private final List<JCheckBox> actionBoxes = new ArrayList<>();
    private final List<String> hazards = new ArrayList<>(), sources = new ArrayList<>(), impacts = new ArrayList<>();
    private JLabel mapTitle;

    public WarningEditor(RadarView radar) {
        super(new BorderLayout(8,8));
        this.radar=radar;
        setBorder(new EmptyBorder(8,8,8,8));
        setBackground(Ui.BG);
        JPanel editor = new JPanel();
        editor.setBackground(Ui.PANEL);
        editor.setBorder(new EmptyBorder(12,12,12,12));
        editor.setLayout(new BoxLayout(editor,BoxLayout.Y_AXIS));

        JLabel heading=new JLabel("Warning Editor");
        heading.setForeground(Ui.TEXT); heading.setFont(heading.getFont().deriveFont(Font.BOLD,19f));
        editor.add(heading); editor.add(Box.createVerticalStrut(10));

        addSection(editor,"Warning Type");
        search.setMaximumSize(new Dimension(Integer.MAX_VALUE,28));
        search.setToolTipText("Search warning types");
        editor.add(search); editor.add(Box.createVerticalStrut(4));
        event.setMaximumSize(new Dimension(Integer.MAX_VALUE,30));
        editor.add(event);
        addSection(editor,"Warning Threat"); addControl(editor,threat);
        addSection(editor,"Warning Start Time (Pacific)"); addControl(editor,start);
        addSection(editor,"Warning End Time (Pacific)"); addControl(editor,end);

        addSection(editor,"Warning Hazard"); addCardSection(editor,hazardCards,"+ Add Hazard",HAZARDS,CardKind.HAZARD);
        addSection(editor,"Warning Source"); addCardSection(editor,sourceCards,"+ Add Source",SOURCES,CardKind.SOURCE);
        addSection(editor,"Warning Impact"); addCardSection(editor,impactCards,"+ Add Impact",IMPACTS,CardKind.IMPACT);

        addSection(editor,"Warning Actions");
        actionChecks.setOpaque(false); actionChecks.setLayout(new BoxLayout(actionChecks,BoxLayout.Y_AXIS));
        for(String text:ACTIONS){ JCheckBox cb=new JCheckBox(text); cb.setOpaque(false); cb.setForeground(Ui.TEXT); cb.setAlignmentX(LEFT_ALIGNMENT); actionBoxes.add(cb); actionChecks.add(cb); }
        editor.add(actionChecks);

        JPanel storm = new JPanel(new GridLayout(0,2,6,4)); storm.setOpaque(false);
        storm.add(new JLabel("Storm observation time (Pacific)")); storm.add(observationTime);
        storm.add(new JLabel("Storm location / landmark")); storm.add(stormLocation);
        storm.add(new JLabel("Movement direction")); storm.add(movementDirection);
        storm.add(new JLabel("Movement speed (mph)")); storm.add(movementSpeed);
        addSection(editor,"Storm Details (warnings only)"); editor.add(storm);

        addSection(editor,"Description Preview");
        preview.setEditable(false); preview.setLineWrap(true); preview.setWrapStyleWord(true);
        editor.add(new JScrollPane(preview));
        JPanel buttons=new JPanel(new FlowLayout(FlowLayout.RIGHT)); buttons.setOpaque(false);
        JButton cancel=new JButton("Cancel"), send=new JButton("Send Warning");
        buttons.add(cancel); buttons.add(send); editor.add(buttons);

        JPanel mapPanel=new JPanel(new BorderLayout(4,4)); mapPanel.setOpaque(false);
        mapTitle=new JLabel("Warning polygon map · "+radar.selectedRadarSite());
        mapPanel.add(mapTitle,BorderLayout.NORTH);
        map.setView(33.5,-117.15,7); map.setAttribution("WXDC · Temecula Weather Service independent warning workspace");
        mapPanel.add(map,BorderLayout.CENTER);
        JPanel mapControls=new JPanel(new FlowLayout(FlowLayout.LEFT)); mapControls.setOpaque(false);
        mapControls.add(draw); JButton clear=new JButton("Clear Polygon"); mapControls.add(clear); mapControls.add(status);
        mapPanel.add(mapControls,BorderLayout.SOUTH);

        JSplitPane split=new JSplitPane(JSplitPane.HORIZONTAL_SPLIT,new JScrollPane(editor),mapPanel);
        split.setResizeWeight(.48); split.setContinuousLayout(true); add(split,BorderLayout.CENTER);

        search.getDocument().addDocumentListener(new javax.swing.event.DocumentListener(){
            public void insertUpdate(javax.swing.event.DocumentEvent e){filterEvents();}
            public void removeUpdate(javax.swing.event.DocumentEvent e){filterEvents();}
            public void changedUpdate(javax.swing.event.DocumentEvent e){filterEvents();}
        });
        event.addActionListener(e->{updateStormVisibility();refreshPreview();});
        threat.addActionListener(e->refreshPreview());
        start.addChangeListener(e->validateTimes());
        end.addChangeListener(e->validateTimes());
        for(JCheckBox cb:actionBoxes)cb.addActionListener(e->refreshPreview());
        draw.addActionListener(e->beginPolygon());
        clear.addActionListener(e->clearPolygon());
        cancel.addActionListener(e->{clearPolygon();clearCards();status.setText("Draft cancelled.");});
        send.addActionListener(e->{
            if(!validateTimes())return;
            if(polygon.size()!=4){JOptionPane.showMessageDialog(this,"Draw a four-point polygon first.");return;}
            JOptionPane.showMessageDialog(this,"The local authenticated publisher is not connected yet. No warning was sent.","Publisher not configured",JOptionPane.INFORMATION_MESSAGE);
        });
        javax.swing.Timer sync=new javax.swing.Timer(1200,e->syncRadar()); sync.start();
        syncRadar(); updateStormVisibility(); refreshPreview();
    }

    private enum CardKind { HAZARD,SOURCE,IMPACT }
    private static JSpinner dateSpinner(Date initial){
        JSpinner s=new JSpinner(new SpinnerDateModel(initial,null,null,Calendar.MINUTE));
        s.setEditor(new JSpinner.DateEditor(s,"yyyy-MM-dd HH:mm z"));
        s.setMaximumSize(new Dimension(Integer.MAX_VALUE,30)); return s;
    }
    private static JPanel cardPanel(){JPanel p=new JPanel();p.setOpaque(false);p.setLayout(new BoxLayout(p,BoxLayout.Y_AXIS));return p;}
    private static void addSection(JPanel p,String name){JLabel l=new JLabel(name);l.setForeground(Ui.TEXT);l.setFont(l.getFont().deriveFont(Font.BOLD,14f));l.setAlignmentX(LEFT_ALIGNMENT);p.add(Box.createVerticalStrut(10));p.add(l);}
    private static void addControl(JPanel p,JComponent c){c.setMaximumSize(new Dimension(Integer.MAX_VALUE,30));p.add(c);}
    private void addCardSection(JPanel editor,JPanel cards,String label,String[] choices,CardKind kind){
        JButton add=new JButton(label);add.setAlignmentX(LEFT_ALIGNMENT);add.addActionListener(e->showAddDialog(choices,kind));
        editor.add(add);editor.add(cards);
    }
    private void filterEvents(){
        String q=search.getText().trim().toLowerCase(Locale.ROOT);String selected=(String)event.getSelectedItem();
        DefaultComboBoxModel<String> model=new DefaultComboBoxModel<>();
        for(String name:EVENTS)if(name.toLowerCase(Locale.ROOT).contains(q))model.addElement(name);
        event.setModel(model);if(selected!=null)event.setSelectedItem(selected);
        updateStormVisibility();
    }
    private boolean isWatch(){String e=(String)event.getSelectedItem();return e!=null&&e.endsWith("Watch");}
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
        polygon.clear();vertexModel.clear();map.setAuthoringPolygon(polygon);draw.setEnabled(false);
        status.setText("Click map point 1 of 4.");
        map.setMapClickListener(ll->{
            if(polygon.size()>=4)return;polygon.add(ll);
            vertexModel.addElement(String.format(Locale.ROOT,"%d. %.5f, %.5f",polygon.size(),ll[0],ll[1]));
            map.setAuthoringPolygon(polygon);
            if(polygon.size()==4){map.setMapClickListener(null);draw.setEnabled(true);status.setText("Polygon closed · four vertices captured.");}
            else status.setText("Click map point "+(polygon.size()+1)+" of 4.");
            refreshPreview();
        });
    }
    private void clearPolygon(){map.setMapClickListener(null);polygon.clear();vertexModel.clear();map.setAuthoringPolygon(List.of());draw.setEnabled(true);status.setText("Polygon cleared.");refreshPreview();}
    private String joined(List<String> values){if(values.isEmpty())return "";if(values.size()==1)return values.get(0);if(values.size()==2)return values.get(0)+" and "+values.get(1);return String.join(", ",values.subList(0,values.size()-1))+", and "+values.get(values.size()-1);}
    private String description(){
        String e=(String)event.getSelectedItem();StringBuilder b=new StringBuilder();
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
