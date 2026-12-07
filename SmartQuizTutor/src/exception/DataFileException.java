package exception;

/** Thrown when a data file cannot be read or written, or contains a corrupt line. */
public class DataFileException extends QuizAppException {
    public DataFileException(String message) {
        super(message);
    }
}
