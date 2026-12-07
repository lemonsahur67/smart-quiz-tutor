package gui;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.ListSelectionModel;
import model.Attempt;
import model.Quiz;
import model.StudySet;

/** Past attempts of the logged-in student. */
class HistoryPanel extends JPanel {
    private static final String[] COLUMNS = {"Date", "Study set", "Quiz", "Score", "Status"};

    private final MainFrame frame;
    private final JScrollPane tableHolder = new JScrollPane();
    private JTable table;
    private Attempt[] rows = new Attempt[0];

    HistoryPanel(MainFrame frame) {
        super(new BorderLayout(10, 10));
        this.frame = frame;
        setBorder(BorderFactory.createEmptyBorder(16, 16, 16, 16));
        add(MainFrame.title("History"), BorderLayout.NORTH);
        add(tableHolder, BorderLayout.CENTER);

        JButton open = new JButton("Open result");
        JButton home = new JButton("Home");
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT));
        buttons.add(open);
        buttons.add(home);
        add(buttons, BorderLayout.SOUTH);

        open.addActionListener(e -> {
            int r = table == null ? -1 : table.getSelectedRow();
            if (r < 0) {
                frame.showInfo("Please select an attempt first.");
                return;
            }
            Quiz quiz = frame.sets.findQuiz(rows[r].getQuizId());
            StudySet set = quiz == null ? null : frame.sets.findById(quiz.getSetId());
            if (set == null) frame.showInfo("The quiz for this attempt no longer exists.");
            else frame.showResult(rows[r], set, quiz);
        });
        home.addActionListener(e -> frame.showHome());
    }

    void refresh() {
        rows = frame.attempts.listFor(frame.getCurrentUser().getUsername());
        Object[][] data = new Object[rows.length][];
        for (int i = 0; i < rows.length; i++) {
            Quiz quiz = frame.sets.findQuiz(rows[i].getQuizId());
            StudySet set = quiz == null ? null : frame.sets.findById(quiz.getSetId());
            data[i] = new Object[] {
                rows[i].getDate().replace('T', ' '),
                set == null ? "(missing)" : set.getTitle(),
                quiz == null ? "" : quiz.getCount() + " questions, " + quiz.getDifficulty().toLowerCase(),
                rows[i].getScore() + " / " + rows[i].getTotal(),
                rows[i].getStatus()
            };
        }
        table = new JTable(data, COLUMNS) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        tableHolder.setViewportView(table);
    }
}
