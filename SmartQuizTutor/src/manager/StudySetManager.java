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
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import model.Question;
import model.Quiz;
import model.StudySet;
import service.AIResponseParser;
import service.AIService;
import service.FileManager;

/**
 * Step 1 makes a study set's notes with the AI; step 2 makes any number of quizzes from the same lecture files,
 * each with its own question count, difficulty and question-type percentages. Sets live in a plain array.
 * Files: studysets.txt, quizzes.txt, questions.txt, notes/&lt;setId&gt;.txt, sources/&lt;setId&gt;[-n].pdf|.txt
 */
public class StudySetManager {
    public static final int MAX_TEXT_CHARS = 50_000;
    /** 18 MB: Base64 adds a third, keeping the request under ILMU's 25 MB limit. */
    public static final long MAX_PDF_BYTES = 18L * 1024 * 1024;
    public static final int MAX_FILES = 5;
    /** Spare questions asked for, because the AI often drops or garbles a line or two. */
    static final int SPARE_QUESTIONS = 2;
    /** AI calls per quiz at most: the first, then top-ups for whatever is still missing. */
    static final int MAX_CALLS = 6;

    private static final String SETS_FILE = "studysets.txt";
    private static final String QUIZZES_FILE = "quizzes.txt";
    private static final String QUESTIONS_FILE = "questions.txt";
    private static final String[] TYPES = {"MCQ", "TF", "SA"};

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
                    Path notes = notesPath(s.getSetId());
                    if (Files.exists(notes)) s.setNotes(FileManager.readText(notes));
                    add(s);
                } catch (DataFileException e) {
                    System.err.println(e.getMessage());
                }
            }
            for (String line : FileManager.readLines(FileManager.file(QUIZZES_FILE))) {
                try {
                    Quiz q = Quiz.fromLine(line);
                    StudySet s = findById(q.getSetId());
                    if (s == null) throw new DataFileException("Quiz for an unknown study set: " + line);
                    if (s.findQuiz(q.getQuizId()) == null) s.addQuiz(q); // an old-format set line may already hold it
                } catch (DataFileException e) {
                    System.err.println(e.getMessage());
                }
            }
            for (String line : FileManager.readLines(FileManager.file(QUESTIONS_FILE))) {
                String[] f = FileManager.split(line);
                Quiz q = f.length > 2 ? findQuiz(f[0]) : null;
                try {
                    if (q == null) throw new IllegalArgumentException("unknown quiz");
                    q.add(Question.create(Integer.parseInt(f[1]), f, 2));
                } catch (IllegalArgumentException | IllegalStateException e) {
                    System.err.println("Skipped corrupt line in " + QUESTIONS_FILE + ": " + line);
                }
            }
        } catch (IOException e) {
            throw new DataFileException("Could not read study sets: " + e.getMessage());
        }
    }

    // ---------- step 1: notes ----------

    /**
     * Notes from 1..MAX_FILES files: every .pdf goes to the AI as-is, every .txt is read and joined into one text.
     * If the student already has notes from exactly these files and focus, that set is returned (no AI call).
     */
    public StudySet createFromFiles(String owner, File[] files, String focus)
            throws EmptyNotesException, NotesTooLongException, UnsupportedFileException, InvalidInputException,
                   AIServiceException, InvalidAIResponseException, DataFileException {
        if (files == null || files.length == 0) throw new EmptyNotesException("Please choose a file or paste your notes.");
        if (files.length > MAX_FILES) throw new InvalidInputException("You can upload at most " + MAX_FILES + " files at once.");
        long pdfTotal = 0;
        for (File file : files) {
            String name = file.getName().toLowerCase();
            if (!name.endsWith(".pdf") && !name.endsWith(".txt")) {
                throw new UnsupportedFileException("Only .pdf and .txt files are supported (you chose \"" + file.getName() + "\").");
            }
            if (!file.isFile()) throw new EmptyNotesException("The file \"" + file.getName() + "\" was not found.");
            if (name.endsWith(".pdf")) pdfTotal += file.length();
        }
        if (pdfTotal > MAX_PDF_BYTES) {
            throw new NotesTooLongException("The PDF files add up to over 18 MB. Upload fewer or smaller files.");
        }
        byte[][] sources = new byte[files.length][];
        String[] exts = new String[files.length];
        int pdfCount = 0;
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < files.length; i++) {
            try {
                sources[i] = Files.readAllBytes(files[i].toPath());
            } catch (IOException e) {
                throw new DataFileException("Could not read \"" + files[i].getName() + "\": " + e.getMessage());
            }
            if (sources[i].length == 0) throw new EmptyNotesException("The file \"" + files[i].getName() + "\" is empty.");
            exts[i] = files[i].getName().toLowerCase().endsWith(".pdf") ? ".pdf" : ".txt";
            if (exts[i].equals(".pdf")) {
                pdfCount++;
            } else {
                if (files.length > 1) text.append("--- File: ").append(files[i].getName()).append(" ---\n");
                text.append(new String(sources[i], StandardCharsets.UTF_8)).append("\n\n");
            }
        }
        String title = files[0].getName().replaceFirst("\\.[^.]+$", "")
                + (files.length > 1 ? " (+" + (files.length - 1) + " more)" : "");
        if (pdfCount == 0) {
            // only .txt files: same path as pasted text
            return createFromText(owner, title, text.toString().trim(), focus);
        }
        return createNotes(owner, title, sources, exts, text.toString().trim(), focus);
    }

    public StudySet createFromText(String owner, String title, String text, String focus)
            throws EmptyNotesException, NotesTooLongException, InvalidInputException,
                   AIServiceException, InvalidAIResponseException, DataFileException {
        if (text == null || text.isBlank()) throw new EmptyNotesException("The notes are empty. Paste some text or choose a file.");
        String t = title != null && !title.isBlank() ? title
                : focus != null && !focus.isBlank() ? focus.trim() : "Pasted notes";
        return createNotes(owner, t, new byte[][] {text.getBytes(StandardCharsets.UTF_8)}, new String[] {".txt"}, text, focus);
    }

    private StudySet createNotes(String owner, String title, byte[][] sources, String[] exts, String text, String focus)
            throws NotesTooLongException, AIServiceException, InvalidAIResponseException, DataFileException {
        checkTextLength(text);
        String cleanFocus = focus == null ? "" : focus.trim();
        // same files again: open the notes the student already has instead of writing different ones
        StudySet same = findSameSource(owner, sources, cleanFocus);
        if (same != null) return same;

        byte[][] pdfs = pdfsOnly(sources, exts);
        String notes;
        try {
            notes = AIResponseParser.parseNotes(ai.generateNotes(text.isEmpty() ? null : text, pdfs, cleanFocus));
        } catch (InvalidAIResponseException firstTry) { // the AI occasionally breaks the format; one more try
            notes = AIResponseParser.parseNotes(ai.generateNotes(text.isEmpty() ? null : text, pdfs, cleanFocus));
        }
        String id = nextSetId();
        // one file keeps the old name "S0003.pdf"; more become "S0003.pdf,S0003-2.txt,..."
        String[] names = new String[sources.length];
        String sourceFile = "";
        for (int i = 0; i < sources.length; i++) {
            names[i] = id + (i == 0 ? "" : "-" + (i + 1)) + exts[i];
            sourceFile += (i == 0 ? "" : ",") + names[i];
        }
        StudySet s = new StudySet(id, owner, title, pdfs.length > 0 ? "PDF" : "TEXT", sourceFile, cleanFocus, now());
        s.setNotes(notes);
        try {
            for (int i = 0; i < sources.length; i++) FileManager.saveSource(names[i], sources[i]);
        } catch (IOException e) {
            throw new DataFileException("Could not save a copy of the notes: " + e.getMessage());
        }
        add(s);
        save(s);
        return s;
    }

    /**
     * New notes from the files already uploaded for a set, with another focus; the old set stays as it is.
     * If the student already has notes from these files with this focus, those are returned instead.
     */
    public StudySet notesWithFocus(StudySet set, String owner, String focus)
            throws NotesTooLongException, AIServiceException, InvalidAIResponseException, DataFileException {
        String[] names = set.getSourceFile().split(",");
        byte[][] sources = readSources(set, names);
        String[] exts = extsOf(names);
        String title = set.getTitle().replace(" (sample)", "").replace(" (my copy)", "");
        return createNotes(owner, title, sources, exts, joinedText(sources, exts), focus);
    }

    // ---------- step 2: quizzes ----------

    /**
     * A new quiz from the set's original lecture files, with the student's chosen settings.
     * Sample sets are shared by everyone, so a quiz on a sample goes into the student's own copy of it
     * (quiz.getSetId() tells which set it landed in).
     * The AI (above all the PDF model) often writes fewer lines than asked, so after the first call it is asked
     * again for just the missing questions of each type, up to MAX_CALLS calls; then exactly questionCount are kept.
     */
    public Quiz generateQuiz(StudySet set, String username, int questionCount, String difficulty, int[] mix)
            throws InvalidInputException, AIServiceException, NotesTooLongException,
                   InvalidAIResponseException, DataFileException {
        checkSettings(questionCount, difficulty, mix);
        String[] names = set.getSourceFile().split(",");
        byte[][] sources = readSources(set, names);
        String[] exts = extsOf(names);
        String notesText = joinedText(sources, exts);
        checkTextLength(notesText);
        byte[][] pdfs = pdfsOnly(sources, exts);

        int[] want = AIService.questionMix(questionCount, mix);
        Quiz all = new Quiz(questionCount * 3);
        InvalidAIResponseException lastError = null;
        for (int call = 1; call <= MAX_CALLS; call++) {
            int[] ask = new int[3];
            boolean done = true;
            for (int t = 0; t < 3; t++) {
                int missing = Math.max(0, want[t] - countType(all, TYPES[t]));
                if (missing > 0) done = false;
                ask[t] = missing == 0 ? 0 : missing + SPARE_QUESTIONS; // top-ups often repeat earlier questions, so ask for spares again
            }
            if (done) break;
            // Live test 8 Dec: asked again, the PDF model repeats its first questions word for word (any temperature,
            // even when told which to avoid). So top-ups go to the text model with the set's notes summary.
            boolean fromSummary = call > 1 && pdfs.length > 0 && !set.getNotes().isBlank();
            String reply;
            try {
                reply = ai.generateQuiz(fromSummary ? set.getNotes() : notesText.isEmpty() ? null : notesText,
                        fromSummary ? new byte[0][] : pdfs, ask, difficulty, set.getFocus(), questionTexts(all));
            } catch (AIServiceException e) {
                if (all.getCount() == 0) throw e;
                break; // a top-up failed: keep the questions already written
            }
            try {
                Quiz got = AIResponseParser.parseQuiz(reply, call == 1 ? AIResponseParser.MIN_QUESTIONS : 1);
                for (int i = 0; i < got.getCount() && !all.isFull(); i++) {
                    if (!hasQuestion(all, got.get(i).getText())) all.add(got.get(i));
                }
            } catch (InvalidAIResponseException e) {
                lastError = e;
            }
        }
        if (all.getCount() == 0) throw lastError;
        Quiz quiz = pick(all, questionCount, mix);

        StudySet target = set;
        if (set.isSample()) { // reuse the student's copy of this sample if there is one
            StudySet own = findSameSource(username, sources, set.getFocus());
            target = own != null && !own.isSample() ? own : copyOfSample(set, username, sources, exts);
        }
        quiz.setInfo(nextQuizId(), target.getSetId(), difficulty, mix, now());
        target.addQuiz(quiz);
        save(target);
        return quiz;
    }

    /** The saved copies of a set's uploaded files, in upload order. */
    private static byte[][] readSources(StudySet set, String[] names) throws DataFileException {
        byte[][] sources = new byte[names.length][];
        for (int i = 0; i < names.length; i++) {
            Path source = FileManager.sourcePath(names[i]);
            if (!Files.isRegularFile(source)) throw new DataFileException("The original notes for \"" + set.getTitle() + "\" are missing.");
            try {
                sources[i] = FileManager.readBytes(source);
            } catch (IOException e) {
                throw new DataFileException("Could not read the original notes: " + e.getMessage());
            }
        }
        return sources;
    }

    private static String[] extsOf(String[] names) {
        String[] exts = new String[names.length];
        for (int i = 0; i < names.length; i++) exts[i] = names[i].endsWith(".pdf") ? ".pdf" : ".txt";
        return exts;
    }

    /** All .txt sources as one text (PDFs go to the AI as files). */
    private static String joinedText(byte[][] sources, String[] exts) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < sources.length; i++) {
            if (exts[i].equals(".txt")) text.append(new String(sources[i], StandardCharsets.UTF_8)).append("\n\n");
        }
        return text.toString().trim();
    }

    private static int countType(Quiz quiz, String type) {
        int n = 0;
        for (int i = 0; i < quiz.getCount(); i++) if (quiz.get(i).getType().equals(type)) n++;
        return n;
    }

    private static boolean hasQuestion(Quiz quiz, String text) {
        for (int i = 0; i < quiz.getCount(); i++) if (quiz.get(i).getText().equalsIgnoreCase(text.trim())) return true;
        return false;
    }

    /** One question per line, so a top-up call can be told what not to repeat. */
    private static String questionTexts(Quiz quiz) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < quiz.getCount(); i++) sb.append("- ").append(quiz.get(i).getText()).append('\n');
        return sb.toString();
    }

    /** The student's own copy of a sample set: same notes and source files, no quizzes yet. */
    private StudySet copyOfSample(StudySet sample, String username, byte[][] sources, String[] exts) throws DataFileException {
        String id = nextSetId();
        String[] names = new String[sources.length];
        String sourceFile = "";
        for (int i = 0; i < sources.length; i++) {
            names[i] = id + (i == 0 ? "" : "-" + (i + 1)) + exts[i];
            sourceFile += (i == 0 ? "" : ",") + names[i];
        }
        StudySet copy = new StudySet(id, username, sample.getTitle().replace(" (sample)", "") + " (my copy)",
                sample.getSourceType(), sourceFile, sample.getFocus(), now());
        copy.setNotes(sample.getNotes());
        try {
            for (int i = 0; i < sources.length; i++) FileManager.saveSource(names[i], sources[i]);
        } catch (IOException e) {
            throw new DataFileException("Could not save a copy of the notes: " + e.getMessage());
        }
        add(copy);
        return copy;
    }

    /**
     * Keeps exactly n questions (fewer only if the AI wrote fewer), following the
     * chosen MCQ/TF/SA percentages first, then filling any gap with leftovers of the types
     * the student asked for (a type set to 0% is never used).
     */
    public static Quiz pick(Quiz all, int n, int[] pct) {
        int[] mix = AIService.questionMix(n, pct);
        boolean[] used = new boolean[all.getCount()];
        Quiz out = new Quiz();
        for (int t = 0; t < TYPES.length; t++) {
            int taken = 0;
            for (int i = 0; i < all.getCount() && taken < mix[t]; i++) {
                if (all.get(i).getType().equals(TYPES[t])) {
                    out.add(all.get(i));
                    used[i] = true;
                    taken++;
                }
            }
        }
        for (int i = 0; i < all.getCount() && out.getCount() < n; i++) {
            if (!used[i] && pct[typeIndex(all.get(i).getType())] > 0) out.add(all.get(i));
        }
        return out;
    }

    private static int typeIndex(String type) {
        for (int t = 0; t < TYPES.length; t++) if (TYPES[t].equals(type)) return t;
        return 0;
    }

    /** 5/10/15 questions, EASY/MEDIUM/HARD, percentages in whole tens adding up to 100. */
    private static void checkSettings(int questionCount, String difficulty, int[] mix) throws InvalidInputException {
        if (questionCount != 5 && questionCount != 10 && questionCount != 15) {
            throw new InvalidInputException("Number of questions must be 5, 10 or 15.");
        }
        if (!"EASY".equals(difficulty) && !"MEDIUM".equals(difficulty) && !"HARD".equals(difficulty)) {
            throw new InvalidInputException("Difficulty must be EASY, MEDIUM or HARD.");
        }
        if (mix == null || mix.length != 3) throw new InvalidInputException("Please choose the question type percentages.");
        int total = 0;
        for (int p : mix) {
            if (p < 0 || p > 100 || p % 10 != 0) throw new InvalidInputException("Each question type must be 0%, 10%, 20% ... 100%.");
            total += p;
        }
        if (total != 100) {
            throw new InvalidInputException("The question type percentages must add up to 100% (now " + total + "%).");
        }
    }

    private static void checkTextLength(String text) throws NotesTooLongException {
        if (text.length() > MAX_TEXT_CHARS) {
            throw new NotesTooLongException("The notes have " + text.length() + " characters (max " + MAX_TEXT_CHARS
                    + "). Upload one chapter at a time.");
        }
    }

    private static byte[][] pdfsOnly(byte[][] sources, String[] exts) {
        int n = 0;
        for (String ext : exts) if (ext.equals(".pdf")) n++;
        byte[][] pdfs = new byte[n][];
        n = 0;
        for (int i = 0; i < exts.length; i++) if (exts[i].equals(".pdf")) pdfs[n++] = sources[i];
        return pdfs;
    }

    private static String now() {
        return LocalDateTime.now().withNano(0).toString();
    }

    // ---------- same files again ----------

    /**
     * A set this user can see that was made from exactly the same files (in any order) with the same focus.
     * Files are compared byte by byte with the saved copies in data/sources.
     */
    public StudySet findSameSource(String owner, byte[][] sources, String focus) {
        for (int i = count - 1; i >= 0; i--) {
            StudySet s = sets[i];
            if (!s.isVisibleTo(owner) || !s.getFocus().equalsIgnoreCase(focus)) continue;
            String[] names = s.getSourceFile().split(",");
            if (names.length == sources.length && sameFiles(names, sources)) return s;
        }
        return null;
    }

    private static boolean sameFiles(String[] names, byte[][] sources) {
        boolean[] matched = new boolean[names.length];
        for (byte[] source : sources) {
            boolean found = false;
            for (int j = 0; j < names.length && !found; j++) {
                Path saved = FileManager.sourcePath(names[j]);
                try {
                    found = !matched[j] && Files.isRegularFile(saved) && Files.size(saved) == source.length
                            && MessageDigest.isEqual(source, FileManager.readBytes(saved));
                } catch (IOException e) {
                    found = false; // unreadable copy: treat as different
                }
                matched[j] = matched[j] || found;
            }
            if (!found) return false;
        }
        return true;
    }

    // ---------- deleting ----------

    /** Removes the user's own set, its quizzes, notes file and source copies. Samples cannot be deleted. */
    public void delete(StudySet set, String username) throws InvalidInputException, DataFileException {
        if (set.isSample()) throw new InvalidInputException("Sample study sets cannot be deleted.");
        if (!set.getOwner().equals(username)) throw new InvalidInputException("You can only delete your own study sets.");
        int at = -1;
        for (int i = 0; i < count; i++) if (sets[i] == set) at = i;
        if (at < 0) throw new InvalidInputException("This study set was already deleted.");
        for (int i = at; i < count - 1; i++) sets[i] = sets[i + 1];
        sets[--count] = null;
        saveIndex(); // the index first: if removing a file fails below, the set is still gone from the app
        try {
            Files.deleteIfExists(notesPath(set.getSetId()));
            for (String name : set.getSourceFile().split(",")) Files.deleteIfExists(FileManager.sourcePath(name));
        } catch (IOException e) {
            throw new DataFileException("The study set was removed, but some of its files could not be deleted: " + e.getMessage());
        }
    }

    // ---------- queries ----------

    public StudySet findById(String setId) {
        for (int i = 0; i < count; i++) if (sets[i].getSetId().equals(setId)) return sets[i];
        return null;
    }

    public Quiz findQuiz(String quizId) {
        for (int i = 0; i < count; i++) {
            Quiz q = sets[i].findQuiz(quizId);
            if (q != null) return q;
        }
        return null;
    }

    /**
     * The user's own sets, then the samples. Sets made from the same files are kept together (the group sits
     * where its newest set would be): the notes with no focus first, then the focused notes, oldest first.
     */
    public StudySet[] listFor(String username) {
        StudySet[] own = new StudySet[count];
        int n = 0;
        for (int i = count - 1; i >= 0; i--) if (!sets[i].isSample() && sets[i].isVisibleTo(username)) own[n++] = sets[i];
        StudySet[] out = new StudySet[count];
        boolean[] placed = new boolean[n];
        int k = 0;
        for (int i = 0; i < n; i++) {
            if (placed[i]) continue;
            for (int pass = 0; pass < 2; pass++) { // pass 0: no focus, pass 1: focused
                for (int j = n - 1; j >= 0; j--) {
                    if (!placed[j] && own[j].getFocus().isEmpty() == (pass == 0) && sameFiles(own[i], own[j])) {
                        out[k++] = own[j];
                        placed[j] = true;
                    }
                }
            }
        }
        for (int i = 0; i < count; i++) if (sets[i].isSample()) out[k++] = sets[i];
        StudySet[] exact = new StudySet[k];
        for (int i = 0; i < k; i++) exact[i] = out[i];
        return exact;
    }

    /** True if both sets were made from the same uploaded files (in any order). */
    public boolean sameFiles(StudySet a, StudySet b) {
        return a == b || sourceKey(a).equals(sourceKey(b));
    }

    /** SHA-256 of each saved source file, sorted and joined; worked out once per set, then cached on it. */
    private static String sourceKey(StudySet s) {
        if (s.getSourceKey() != null) return s.getSourceKey();
        String[] names = s.getSourceFile().split(",");
        String[] hashes = new String[names.length];
        for (int i = 0; i < names.length; i++) {
            try {
                byte[] digest = MessageDigest.getInstance("SHA-256").digest(FileManager.readBytes(FileManager.sourcePath(names[i])));
                hashes[i] = java.util.Base64.getEncoder().encodeToString(digest);
            } catch (IOException | java.security.NoSuchAlgorithmException e) {
                hashes[i] = "missing:" + s.getSetId() + ":" + i; // unreadable file: the set stands alone
            }
        }
        for (int i = 1; i < hashes.length; i++) { // insertion sort, so the file order does not matter
            String h = hashes[i];
            int j = i - 1;
            for (; j >= 0 && hashes[j].compareTo(h) > 0; j--) hashes[j + 1] = hashes[j];
            hashes[j + 1] = h;
        }
        s.setSourceKey(String.join(",", hashes));
        return s.getSourceKey();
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

    /** Writes the set's notes file, then rewrites studysets.txt, quizzes.txt and questions.txt. */
    public void save(StudySet changed) throws DataFileException {
        try {
            FileManager.writeText(notesPath(changed.getSetId()), changed.getNotes());
        } catch (IOException e) {
            throw new DataFileException("Could not save study sets: " + e.getMessage());
        }
        saveIndex();
    }

    private void saveIndex() throws DataFileException {
        int quizTotal = 0, questionTotal = 0;
        for (int i = 0; i < count; i++) {
            quizTotal += sets[i].getQuizCount();
            for (int j = 0; j < sets[i].getQuizCount(); j++) questionTotal += sets[i].getQuiz(j).getCount();
        }
        String[] setLines = new String[count];
        String[] quizLines = new String[quizTotal];
        String[] qLines = new String[questionTotal];
        int nq = 0, n = 0;
        for (int i = 0; i < count; i++) {
            setLines[i] = sets[i].toFileLine();
            for (int j = 0; j < sets[i].getQuizCount(); j++) {
                Quiz quiz = sets[i].getQuiz(j);
                quizLines[nq++] = quiz.toFileLine();
                for (int k = 0; k < quiz.getCount(); k++) qLines[n++] = quiz.get(k).toFileLine(quiz.getQuizId());
            }
        }
        try {
            FileManager.writeLines(FileManager.file(SETS_FILE), setLines, count);
            FileManager.writeLines(FileManager.file(QUIZZES_FILE), quizLines, nq);
            FileManager.writeLines(FileManager.file(QUESTIONS_FILE), qLines, n);
        } catch (IOException e) {
            throw new DataFileException("Could not save study sets: " + e.getMessage());
        }
    }

    private String nextSetId() {
        int max = 0;
        for (int i = 0; i < count; i++) max = Math.max(max, idNumber(sets[i].getSetId(), 'S'));
        return String.format("S%04d", max + 1);
    }

    /** Quiz ids start with Q; quizzes from the old one-quiz-per-set format keep their set's S id. */
    private String nextQuizId() {
        int max = 0;
        for (int i = 0; i < count; i++) {
            for (int j = 0; j < sets[i].getQuizCount(); j++) max = Math.max(max, idNumber(sets[i].getQuiz(j).getQuizId(), 'Q'));
        }
        return String.format("Q%04d", max + 1);
    }

    private static int idNumber(String id, char prefix) {
        if (id.isEmpty() || id.charAt(0) != prefix) return 0;
        try {
            return Integer.parseInt(id.substring(1));
        } catch (NumberFormatException e) {
            return 0; // non-standard id: ignore when numbering
        }
    }

    private static Path notesPath(String setId) {
        return FileManager.file("notes").resolve(setId + ".txt");
    }
}
