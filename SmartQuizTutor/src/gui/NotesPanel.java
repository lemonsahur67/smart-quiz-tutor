package gui;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.io.File;
import java.io.IOException;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JEditorPane;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.ListSelectionModel;
import model.Quiz;
import model.StudySet;
import service.FileManager;

/**
 * A study set's AI notes (rendered from simple markdown to HTML) and, beside them, its quizzes:
 * step 2 makes a new quiz with its own question count, difficulty and question-type percentages.
 */
class NotesPanel extends JPanel {
    private final MainFrame frame;
    private final JLabel heading = MainFrame.title("");
    private final JEditorPane notes = new JEditorPane("text/html", "");
    private final JList<Quiz> quizList = new JList<>();
    private StudySet set;

    NotesPanel(MainFrame frame) {
        super(new BorderLayout(10, 10));
        this.frame = frame;
        setBorder(BorderFactory.createEmptyBorder(16, 16, 16, 16));
        add(heading, BorderLayout.NORTH);
        notes.setEditable(false);
        add(new JScrollPane(notes), BorderLayout.CENTER);

        JButton make = new JButton("Make new quiz…");
        JButton start = new JButton("Start quiz");
        JButton results = new JButton("Past results");
        quizList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        quizList.setVisibleRowCount(8);
        JPanel quizButtons = new JPanel(new GridLayout(2, 2, 4, 4));
        quizButtons.add(make);
        quizButtons.add(start);
        quizButtons.add(results);
        JPanel quizPanel = new JPanel(new BorderLayout(6, 6));
        quizPanel.add(new JLabel("<html><b>Quizzes from these notes</b> (double-click to start)<br>"
                + "<font color='gray'>questions, difficulty, % MCQ/TF/SA (date)</font></html>"), BorderLayout.NORTH);
        quizPanel.add(new JScrollPane(quizList), BorderLayout.CENTER);
        quizPanel.add(quizButtons, BorderLayout.SOUTH);
        quizPanel.setPreferredSize(new java.awt.Dimension(400, 0));
        add(quizPanel, BorderLayout.EAST);

        JButton refocus = new JButton("New notes with a focus…");
        JButton export = new JButton("Export notes to .txt");
        JButton home = new JButton("Home");
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT));
        buttons.add(refocus);
        buttons.add(export);
        buttons.add(home);
        add(buttons, BorderLayout.SOUTH);

        make.addActionListener(e -> makeQuiz());
        refocus.addActionListener(e -> notesWithFocus());
        start.addActionListener(e -> { if (selectedQuiz() != null) frame.startQuiz(set, selectedQuiz()); });
        results.addActionListener(e -> frame.showHistory());
        quizList.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(java.awt.event.MouseEvent e) {
                if (e.getClickCount() == 2 && quizList.getSelectedValue() != null) frame.startQuiz(set, quizList.getSelectedValue());
            }
        });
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
        Quiz[] quizzes = s.quizzesNewestFirst();
        quizList.setListData(quizzes);
        if (quizzes.length > 0) quizList.setSelectedIndex(0);
    }

    private Quiz selectedQuiz() {
        Quiz q = quizList.getSelectedValue();
        if (q == null) frame.showInfo("Make a quiz first, or select one from the list.");
        return q;
    }

    /** Step 2: ask for the settings (starting from the newest quiz's), then one AI call writes the quiz. */
    private void makeQuiz() {
        QuizSettingsPanel settings = new QuizSettingsPanel(set.getQuizCount() == 0 ? null : set.quizzesNewestFirst()[0]);
        int ok = JOptionPane.showConfirmDialog(this, settings, "Make a new quiz", JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.PLAIN_MESSAGE);
        if (ok != JOptionPane.OK_OPTION) return;
        StudySet from = set;
        String user = frame.getCurrentUser().getUsername();
        int n = settings.getQuestionCount();
        String d = settings.getDifficulty();
        int[] mix = settings.getMix();
        frame.runAsync("Writing a new quiz from your lecture notes… (this can take up to a minute)",
                () -> frame.sets.generateQuiz(from, user, n, d, mix),
                quiz -> {
                    StudySet target = frame.sets.findById(quiz.getSetId());
                    show(target);
                    quizList.setSelectedValue(quiz, true);
                    if (target != from) {
                        frame.showInfo("Sample notes are shared by everyone, so your quiz was saved in your own copy: \""
                                + target.getTitle() + "\".");
                    }
                });
    }

    /** New notes from the same uploaded files with another focus; these notes and their quizzes are kept. */
    private void notesWithFocus() {
        String focus = JOptionPane.showInputDialog(this,
                "Make new notes from the same files, focusing on (e.g. \"Chapter 3 - Recursion\"):\n"
                        + "These notes and their quizzes are kept.",
                "New notes with a focus", JOptionPane.PLAIN_MESSAGE);
        if (focus == null) return; // cancelled
        if (focus.isBlank()) {
            frame.showInfo("Please type a topic to focus on.");
            return;
        }
        StudySet from = set;
        String user = frame.getCurrentUser().getUsername();
        int before = frame.sets.getCount();
        frame.runAsync("Writing notes focused on \"" + focus.trim() + "\"… (this can take up to a minute)",
                () -> frame.sets.notesWithFocus(from, user, focus),
                made -> {
                    show(made);
                    if (frame.sets.getCount() == before) {
                        frame.showInfo("You already have notes from these files with this focus, so they were opened.");
                    }
                });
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
