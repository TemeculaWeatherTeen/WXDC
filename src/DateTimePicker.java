import javax.swing.*;
import javax.swing.event.ChangeEvent;
import javax.swing.event.ChangeListener;
import java.awt.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import java.util.Locale;

/** A button showing a Pacific date and time. Clicking it opens a calendar with a time page. */
public class DateTimePicker extends JButton {
    private static final ZoneId ZONE = ZoneId.of("America/Los_Angeles");
    private static final DateTimeFormatter SHOWN = DateTimeFormatter.ofPattern("MMM d, yyyy  h:mm a", Locale.US);
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US);

    private Date value;          // null means "Now"
    private boolean offersNow;

    /** A picker that starts on "Now" and can be switched back to it. */
    public static DateTimePicker startingNow() {
        DateTimePicker picker = new DateTimePicker(new Date());
        picker.offersNow = true;
        picker.useNow();
        return picker;
    }

    public DateTimePicker(Date initial) {
        setHorizontalAlignment(SwingConstants.LEFT);
        setMargin(new Insets(1,6,1,6));
        setFocusPainted(false);
        setValue(initial);
        addActionListener(e -> open());
    }

    /** The chosen time, or the current time while set to "Now". */
    public Date getValue() { return value == null ? new Date() : value; }

    public boolean isNow() { return value == null; }

    public void useNow() {
        value = null;
        setText("Now");
        changed();
    }

    public void setValue(Date date) {
        value = date;
        setText(SHOWN.format(date.toInstant().atZone(ZONE)));
        changed();
    }

    private void changed() {
        for (ChangeListener l : listenerList.getListeners(ChangeListener.class)) l.stateChanged(new ChangeEvent(this));
    }

    /** The latest time that can be picked: just under one year from now. */
    private static ZonedDateTime latest() { return ZonedDateTime.now(ZONE).plusYears(1).minusMinutes(1); }

    private void open() {
        ZonedDateTime current = getValue().toInstant().atZone(ZONE);
        LocalDate[] day = { current.toLocalDate() };
        YearMonth[] month = { YearMonth.from(day[0]) };

        JDialog dialog = new JDialog(SwingUtilities.getWindowAncestor(this), "Select date and time",
                Dialog.ModalityType.APPLICATION_MODAL);
        CardLayout cards = new CardLayout();
        JPanel pages = new JPanel(cards);

        // Calendar page
        JPanel calendar = new JPanel(new BorderLayout(0,6));
        JPanel header = new JPanel(new BorderLayout());
        JButton previous = small("<"), next = small(">");
        JLabel title = new JLabel("", SwingConstants.CENTER);
        header.add(previous, BorderLayout.WEST);
        header.add(title, BorderLayout.CENTER);
        header.add(next, BorderLayout.EAST);
        JPanel grid = new JPanel(new GridLayout(7,7,2,2));
        calendar.add(header, BorderLayout.NORTH);
        calendar.add(grid, BorderLayout.CENTER);

        Runnable[] draw = new Runnable[1];
        draw[0] = () -> {
            LocalDate last = latest().toLocalDate();
            title.setText(MONTH.format(month[0]));
            previous.setEnabled(month[0].isAfter(YearMonth.now(ZONE).minusYears(1)));
            next.setEnabled(month[0].isBefore(YearMonth.from(last)));
            grid.removeAll();
            for (String name : new String[]{"Su","Mo","Tu","We","Th","Fr","Sa"}) grid.add(new JLabel(name, SwingConstants.CENTER));
            int blanks = month[0].atDay(1).getDayOfWeek().getValue() % 7;
            for (int cell = 0; cell < 42; cell++) {
                int number = cell - blanks + 1;
                if (number < 1 || number > month[0].lengthOfMonth()) { grid.add(new JLabel()); continue; }
                LocalDate date = month[0].atDay(number);
                JButton button = small(String.valueOf(number));
                button.setEnabled(!date.isAfter(last));
                if (date.equals(day[0])) {
                    button.setBackground(new Color(65,82,101));
                    button.setForeground(Color.WHITE);
                }
                button.addActionListener(e -> { day[0] = date; draw[0].run(); });
                grid.add(button);
            }
            grid.revalidate();
            grid.repaint();
        };
        previous.addActionListener(e -> { month[0] = month[0].minusMonths(1); draw[0].run(); });
        next.addActionListener(e -> { month[0] = month[0].plusMonths(1); draw[0].run(); });
        draw[0].run();

        // Time page
        int hourNow = current.getHour() % 12 == 0 ? 12 : current.getHour() % 12;
        JComboBox<String> hour = new JComboBox<>(), minute = new JComboBox<>(), half = new JComboBox<>(new String[]{"AM","PM"});
        for (int h = 1; h <= 12; h++) hour.addItem(String.valueOf(h));
        for (int m = 0; m < 60; m++) minute.addItem(String.format(Locale.ROOT, "%02d", m));
        hour.setSelectedIndex(hourNow - 1);
        minute.setSelectedIndex(current.getMinute());
        half.setSelectedIndex(current.getHour() < 12 ? 0 : 1);
        JPanel time = new JPanel(new GridBagLayout());
        time.add(hour); time.add(new JLabel(" : ")); time.add(minute);
        time.add(Box.createHorizontalStrut(8)); time.add(half);

        pages.add(calendar, "date");
        pages.add(time, "time");

        JButton mode = small("Time"), cancel = small("Cancel"), ok = small("OK");
        boolean[] onTime = { false };
        mode.addActionListener(e -> {
            onTime[0] = !onTime[0];
            cards.show(pages, onTime[0] ? "time" : "date");
            mode.setText(onTime[0] ? "Date" : "Time");
        });
        cancel.addActionListener(e -> dialog.dispose());
        ok.addActionListener(e -> {
            int h = (hour.getSelectedIndex() + 1) % 12 + (half.getSelectedIndex() == 1 ? 12 : 0);
            ZonedDateTime picked = ZonedDateTime.of(day[0], LocalTime.of(h, minute.getSelectedIndex()), ZONE);
            if (picked.isAfter(latest())) {
                JOptionPane.showMessageDialog(dialog, "Pick a time less than one year from now.");
                return;
            }
            // Leave the value alone if nothing changed, so its seconds are not dropped.
            if (!picked.toLocalDateTime().equals(current.toLocalDateTime().withSecond(0).withNano(0)))
                setValue(Date.from(picked.toInstant()));
            dialog.dispose();
        });
        JPanel bottom = new JPanel(new BorderLayout());
        JPanel confirm = new JPanel(new FlowLayout(FlowLayout.RIGHT,4,0));
        confirm.add(cancel); confirm.add(ok);
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT,4,0));
        left.add(mode);
        if (offersNow) {
            JButton now = small("Now");
            now.addActionListener(e -> { useNow(); dialog.dispose(); });
            left.add(now);
        }
        bottom.add(left, BorderLayout.WEST);
        bottom.add(confirm, BorderLayout.EAST);

        JPanel root = new JPanel(new BorderLayout(0,8));
        root.setBorder(BorderFactory.createEmptyBorder(8,8,8,8));
        root.add(pages, BorderLayout.CENTER);
        root.add(bottom, BorderLayout.SOUTH);
        dialog.setContentPane(root);
        dialog.getRootPane().setDefaultButton(ok);
        dialog.getRootPane().registerKeyboardAction(e -> dialog.dispose(),
                KeyStroke.getKeyStroke("ESCAPE"), JComponent.WHEN_IN_FOCUSED_WINDOW);
        dialog.pack();
        dialog.setResizable(false);
        dialog.setLocationRelativeTo(this);
        dialog.setVisible(true);
    }

    public void addChangeListener(ChangeListener listener) { listenerList.add(ChangeListener.class, listener); }

    private static JButton small(String text) {
        JButton button = new JButton(text);
        button.setMargin(new Insets(2,4,2,4));
        button.setFocusPainted(false);
        return button;
    }
}