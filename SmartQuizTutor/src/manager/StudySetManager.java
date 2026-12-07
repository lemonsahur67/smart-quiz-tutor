package manager;

import exception.AIServiceException;
import exception.DataFileException;
import exception.EmptyNotesException;
import exception.InvalidAIResponseException;
import exception.InvalidInputException;
import exception.NotesTooLongException;
import exception.UnsupportedFileException;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDateTime;
import model.Question;
import model.Quiz;
import model.StudySet;
import service.AIResponseParser;
import service.AIService;
import service.FileManager;

/**
 * Creates study sets with the AI and keeps them in a plain array.
 * Files: studysets.txt, questions.txt, notes/&lt;setId&gt;.txt, sources/&lt;setId&gt;.pdf|.txt
 */
public class StudySetManager {
    public static final int MAX_TEXT_CHARS = 50_000;
    /** 18 MB: Base64 adds a third, keeping the request under ILMU's 25 MB limit. */
    public static final long MAX_PDF_BYTES = 18L * 1024 * 1024;

    private static final String SETS_FILE = "studysets.txt";
    private static final String QUESTIONS_FILE = "questions.txt";

    private final AIService ai;
    private StudySet[] sets = new StudySet[20];
    private int count = 0;

    public StudySetManager(AIService ai) {
        this.ai = ai;
    }

    // ---------- loading ----------

    public void load() throws DataFileException {
        count = 0;
        try {
            for (String line : FileManager.readLines(FileManager.file(SETS_FILE))) {
                try {
                    StudySet s = StudySet.fromLine(line);
                    java.nio.file.Path notes = notesPath(s.getSetId());
                    if (Files.exists(notes)) s.setNotes(FileManager.readText(notes));
                    add(s);
                } catch (DataFileException e) {
                    System.err.println(e.getMessage());
                }
            }
            for (String line : FileManager.readLines(FileManager.file(QUESTIONS_FILE))) {
                String[] f = FileManager.split(line);
                StudySet s = f.length > 2 ? findById(f[0]) : null;
                try {
                    if (s == null) throw new IllegalArgumentException("unknown study set");
                    s.getQuiz().add(Question.create(Integer.parseInt(f[1]), f, 2));
                } catch (IllegalArgumentException | IllegalStateException e) {
                    System.err.println("Skipped corrupt line in " + QUESTIONS_FILE + ": " + line);
                }
            }
        } catch (IOException e) {
            throw new DataFileException("Could not read study sets: " + e.getMessage());
        }
    }

    // ---------- creating ----------

    /** .pdf goes to the AI as-is; .txt is read and sent as text. */
    public StudySet createFromFile(String owner, File file, String focus, int questionCount, String difficulty)
            throws EmptyNotesException, NotesTooLongException, UnsupportedFileException, InvalidInputException,
                   AIServiceException, InvalidAIResponseException, DataFileException {
        if (file == null) throw new EmptyNotesException("Please choose a file or paste your notes.");
        String name = file.getName().toLowerCase();
        if (!name.endsWith(".pdf") && !name.endsWith(".txt")) {
            throw new UnsupportedFileException("Only .pdf and .txt files are supported (you chose \"" + file.getName() + "\").");
        }
        if (!file.isFile()) throw new EmptyNotesException("The file \"" + file.getName() + "\" was not found.");
        byte[] bytes;
        try {
            if (file.length() > MAX_PDF_BYTES) throw new NotesTooLongException("The file is over 18 MB. Upload one chapter at a time.");
            bytes = Files.readAllBytes(file.toPath());
        } catch (IOException e) {
            throw new DataFileException("Could not read \"" + file.getName() + "\": " + e.getMessage());
        }
        String title = file.getName().replaceFirst("\\.[^.]+$", "");
        if (name.endsWith(".txt")) {
            return createFromText(owner, title, new String(bytes, StandardCharsets.UTF_8), focus, questionCount, difficulty);
        }
        if (bytes.length == 0) throw new EmptyNotesException("The PDF file is empty.");
        checkSettings(questionCount, difficulty);
        return build(owner, title, "PDF", ".pdf", bytes, null, bytes, focus, questionCount, difficulty);
    }

    public StudySet createFromText(String owner, String title, String text, String focus, int questionCount, String difficulty)
            throws EmptyNotesException, NotesTooLongException, InvalidInputException,
                   AIServiceException, InvalidAIResponseException, DataFileException {
        if (text == null || text.isBlank()) throw new EmptyNotesException("The notes are empty. Paste some text or choose a file.");
        if (text.length() > MAX_TEXT_CHARS) {
            throw new NotesTooLongException("The notes have " + text.length() + " characters (max " + MAX_TEXT_CHARS
                    + "). Upload one chapter at a time.");
        }
        checkSettings(questionCount, difficulty);
        String t = title != null && !title.isBlank() ? title
                : focus != null && !focus.isBlank() ? focus.trim() : "Pasted notes";
        return build(owner, t, "TEXT", ".txt", text.getBytes(StandardCharsets.UTF_8), text, null, focus, questionCount, difficulty);
    }

    /** "New questions from same notes": a fresh study set from the saved source file. */
    public StudySet regenerate(StudySet old, String owner, int questionCount)
            throws EmptyNotesException, NotesTooLongException, InvalidInputException,
                   AIServiceException, InvalidAIResponseException, DataFileException {
        File source = FileManager.sourcePath(old.getSourceFile()).toFile();
        if (!source.isFile()) throw new DataFileException("The original notes for \"" + old.getTitle() + "\" are missing.");
        String title = old.getTitle().replaceFirst(" \\(new\\)$", "") + " (new)";
        try {
            if (old.getSourceType().equals("PDF")) {
                checkSettings(questionCount, old.getDifficulty());
                byte[] bytes = FileManager.readBytes(source.toPath());
                return build(owner, title, "PDF", ".pdf", bytes, null, bytes, old.getFocus(), questionCount, old.getDifficulty());
            }
            return createFromText(owner, title, FileManager.readText(source.toPath()), old.getFocus(), questionCount, old.getDifficulty());
        } catch (IOException e) {
            throw new DataFileException("Could not read the original notes: " + e.getMessage());
        }
    }

    /**
     * Keeps exactly n questions (fewer only if the AI wrote fewer), following the
     * 50/20/30 MCQ/TF/SA mix first, then filling any gap with the leftovers.
     */
    public static Quiz pick(Quiz all, int n) {
        int[] mix = AIService.questionMix(n);
        String[] types = {"MCQ", "TF", "SA"};
        boolean[] used = new boolean[all.getCount()];
        Quiz out = new Quiz();
        for (int t = 0; t < types.length; t++) {
            int taken = 0;
            for (int i = 0; i < all.getCount() && taken < mix[t]; i++) {
                if (all.get(i).getType().equals(types[t])) {
                    out.add(all.get(i));
                    used[i] = true;
                    taken++;
                }
            }
        }
        for (int i = 0; i < all.getCount() && out.getCount() < n; i++) {
            if (!used[i]) out.add(all.get(i));
        }
        return out;
    }

    private static void checkSettings(int questionCount, String difficulty) throws InvalidInputException {
        if (questionCount != 5 && questionCount != 10 && questionCount != 15) {
            throw new InvalidInputException("Number of questions must be 5, 10 or 15.");
        }
        if (!"EASY".equals(difficulty) && !"MEDIUM".equals(difficulty) && !"HARD".equals(difficulty)) {
            throw new InvalidInputException("Difficulty must be EASY, MEDIUM or HARD.");
        }
    }

    /** Spare questions asked for, because the AI often drops or garbles a line or two. */
    static final int SPARE_QUESTIONS = 2;

    /**
     * Asks the AI (text or pdf), parses the reply and saves the new set.
     * The AI is asked for a couple of spare questions, then exactly questionCount are kept.
     * If it still falls short or is unreadable it gets one retry; the better result is kept.
     */
    private StudySet build(String owner, String title, String type, String ext, byte[] source,
                           String text, byte[] pdf, String focus, int questionCount, String difficulty)
            throws AIServiceException, NotesTooLongException, InvalidAIResponseException, DataFileException {
        String notes = null;
        Quiz quiz = null;
        InvalidAIResponseException lastError = null;
        for (int attempt = 1; attempt <= 2 && (quiz == null || quiz.getCount() < questionCount); attempt++) {
            String reply = ai.generateStudySet(text, pdf, questionCount + SPARE_QUESTIONS, difficulty, focus);
            try {
                String n = AIResponseParser.parseNotes(reply);
                Quiz q = pick(AIResponseParser.parseQuiz(reply), questionCount);
                if (quiz == null || q.getCount() > quiz.getCount()) {
                    notes = n;
                    quiz = q;
                }
            } catch (InvalidAIResponseException e) {
                lastError = e;
            }
        }
        if (quiz == null) throw lastError;
        String id = nextId();
        StudySet s = new StudySet(id, owner, title, type, id + ext, focus == null ? "" : focus.trim(),
                difficulty, LocalDateTime.now().withNano(0).toString());
        s.setNotes(notes);
        s.setQuiz(quiz);
        try {
            FileManager.saveSource(s.getSourceFile(), source);
        } catch (IOException e) {
            throw new DataFileException("Could not save a copy of the notes: " + e.getMessage());
        }
        add(s);
        save(s);
        return s;
    }

    // ---------- queries ----------

    public StudySet findById(String setId) {
        for (int i = 0; i < count; i++) if (sets[i].getSetId().equals(setId)) return sets[i];
        return null;
    }

    /** The user's own sets (newest first) followed by the samples. */
    public StudySet[] listFor(String username) {
        StudySet[] out = new StudySet[count];
        int n = 0;
        for (int i = count - 1; i >= 0; i--) if (!sets[i].isSample() && sets[i].isVisibleTo(username)) out[n++] = sets[i];
        for (int i = 0; i < count; i++) if (sets[i].isSample()) out[n++] = sets[i];
        StudySet[] exact = new StudySet[n];
        for (int i = 0; i < n; i++) exact[i] = out[i];
        return exact;
    }

    public int getCount() { return count; }

    // ---------- storage ----------

    /** Adds a set to the array (growing it when full) without saving. */
    public void add(StudySet s) {
        if (count == sets.length) {
            StudySet[] bigger = new StudySet[sets.length * 2];
            for (int i = 0; i < count; i++) bigger[i] = sets[i];
            sets = bigger;
        }
        sets[count++] = s;
    }

    /** Writes the set's notes file, then rewrites studysets.txt and questions.txt. */
    public void save(StudySet changed) throws DataFileException {
        try {
            FileManager.writeText(notesPath(changed.getSetId()), changed.getNotes());
            String[] setLines = new String[count];
            int questionTotal = 0;
            for (int i = 0; i < count; i++) {
                setLines[i] = sets[i].toFileLine();
                questionTotal += sets[i].getQuiz().getCount();
            }
            String[] qLines = new String[questionTotal];
            int n = 0;
            for (int i = 0; i < count; i++) {
                Quiz q = sets[i].getQuiz();
                for (int j = 0; j < q.getCount(); j++) qLines[n++] = q.get(j).toFileLine(sets[i].getSetId());
            }
            FileManager.writeLines(FileManager.file(SETS_FILE), setLines, count);
            FileManager.writeLines(FileManager.file(QUESTIONS_FILE), qLines, n);
        } catch (IOException e) {
            throw new DataFileException("Could not save study sets: " + e.getMessage());
        }
    }

    private String nextId() {
        int max = 0;
        for (int i = 0; i < count; i++) {
            try {
                max = Math.max(max, Integer.parseInt(sets[i].getSetId().substring(1)));
            } catch (NumberFormatException | IndexOutOfBoundsException ignored) {
                // non-standard id: ignore when numbering
            }
        }
        return String.format("S%04d", max + 1);
    }

    private static java.nio.file.Path notesPath(String setId) {
        return FileManager.file("notes").resolve(setId + ".txt");
    }
}
