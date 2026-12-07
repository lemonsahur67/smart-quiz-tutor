package exception;

/** Thrown when user input breaks a format rule (username, password, settings). */
public class InvalidInputException extends QuizAppException {
    public InvalidInputException(String message) {
        super(message);
    }
}
