package model;

import exception.DataFileException;
import service.FileManager;

/** A student account. users.txt line: username|salt|hash|createdAt */
public class Student extends User {

    public Student(String username, String salt, String passwordHash, String createdAt) {
        super(username, salt, passwordHash, createdAt);
    }

    @Override
    public String getRole() {
        return "STUDENT";
    }

    @Override
    public String toFileLine() {
        return FileManager.join(username, salt, passwordHash, createdAt);
    }

    public static Student fromLine(String line) throws DataFileException {
        String[] f = FileManager.split(line);
        if (f.length != 4) throw new DataFileException("Corrupt line in users.txt: " + line);
        return new Student(f[0], f[1], f[2], f[3]);
    }
}
