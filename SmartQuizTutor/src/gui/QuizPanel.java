package gui;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import javax.swing.BorderFactory;
import javax.swing.ButtonGroup;
import javax.swing.ButtonModel;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import model.MCQQuestion;
import model.Question;
import model.Quiz;
import model.StudySet;

/** One question at a time; the answer widget depends on the question type. */
class QuizPanel extends JPanel {
    private final MainFrame frame;
    private final JLabel progress = MainFrame.title("");
    private final JTextArea questionText = new JTextArea(4, 40);
    private final JPanel answerPanel = new JPanel(new BorderLayout());
    private final JButton prev = new JButton("Previous");
    private final JButton next = new JButton("Next");

    private StudySet set;
    private Quiz original;  // the saved quiz
    private Quiz quiz;      // this try's answer sheet
    private int index;
    private ButtonGroup group;      // MCQ / TF
    private JTextArea shortAnswer;  // SA

    QuizPanel(MainFrame frame) {
        super(new BorderLayout(10, 10));
        this.frame = frame;
        setBorder(BorderFactory.createEmptyBorder(16, 16, 16, 16));
        add(progress, BorderLayout.NORTH);

        questionText.setEditable(false);
        questionText.setLineWrap(true);
        questionText.setWrapStyleWord(true);
        questionText.setFont(questionText.getFont().deriveFont(16f));
        questionText.setOpaque(false);
        JPanel center = new JPanel(new BorderLayout(10, 10));
        center.add(questionText, BorderLayout.NORTH);
        center.add(answerPanel, BorderLayout.CENTER);
        add(center, BorderLayout.CENTER);

        JButton submit = new JButton("Submit quiz");
        JButton quit = new JButton("Quit");
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT));
        buttons.add(prev);
        buttons.add(next);
        buttons.add(submit);
        buttons.add(quit);
        add(buttons, BorderLayout.SOUTH);

        prev.addActionListener(e -> move(-1));
        next.addActionListener(e -> move(1));
        quit.addActionListener(e -> {
            int ok = JOptionPane.showConfirmDialog(this, "Quit this quiz? Your answers will be lost.", "Quit", JOptionPane.YES_NO_OPTION);
            if (ok == JOptionPane.YES_OPTION) frame.showNotes(set);
        });
        submit.addActionListener(e -> {
            saveAnswer();
            String user = frame.getCurrentUser().getUsername();
            frame.runAsync("Marking your answers…", () -> frame.attempts.submit(user, set, quiz),
                    attempt -> frame.showResult(attempt, set, original));
        });
    }

    /** Every start uses a blank copy, so retries never see old answers. */
    void start(StudySet s, Quiz q) {
        set = s;
        original = q;
        quiz = q.copyBlank();
        index = 0;
        showQuestion();
    }

    private void move(int step) {
        saveAnswer();
        index += step;
        showQuestion();
    }

    private void showQuestion() {
        Question q = quiz.get(index);
        progress.setText("Question " + (index + 1) + " of " + quiz.getCount()
                + "   (" + q.getType() + ", " + q.getMaxMarks() + " mark" + (q.getMaxMarks() > 1 ? "s" : "") + ")");
        questionText.setText(q.getText());
        answerPanel.removeAll();
        group = null;
        shortAnswer = null;

        switch (q.getType()) {
            case "MCQ": {
                String[] options = ((MCQQuestion) q).getOptions();
                String[] values = {"A", "B", "C", "D"};
                String[] labels = new String[4];
                for (int i = 0; i < 4; i++) labels[i] = values[i] + ")  " + options[i];
                answerPanel.add(radios(values, labels, q.getStudentAnswer()), BorderLayout.NORTH);
                break;
            }
            case "TF":
                answerPanel.add(radios(new String[] {"TRUE", "FALSE"}, new String[] {"True", "False"},
                        q.getStudentAnswer()), BorderLayout.NORTH);
                break;
            default:
                shortAnswer = new JTextArea(q.getStudentAnswer(), 6, 40);
                shortAnswer.setLineWrap(true);
                shortAnswer.setWrapStyleWord(true);
                answerPanel.add(new JLabel("Your answer (1-3 sentences):"), BorderLayout.NORTH);
                answerPanel.add(new JScrollPane(shortAnswer), BorderLayout.CENTER);
        }
        prev.setEnabled(index > 0);
        next.setEnabled(index < quiz.getCount() - 1);
        answerPanel.revalidate();
        answerPanel.repaint();
    }

    private JPanel radios(String[] values, String[] labels, String current) {
        JPanel p = new JPanel(new GridLayout(values.length, 1, 4, 4));
        group = new ButtonGroup();
        for (int i = 0; i < values.length; i++) {
            JRadioButton b = new JRadioButton(labels[i]);
            b.setActionCommand(values[i]);
            b.setSelected(values[i].equalsIgnoreCase(current));
            group.add(b);
            p.add(b);
        }
        return p;
    }

    private void saveAnswer() {
        Question q = quiz.get(index);
        if (shortAnswer != null) {
            q.setStudentAnswer(shortAnswer.getText());
        } else if (group != null) {
            ButtonModel sel = group.getSelection();
            q.setStudentAnswer(sel == null ? "" : sel.getActionCommand());
        }
    }
}
