package gui;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JList;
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
        top.add(new JLabel("Your study sets (double-click to open the notes):"), BorderLayout.SOUTH);
        add(top, BorderLayout.NORTH);

        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        add(new JScrollPane(list), BorderLayout.CENTER);

        JButton create = new JButton("New study set");
        JButton notes = new JButton("Open notes");
        JButton quiz = new JButton("Take quiz");
        JButton history = new JButton("History");
        JButton logout = new JButton("Log out");
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT));
        buttons.add(create);
        buttons.add(notes);
        buttons.add(quiz);
        buttons.add(history);
        buttons.add(logout);
        add(buttons, BorderLayout.SOUTH);

        create.addActionListener(e -> frame.showNewStudySet());
        notes.addActionListener(e -> { if (selected() != null) frame.showNotes(selected()); });
        quiz.addActionListener(e -> { if (selected() != null) frame.startQuiz(selected()); });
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

    private StudySet selected() {
        StudySet s = list.getSelectedValue();
        if (s == null) frame.showInfo("Please select a study set first.");
        return s;
    }
}
