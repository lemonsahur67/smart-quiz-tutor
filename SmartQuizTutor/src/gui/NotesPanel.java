package gui;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.io.File;
import java.io.IOException;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JEditorPane;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import model.StudySet;
import service.FileManager;

/** Shows the AI summary notes of a study set, rendered from the AI's simple markdown to HTML. */
class NotesPanel extends JPanel {
    private final JLabel heading = MainFrame.title("");
    private final JEditorPane notes = new JEditorPane("text/html", "");
    private StudySet set;

    NotesPanel(MainFrame frame) {
        super(new BorderLayout(10, 10));
        setBorder(BorderFactory.createEmptyBorder(16, 16, 16, 16));
        add(heading, BorderLayout.NORTH);
        notes.setEditable(false);
        add(new JScrollPane(notes), BorderLayout.CENTER);

        JButton start = new JButton("Start quiz");
        JButton fresh = new JButton("New questions from same notes");
        JButton export = new JButton("Export notes to .txt");
        JButton home = new JButton("Home");
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT));
        buttons.add(start);
        buttons.add(fresh);
        buttons.add(export);
        buttons.add(home);
        add(buttons, BorderLayout.SOUTH);

        start.addActionListener(e -> frame.startQuiz(set));
        fresh.addActionListener(e -> frame.generateNewQuestions(set));
        home.addActionListener(e -> frame.showHome());
        export.addActionListener(e -> {
            JFileChooser fc = new JFileChooser();
            fc.setSelectedFile(new File(set.getTitle().replaceAll("[^A-Za-z0-9 _-]", "") + " - notes.txt"));
            if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
            try {
                FileManager.exportNotes(set.getTitle(), set.getNotes(), fc.getSelectedFile());
                frame.showInfo("Notes saved to " + fc.getSelectedFile().getAbsolutePath());
            } catch (IOException ex) {
                frame.showError(ex);
            }
        });
    }

    void show(StudySet s) {
        set = s;
        heading.setText(s.getTitle() + (s.getFocus().isEmpty() ? "" : "  —  focus: " + s.getFocus()));
        notes.setText(toHtml(s.getNotes()));
        notes.setCaretPosition(0);
    }

    /** "## Heading", "- bullet", **bold** and `code` -> HTML. Anything else becomes a paragraph. */
    static String toHtml(String markdown) {
        StringBuilder html = new StringBuilder("<html><body style='font-family:sans-serif; font-size:13pt; margin:8px'>");
        boolean inList = false;
        for (String raw : markdown.split("\n")) {
            String line = raw.trim();
            boolean bullet = line.startsWith("- ") || line.startsWith("* ");
            if (inList && !bullet) { html.append("</ul>"); inList = false; }
            if (line.isEmpty()) continue;
            if (line.startsWith("#")) {
                html.append("<h3>").append(inline(line.replaceFirst("^#+\\s*", ""))).append("</h3>");
            } else if (bullet) {
                if (!inList) { html.append("<ul>"); inList = true; }
                html.append("<li>").append(inline(line.substring(2))).append("</li>");
            } else {
                html.append("<p>").append(inline(line)).append("</p>");
            }
        }
        if (inList) html.append("</ul>");
        return html.append("</body></html>").toString();
    }

    private static String inline(String text) {
        String safe = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
        return safe.replaceAll("\\*\\*(.+?)\\*\\*", "<b>$1</b>").replaceAll("`(.+?)`", "<code>$1</code>");
    }
}
