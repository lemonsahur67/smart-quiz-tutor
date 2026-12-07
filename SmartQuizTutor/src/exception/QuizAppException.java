package exception;

/** Base class for every custom exception in the app; the GUI catches this type and shows the message. */
public class QuizAppException extends Exception {
    public QuizAppException(String message) {
        super(message);
    }
}
