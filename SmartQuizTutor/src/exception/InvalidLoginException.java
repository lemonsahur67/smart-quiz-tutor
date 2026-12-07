package exception;

/** Thrown when the username does not exist or the password is wrong. */
public class InvalidLoginException extends QuizAppException {
    public InvalidLoginException(String message) {
        super(message);
    }
}
