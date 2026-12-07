package exception;

/** Thrown when the AI cannot be reached: no key, no internet, timeout or an HTTP error. */
public class AIServiceException extends QuizAppException {
    public AIServiceException(String message) {
        super(message);
    }
}
