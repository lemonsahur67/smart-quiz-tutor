package gui;

import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import model.User;

/** Login and register on one screen. */
class LoginPanel extends JPanel {
    private final JTextField username = new JTextField(18);
    private final JPasswordField password = new JPasswordField(18);

    LoginPanel(MainFrame frame) {
        super(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(6, 6, 6, 6);
        c.gridx = 0;
        c.gridy = 0;
        c.gridwidth = 2;
        add(MainFrame.title("Smart Quiz & Study Tutor"), c);
        c.gridy++;
        add(new JLabel("Upload your lecture notes, get a summary and a quiz, and learn from your mistakes."), c);

        c.gridwidth = 1;
        c.anchor = GridBagConstraints.EAST;
        c.gridy++;
        add(new JLabel("Username"), c);
        c.gridy++;
        add(new JLabel("Password"), c);
        c.anchor = GridBagConstraints.WEST;
        c.gridx = 1;
        c.gridy -= 1;
        add(username, c);
        c.gridy++;
        add(password, c);

        JButton login = new JButton("Log in");
        JButton register = new JButton("Register");
        JPanel buttons = new JPanel();
        buttons.add(login);
        buttons.add(register);
        c.gridx = 0;
        c.gridy++;
        c.gridwidth = 2;
        c.anchor = GridBagConstraints.CENTER;
        add(buttons, c);

        login.addActionListener(e -> {
            try {
                enter(frame, frame.users.login(username.getText(), new String(password.getPassword())));
            } catch (Exception ex) {
                frame.showError(ex);
            }
        });
        register.addActionListener(e -> {
            try {
                User u = frame.users.register(username.getText(), new String(password.getPassword()));
                frame.showInfo("Account created. Welcome, " + u.getUsername() + "!");
                enter(frame, u);
            } catch (Exception ex) {
                frame.showError(ex);
            }
        });
        password.addActionListener(e -> login.doClick()); // Enter key logs in
    }

    private void enter(MainFrame frame, User user) {
        password.setText("");
        frame.login(user);
    }
}
