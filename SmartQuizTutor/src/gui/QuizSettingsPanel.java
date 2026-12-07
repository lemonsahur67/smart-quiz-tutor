package gui;

import java.awt.FlowLayout;
import java.awt.GridLayout;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.SpinnerNumberModel;
import model.Quiz;
import service.AIService;

/** Number of questions, difficulty and question-type percentages for one new quiz (shown in a dialog). */
class QuizSettingsPanel extends JPanel {
    private final JComboBox<Integer> count = new JComboBox<>(new Integer[] {5, 10, 15});
    private final JComboBox<String> difficulty = new JComboBox<>(new String[] {"EASY", "MEDIUM", "HARD"});
    private final JSpinner[] mixSpinners = new JSpinner[3];
    private final JLabel mixLabel = new JLabel();

    /** Starts from the given quiz's settings (or the defaults when last is null). */
    QuizSettingsPanel(Quiz last) {
        super(new GridLayout(5, 2, 6, 6));
        int[] mix = last == null ? Quiz.DEFAULT_MIX : last.getMix();
        count.setSelectedItem(last == null ? 10 : last.getCount());
        if (count.getSelectedIndex() < 0) count.setSelectedIndex(1);
        difficulty.setSelectedItem(last == null ? "MEDIUM" : last.getDifficulty());

        JPanel mixPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        String[] names = {"MCQ", "True/False", "Short answer"};
        for (int t = 0; t < 3; t++) {
            mixSpinners[t] = new JSpinner(new SpinnerNumberModel(mix[t], 0, 100, 10));
            mixSpinners[t].addChangeListener(e -> updateMix());
            mixPanel.add(new JLabel(names[t]));
            mixPanel.add(mixSpinners[t]);
        }
        count.addActionListener(e -> updateMix());

        add(new JLabel("Number of questions:"));
        add(count);
        add(new JLabel("Difficulty:"));
        add(difficulty);
        add(new JLabel("Question types in % (must add up to 100):"));
        add(mixPanel);
        add(new JLabel(""));
        add(mixLabel);
        updateMix();
    }

    int getQuestionCount() { return (Integer) count.getSelectedItem(); }

    String getDifficulty() { return (String) difficulty.getSelectedItem(); }

    int[] getMix() {
        int[] mix = new int[3];
        for (int t = 0; t < 3; t++) mix[t] = (Integer) mixSpinners[t].getValue();
        return mix;
    }

    /** Shows how many questions of each type the percentages give, or what is wrong with them. */
    private void updateMix() {
        int[] pct = getMix();
        int total = pct[0] + pct[1] + pct[2];
        if (total != 100) {
            mixLabel.setText("<html><font color='#b00020'>Adds up to " + total + "%, must be 100%.</font></html>");
            return;
        }
        int[] n = AIService.questionMix(getQuestionCount(), pct);
        mixLabel.setText("= " + n[0] + " MCQ, " + n[1] + " True/False, " + n[2] + " Short answer");
    }
}
