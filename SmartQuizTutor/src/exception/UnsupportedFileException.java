package exception;

/** Thrown when the chosen file is not a .pdf or .txt file. */
public class UnsupportedFileException extends QuizAppException {
    public UnsupportedFileException(String message) {
        super(message);
    }
}
