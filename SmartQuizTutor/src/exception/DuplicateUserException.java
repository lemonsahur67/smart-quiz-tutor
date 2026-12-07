package exception;

/** Thrown when registering a username that is already taken. */
public class DuplicateUserException extends QuizAppException {
    public DuplicateUserException(String message) {
        super(message);
    }
}
