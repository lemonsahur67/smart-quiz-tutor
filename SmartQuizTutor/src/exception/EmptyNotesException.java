package exception;

/** Thrown when no lecture notes were given (no file and no text). */
public class EmptyNotesException extends QuizAppException {
    public EmptyNotesException(String message) {
        super(message);
    }
}
