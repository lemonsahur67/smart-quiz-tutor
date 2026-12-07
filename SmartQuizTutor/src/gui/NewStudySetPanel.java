package gui;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.io.File;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.filechooser.FileNameExtensionFilter;
import manager.StudySetManager;

/** Upload a PDF/.txt (or paste text) and generate notes + quiz. */
class NewStudySetPanel extends JPanel {
    private final JLabel fileLabel = new JLabel("No file chosen");
    private final JTextArea pasteArea = new JTextArea();
    private final JLabel charCount = new JLabel();
    private final JTextField focus = new JTextField(30);
    private final JComboBox<Integer> count = new JComboBox<>(new Integer[] {5, 10, 15});
    private final JComboBox<String> difficulty = new JComboBox<>(new String[] {"EASY", "MEDIUM", "HARD"});
    private File chosen;

    NewStudySetPanel(MainFrame frame) {
        super(new BorderLayout(10, 10));
        setBorder(BorderFactory.createEmptyBorder(16, 16, 16, 16));
        add(MainFrame.title("New study set"), BorderLayout.NORTH);

        JButton choose = new JButton("Choose PDF or .txt file…");
        JButton clear = new JButton("Clear file");
        JPanel filePanel = new JPanel(new FlowLayout(FlowLayout.LEFT));
        filePanel.add(new JLabel("1. Upload lecture notes (PDF up to 30 pages):"));
        filePanel.add(choose);
        filePanel.add(clear);
        filePanel.add(fileLabel);

        pasteArea.setLineWrap(true);
        pasteArea.setWrapStyleWord(true);
        JPanel pastePanel = new JPanel(new BorderLayout());
        pastePanel.add(new JLabel("…or paste the text of your notes here:"), BorderLayout.NORTH);
        pastePanel.add(new JScrollPane(pasteArea), BorderLayout.CENTER);
        pastePanel.add(charCount, BorderLayout.SOUTH);

        JPanel settings = new JPanel(new GridLayout(3, 2, 6, 6));
        settings.add(new JLabel("2. Focus on (optional, e.g. \"Chapter 3 - Recursion\"):"));
        settings.add(focus);
        settings.add(new JLabel("Number of questions:"));
        settings.add(count);
        settings.add(new JLabel("Difficulty:"));
        settings.add(difficulty);

        JPanel center = new JPanel(new BorderLayout(10, 10));
        center.add(filePanel, BorderLayout.NORTH);
        center.add(pastePanel, BorderLayout.CENTER);
        center.add(settings, BorderLayout.SOUTH);
        add(center, BorderLayout.CENTER);

        JButton generate = new JButton("3. Generate notes and quiz");
        JButton back = new JButton("Back");
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT));
        buttons.add(generate);
        buttons.add(back);
        add(buttons, BorderLayout.SOUTH);

        choose.addActionListener(e -> {
            JFileChooser fc = new JFileChooser();
            fc.setFileFilter(new FileNameExtensionFilter("Lecture notes (*.pdf, *.txt)", "pdf", "txt"));
            if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
                chosen = fc.getSelectedFile();
                fileLabel.setText(chosen.getName());
            }
        });
        clear.addActionListener(e -> { chosen = null; fileLabel.setText("No file chosen"); });
        back.addActionListener(e -> frame.showHome());
        pasteArea.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { updateCount(); }
            public void removeUpdate(DocumentEvent e) { updateCount(); }
            public void changedUpdate(DocumentEvent e) { updateCount(); }
        });

        generate.addActionListener(e -> {
            String owner = frame.getCurrentUser().getUsername();
            File file = chosen;
            String text = pasteArea.getText();
            String f = focus.getText();
            int n = (Integer) count.getSelectedItem();
            String d = (String) difficulty.getSelectedItem();
            frame.runAsync("Reading your notes and writing the quiz… (this can take up to a minute)",
                    () -> file != null
                            ? frame.sets.createFromFile(owner, file, f, n, d)
                            : frame.sets.createFromText(owner, null, text, f, n, d),
                    set -> frame.showNotes(set));
        });
        updateCount();
    }

    void reset() {
        chosen = null;
        fileLabel.setText("No file chosen");
        pasteArea.setText("");
        focus.setText("");
        count.setSelectedIndex(1);
        difficulty.setSelectedIndex(1);
    }

    private void updateCount() {
        charCount.setText(pasteArea.getText().length() + " / " + StudySetManager.MAX_TEXT_CHARS + " characters");
    }
}
