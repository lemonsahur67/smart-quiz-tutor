package gui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import model.Attempt;
import model.Question;
import model.Quiz;
import model.StudySet;

/** Score, per-question feedback and the AI's overall summary. */
class ResultPanel extends JPanel {
    private final MainFrame frame;
    private final JLabel score = MainFrame.title("");
    private final JTextArea review = new JTextArea();
    private final JButton markNow = new JButton("Mark now");
    private Attempt attempt;
    private StudySet set;
    private Quiz original;

    ResultPanel(MainFrame frame) {
        super(new BorderLayout(10, 10));
        this.frame = frame;
        setBorder(BorderFactory.createEmptyBorder(16, 16, 16, 16));

        JLabel disclaimer = new JLabel("AI marking and feedback can contain mistakes. Check with your lecture notes.");
        disclaimer.setForeground(Color.GRAY);
        JPanel top = new JPanel(new BorderLayout());
        top.add(score, BorderLayout.NORTH);
        top.add(disclaimer, BorderLayout.SOUTH);
        add(top, BorderLayout.NORTH);

        review.setEditable(false);
        review.setLineWrap(true);
        review.setWrapStyleWord(true);
        review.setFont(review.getFont().deriveFont(14f));
        add(new JScrollPane(review), BorderLayout.CENTER);

        JButton retry = new JButton("Retry same quiz");
        JButton fresh = new JButton("Back to notes and quizzes");
        JButton home = new JButton("Home");
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT));
        buttons.add(markNow);
        buttons.add(retry);
        buttons.add(fresh);
        buttons.add(home);
        add(buttons, BorderLayout.SOUTH);

        retry.addActionListener(e -> frame.startQuiz(set, original));
        fresh.addActionListener(e -> frame.showNotes(set));
        home.addActionListener(e -> frame.showHome());
        markNow.addActionListener(e -> frame.runAsync("Asking the AI to mark your short answers…", () -> {
            frame.attempts.markPending(attempt, set, original);
            return attempt;
        }, a -> frame.showResult(a, set, original)));
    }

    void show(Attempt a, StudySet s, Quiz saved) {
        attempt = a;
        set = s;
        original = saved;
        score.setText("Score: " + a.getScore() + " / " + a.getTotal()
                + (a.isPending() ? "   (short answers pending AI marking)" : ""));
        markNow.setVisible(a.isPending());

        Quiz quiz = saved.copyBlank();
        a.applyTo(quiz);
        StringBuilder sb = new StringBuilder("SUMMARY\n").append(a.getSummary()).append("\n\n");
        for (int i = 0; i < quiz.getCount(); i++) {
            Question q = quiz.get(i);
            String verdict = !q.isMarked() ? "PENDING"
                    : q.getAwardedMarks() == q.getMaxMarks() ? "CORRECT"
                    : q.getAwardedMarks() == 0 ? "WRONG" : "PARTLY CORRECT";
            sb.append("Q").append(q.getNumber()).append(". ").append(q.getText()).append('\n')
              .append("   ").append(verdict).append("  (")
              .append(q.isMarked() ? String.valueOf(q.getAwardedMarks()) : "?").append('/').append(q.getMaxMarks()).append(")\n")
              .append("   Your answer: ").append(q.describeAnswer(q.getStudentAnswer())).append('\n')
              .append("   Correct answer: ").append(q.correctAnswerText()).append('\n')
              .append("   Feedback: ").append(q.getFeedback()).append("\n\n");
        }
        review.setText(sb.toString());
        review.setCaretPosition(0);
    }
}
