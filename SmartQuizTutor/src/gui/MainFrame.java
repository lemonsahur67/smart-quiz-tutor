package gui;

import exception.DataFileException;
import exception.QuizAppException;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Font;
import java.io.IOException;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.UIManager;
import manager.AttemptManager;
import manager.StudySetManager;
import manager.UserManager;
import model.Attempt;
import model.StudySet;
import model.User;
import service.AIService;
import service.Config;

/**
 * The window. Holds the backend managers and switches between screens with a CardLayout.
 * Panels call the managers directly (same JVM); slow AI calls run in a SwingWorker via runAsync().
 */
public class MainFrame extends JFrame {
    static final String LOGIN = "login", HOME = "home", NEW = "new", NOTES = "notes",
            QUIZ = "quiz", RESULT = "result", HISTORY = "history";

    final UserManager users;
    final StudySetManager sets;
    final AttemptManager attempts;
    private User currentUser;

    private final CardLayout cards = new CardLayout();
    private final JPanel root = new JPanel(cards);
    private final HomePanel homePanel;
    private final NewStudySetPanel newPanel;
    private final NotesPanel notesPanel;
    private final QuizPanel quizPanel;
    private final ResultPanel resultPanel;
    private final HistoryPanel historyPanel;

    /** A background task that may throw any of our exceptions. */
    interface Task<T> {
        T run() throws Exception;
    }

    public MainFrame(Config config) {
        super("Smart Quiz & Study Tutor");
        AIService ai = new AIService(config);
        users = new UserManager();
        sets = new StudySetManager(ai);
        attempts = new AttemptManager(ai);

        homePanel = new HomePanel(this);
        newPanel = new NewStudySetPanel(this);
        notesPanel = new NotesPanel(this);
        quizPanel = new QuizPanel(this);
        resultPanel = new ResultPanel(this);
        historyPanel = new HistoryPanel(this);
        root.add(new LoginPanel(this), LOGIN);
        root.add(homePanel, HOME);
        root.add(newPanel, NEW);
        root.add(notesPanel, NOTES);
        root.add(quizPanel, QUIZ);
        root.add(resultPanel, RESULT);
        root.add(historyPanel, HISTORY);
        setContentPane(root);

        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setSize(960, 680);
        setLocationRelativeTo(null);
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            } catch (Exception ignored) {
                // default look and feel is fine
            }
            // One readable font everywhere (Windows defaults are small, and text areas default to a typewriter font).
            java.awt.Font base = UIManager.getFont("Label.font").deriveFont(14f);
            String[] keys = {"Button.font", "Label.font", "TextField.font", "PasswordField.font", "TextArea.font",
                "ComboBox.font", "List.font", "Table.font", "TableHeader.font", "RadioButton.font",
                "OptionPane.messageFont", "OptionPane.buttonFont"};
            for (String k : keys) UIManager.put(k, new javax.swing.plaf.FontUIResource(base));
            Config config;
            try {
                config = Config.load(java.nio.file.Paths.get("config.txt"));
            } catch (IOException e) {
                config = new Config();
            }
            MainFrame frame = new MainFrame(config);
            frame.setVisible(true);
            frame.loadData();
        });
    }

    /** Restores all saved data on start-up. */
    void loadData() {
        try {
            users.load();
            sets.load();
            attempts.load();
        } catch (DataFileException e) {
            showError(e);
        }
    }

    // ---------- navigation ----------

    User getCurrentUser() { return currentUser; }

    void login(User user) {
        currentUser = user;
        showHome();
    }

    void logout() {
        currentUser = null;
        cards.show(root, LOGIN);
    }

    void showHome() {
        homePanel.refresh();
        cards.show(root, HOME);
    }

    void showNewStudySet() {
        newPanel.reset();
        cards.show(root, NEW);
    }

    void showNotes(StudySet set) {
        notesPanel.show(set);
        cards.show(root, NOTES);
    }

    void startQuiz(StudySet set) {
        quizPanel.start(set);
        cards.show(root, QUIZ);
    }

    void showResult(Attempt attempt, StudySet set) {
        resultPanel.show(attempt, set);
        cards.show(root, RESULT);
    }

    void showHistory() {
        historyPanel.refresh();
        cards.show(root, HISTORY);
    }

    /** Shared by Notes and Result screens: one AI call, then open the new set's notes. */
    void generateNewQuestions(StudySet set) {
        runAsync("Writing new questions from the same notes…", () ->
                sets.regenerate(set, currentUser.getUsername(), set.getQuiz().getCount()), this::showNotes);
    }

    // ---------- dialogs ----------

    /** The dialog title names the exception class, which makes each custom exception easy to show in the demo. */
    void showError(Throwable e) {
        String title = e instanceof QuizAppException ? e.getClass().getSimpleName() : "Unexpected error";
        String msg = e instanceof QuizAppException ? e.getMessage() : e.toString();
        JOptionPane.showMessageDialog(this, msg, title, JOptionPane.ERROR_MESSAGE);
    }

    void showInfo(String message) {
        JOptionPane.showMessageDialog(this, message, "Smart Quiz", JOptionPane.INFORMATION_MESSAGE);
    }

    /** Runs a slow task off the Swing thread behind a modal "please wait" box. */
    <T> void runAsync(String message, Task<T> task, Consumer<T> onSuccess) {
        JDialog busy = new JDialog(this, "Please wait", true);
        JPanel p = new JPanel(new BorderLayout(10, 10));
        p.setBorder(BorderFactory.createEmptyBorder(16, 20, 16, 20));
        p.add(new JLabel(message), BorderLayout.NORTH);
        JProgressBar bar = new JProgressBar();
        bar.setIndeterminate(true);
        p.add(bar, BorderLayout.CENTER);
        busy.setContentPane(p);
        busy.setDefaultCloseOperation(JDialog.DO_NOTHING_ON_CLOSE);
        busy.pack();
        busy.setLocationRelativeTo(this);

        new SwingWorker<T, Void>() {
            @Override
            protected T doInBackground() throws Exception {
                return task.run();
            }

            @Override
            protected void done() {
                busy.dispose();
                try {
                    onSuccess.accept(get());
                } catch (ExecutionException e) {
                    showError(e.getCause());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }.execute();
        busy.setVisible(true); // modal: blocks here (while still painting) until done() disposes it
    }

    static JLabel title(String text) {
        JLabel l = new JLabel(text);
        l.setFont(l.getFont().deriveFont(Font.BOLD, 20f));
        return l;
    }
}
