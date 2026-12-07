package gui;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.io.File;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.filechooser.FileNameExtensionFilter;
import manager.StudySetManager;
import service.FileManager;

/** Step 1: upload one or more PDF/.txt files (or paste text) and make the notes. Quizzes are made from the notes screen. */
class NewStudySetPanel extends JPanel {
    private final JList<String> fileList = new JList<>();
    private final JTextArea pasteArea = new JTextArea();
    private final JLabel charCount = new JLabel();
    private final JTextField focus = new JTextField(30);
    private File[] chosen = new File[0];

    NewStudySetPanel(MainFrame frame) {
        super(new BorderLayout(10, 10));
        setBorder(BorderFactory.createEmptyBorder(16, 16, 16, 16));
        add(MainFrame.title("New study set: make notes"), BorderLayout.NORTH);

        JButton choose = new JButton("Add files…");
        JButton remove = new JButton("Remove selected");
        JButton clear = new JButton("Clear all");
        fileList.setVisibleRowCount(StudySetManager.MAX_FILES);
        JPanel fileButtons = new JPanel(new GridLayout(3, 1, 4, 4));
        fileButtons.add(choose);
        fileButtons.add(remove);
        fileButtons.add(clear);
        JPanel fileEast = new JPanel(new BorderLayout());
        fileEast.add(fileButtons, BorderLayout.NORTH);
        JPanel filePanel = new JPanel(new BorderLayout(6, 6));
        filePanel.add(new JLabel("<html>1. Upload lecture notes: PDF or .txt, up to " + StudySetManager.MAX_FILES
                + " files (about 30 PDF pages in total).<br>Tip: hold <b>Ctrl</b> (or <b>Shift</b>) in the file window"
                + " to pick several files at once.</html>"), BorderLayout.NORTH);
        filePanel.add(new JScrollPane(fileList), BorderLayout.CENTER);
        filePanel.add(fileEast, BorderLayout.EAST);

        pasteArea.setLineWrap(true);
        pasteArea.setWrapStyleWord(true);
        JPanel pastePanel = new JPanel(new BorderLayout());
        pastePanel.add(new JLabel("…or paste the text of your notes here:"), BorderLayout.NORTH);
        pastePanel.add(new JScrollPane(pasteArea), BorderLayout.CENTER);
        pastePanel.add(charCount, BorderLayout.SOUTH);

        JPanel settings = new JPanel(new GridLayout(2, 2, 6, 6));
        settings.add(new JLabel("2. Focus on (optional, e.g. \"Chapter 3 - Recursion\"):"));
        settings.add(focus);
        settings.add(new JLabel(""));
        settings.add(new JLabel("You choose the quiz settings after the notes are made."));

        JPanel center = new JPanel(new BorderLayout(10, 10));
        center.add(filePanel, BorderLayout.NORTH);
        center.add(pastePanel, BorderLayout.CENTER);
        center.add(settings, BorderLayout.SOUTH);
        add(center, BorderLayout.CENTER);

        JButton generate = new JButton("3. Make notes");
        JButton back = new JButton("Back");
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT));
        buttons.add(generate);
        buttons.add(back);
        add(buttons, BorderLayout.SOUTH);

        choose.addActionListener(e -> {
            JFileChooser fc = new JFileChooser();
            fc.setMultiSelectionEnabled(true);
            fc.setFileFilter(new FileNameExtensionFilter("Lecture notes (*.pdf, *.txt)", "pdf", "txt"));
            if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
                // add to the files already chosen, so files can come from different folders
                File[] picked = fc.getSelectedFiles();
                File[] all = FileManager.addUnique(chosen, picked);
                int repeated = chosen.length + picked.length - all.length;
                if (all.length > StudySetManager.MAX_FILES) {
                    JOptionPane.showMessageDialog(this, "You can upload at most " + StudySetManager.MAX_FILES
                            + " files. You have " + chosen.length + " already, so you can add "
                            + (StudySetManager.MAX_FILES - chosen.length) + " more.",
                            "Too many files", JOptionPane.WARNING_MESSAGE);
                    return;
                }
                chosen = all;
                showChosen();
                if (repeated > 0) {
                    JOptionPane.showMessageDialog(this, repeated + " file(s) were already in the list and were not added again.",
                            "Already chosen", JOptionPane.INFORMATION_MESSAGE);
                }
            }
        });
        remove.addActionListener(e -> {
            int[] selected = fileList.getSelectedIndices();
            File[] keep = new File[chosen.length - selected.length];
            int n = 0;
            for (int i = 0; i < chosen.length; i++) {
                boolean drop = false;
                for (int s : selected) drop |= s == i;
                if (!drop) keep[n++] = chosen[i];
            }
            chosen = keep;
            showChosen();
        });
        clear.addActionListener(e -> { chosen = new File[0]; showChosen(); });
        back.addActionListener(e -> frame.showHome());
        pasteArea.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { updateCount(); }
            public void removeUpdate(DocumentEvent e) { updateCount(); }
            public void changedUpdate(DocumentEvent e) { updateCount(); }
        });

        generate.addActionListener(e -> {
            String owner = frame.getCurrentUser().getUsername();
            File[] files = chosen;
            String text = pasteArea.getText();
            String f = focus.getText();
            int before = frame.sets.getCount();
            frame.runAsync("Reading your lecture notes and writing the summary… (this can take up to a minute)",
                    () -> files.length > 0
                            ? frame.sets.createFromFiles(owner, files, f)
                            : frame.sets.createFromText(owner, null, text, f),
                    set -> {
                        frame.showNotes(set);
                        if (frame.sets.getCount() == before) {
                            frame.showInfo("You already have notes from these same files, so they were opened instead of"
                                    + " writing new ones.\nUse \"Make new quiz\" to get new questions.");
                        }
                    });
        });
        updateCount();
        showChosen();
    }

    void reset() {
        chosen = new File[0];
        showChosen();
        pasteArea.setText("");
        focus.setText("");
    }

    private void showChosen() {
        String[] rows = new String[chosen.length];
        for (int i = 0; i < chosen.length; i++) {
            rows[i] = (i + 1) + ".  " + chosen[i].getName() + "   (" + chosen[i].getAbsoluteFile().getParent() + ")";
        }
        fileList.setListData(rows.length == 0 ? new String[] {"No files chosen yet."} : rows);
        fileList.setEnabled(rows.length > 0);
    }

    private void updateCount() {
        charCount.setText(pasteArea.getText().length() + " / " + StudySetManager.MAX_TEXT_CHARS + " characters");
    }
}
