package gui;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import exception.QuizAppException;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.ListSelectionModel;
import model.StudySet;

/** Lists the student's study sets plus the samples. */
class HomePanel extends JPanel {
    private final MainFrame frame;
    private final JLabel welcome = MainFrame.title("");
    private final JList<StudySet> list = new JList<>();

    HomePanel(MainFrame frame) {
        super(new BorderLayout(10, 10));
        this.frame = frame;
        setBorder(BorderFactory.createEmptyBorder(16, 16, 16, 16));

        JPanel top = new JPanel(new BorderLayout());
        top.add(welcome, BorderLayout.NORTH);
        top.add(new JLabel("Your study sets (double-click to open the notes and their quizzes):"), BorderLayout.SOUTH);
        add(top, BorderLayout.NORTH);

        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        // focused notes sit indented under the notes made from the same files
        list.setCellRenderer(new javax.swing.DefaultListCellRenderer() {
            @Override
            public java.awt.Component getListCellRendererComponent(JList<?> l, Object value, int index,
                                                                    boolean selected, boolean focus) {
                super.getListCellRendererComponent(l, value, index, selected, focus);
                StudySet s = (StudySet) value;
                StudySet prev = index > 0 ? (StudySet) l.getModel().getElementAt(index - 1) : null;
                if (!s.isSample() && !s.getFocus().isEmpty() && prev != null && !prev.isSample() && frame.sets.sameFiles(prev, s)) {
                    setText("        ↳  focus: " + s.getFocus() + "  —  " + s.getQuizCount() + " quiz"
                            + (s.getQuizCount() == 1 ? "" : "zes") + "  (" + s.getCreatedAt().replace('T', ' ') + ")");
                }
                return this;
            }
        });
        add(new JScrollPane(list), BorderLayout.CENTER);

        JButton create = new JButton("New study set");
        JButton notes = new JButton("Open notes & quizzes");
        JButton delete = new JButton("Delete");
        JButton history = new JButton("History");
        JButton logout = new JButton("Log out");
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT));
        buttons.add(create);
        buttons.add(notes);
        buttons.add(delete);
        buttons.add(history);
        buttons.add(logout);
        add(buttons, BorderLayout.SOUTH);

        create.addActionListener(e -> frame.showNewStudySet());
        notes.addActionListener(e -> { if (selected() != null) frame.showNotes(selected()); });
        delete.addActionListener(e -> deleteSelected());
        history.addActionListener(e -> frame.showHistory());
        logout.addActionListener(e -> frame.logout());
        list.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(java.awt.event.MouseEvent e) {
                if (e.getClickCount() == 2 && list.getSelectedValue() != null) frame.showNotes(list.getSelectedValue());
            }
        });
    }

    void refresh() {
        welcome.setText("Welcome, " + frame.getCurrentUser().getUsername());
        list.setListData(frame.sets.listFor(frame.getCurrentUser().getUsername()));
    }

    /** Asks first, then deletes the set and its quiz history. */
    private void deleteSelected() {
        StudySet s = selected();
        if (s == null) return;
        int answer = JOptionPane.showConfirmDialog(this,
                "Delete \"" + s.getTitle() + "\" with its notes, all its quizzes and their results?\nThis cannot be undone.",
                "Delete study set", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (answer != JOptionPane.YES_OPTION) return;
        try {
            String user = frame.getCurrentUser().getUsername();
            frame.sets.delete(s, user);
            frame.attempts.deleteForSet(s);
        } catch (QuizAppException ex) {
            frame.showError(ex);
        }
        refresh();
    }

    private StudySet selected() {
        StudySet s = list.getSelectedValue();
        if (s == null) frame.showInfo("Please select a study set first.");
        return s;
    }
}
