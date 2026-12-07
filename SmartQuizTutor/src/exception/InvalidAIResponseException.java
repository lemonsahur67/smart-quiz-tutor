package exception;

/** Thrown when the AI reply is not in the required format. */
public class InvalidAIResponseException extends QuizAppException {
    public InvalidAIResponseException(String message) {
        super(message);
    }
}
