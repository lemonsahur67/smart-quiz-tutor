package manager;

import exception.DataFileException;
import exception.DuplicateUserException;
import exception.InvalidInputException;
import exception.InvalidLoginException;
import java.io.IOException;
import java.time.LocalDateTime;
import model.Student;
import model.User;
import service.FileManager;
import service.PasswordUtil;

/** Registration and login. Users live in a plain array with a counter and are saved to users.txt. */
public class UserManager {
    private static final String FILE = "users.txt";

    private User[] users = new User[10];
    private int count = 0;

    public void load() throws DataFileException {
        count = 0;
        String[] lines;
        try {
            lines = FileManager.readLines(FileManager.file(FILE));
        } catch (IOException e) {
            throw new DataFileException("Could not read " + FILE + ": " + e.getMessage());
        }
        for (String line : lines) {
            try {
                add(Student.fromLine(line));
            } catch (DataFileException e) {
                System.err.println(e.getMessage()); // skip the bad line, keep the rest
            }
        }
    }

    /** Rules R1-R2: username 3-20 letters/digits/underscore, unique (case-insensitive); password at least 6 characters. */
    public User register(String username, String password)
            throws InvalidInputException, DuplicateUserException, DataFileException {
        String name = username == null ? "" : username.trim().toLowerCase();
        if (!name.matches("[a-z0-9_]{3,20}")) {
            throw new InvalidInputException("Username must be 3-20 letters, digits or underscores.");
        }
        if (password == null || password.length() < 6) {
            throw new InvalidInputException("Password must be at least 6 characters.");
        }
        if (find(name) != null) throw new DuplicateUserException("The username \"" + name + "\" is already taken.");
        String salt = PasswordUtil.newSalt();
        User user = new Student(name, salt, PasswordUtil.hash(password, salt), LocalDateTime.now().withNano(0).toString());
        add(user);
        try {
            save();
        } catch (DataFileException e) {
            count--; // keep memory and file in step
            users[count] = null;
            throw e;
        }
        return user;
    }

    public User login(String username, String password) throws InvalidInputException, InvalidLoginException {
        if (username == null || username.isBlank() || password == null || password.isEmpty()) {
            throw new InvalidInputException("Please enter both username and password.");
        }
        User user = find(username.trim().toLowerCase());
        if (user == null || !user.checkPassword(password)) {
            throw new InvalidLoginException("Wrong username or password.");
        }
        return user;
    }

    public int getCount() { return count; }

    private User find(String username) {
        for (int i = 0; i < count; i++) {
            if (users[i].getUsername().equals(username)) return users[i];
        }
        return null;
    }

    private void add(User user) {
        if (count == users.length) { // array full: copy into one twice as big
            User[] bigger = new User[users.length * 2];
            for (int i = 0; i < count; i++) bigger[i] = users[i];
            users = bigger;
        }
        users[count++] = user;
    }

    private void save() throws DataFileException {
        String[] lines = new String[count];
        for (int i = 0; i < count; i++) lines[i] = users[i].toFileLine();
        try {
            FileManager.writeLines(FileManager.file(FILE), lines, count);
        } catch (IOException e) {
            throw new DataFileException("Could not save " + FILE + ": " + e.getMessage());
        }
    }
}
