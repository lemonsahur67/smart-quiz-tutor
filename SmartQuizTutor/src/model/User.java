package model;

import service.PasswordUtil;

/** Base class for every account type. Only Student exists for now; an Admin can be added later. */
public abstract class User {
    protected final String username;
    protected final String salt;
    protected final String passwordHash;
    protected final String createdAt;

    protected User(String username, String salt, String passwordHash, String createdAt) {
        this.username = username;
        this.salt = salt;
        this.passwordHash = passwordHash;
        this.createdAt = createdAt;
    }

    public String getUsername() { return username; }
    public String getCreatedAt() { return createdAt; }

    public boolean checkPassword(String password) {
        return PasswordUtil.matches(password, salt, passwordHash);
    }

    /** Each account type names its own role. */
    public abstract String getRole();

    /** One line in users.txt. */
    public abstract String toFileLine();
}
