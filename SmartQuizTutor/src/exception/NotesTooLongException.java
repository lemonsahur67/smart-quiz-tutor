package exception;

/** Thrown when notes are over the size limit (text, PDF size or PDF page count). */
public class NotesTooLongException extends QuizAppException {
    public NotesTooLongException(String message) {
        super(message);
    }
}
