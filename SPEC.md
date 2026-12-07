# SPEC — Smart Quiz & Study Tutor

Technical design for [PRD.md](PRD.md). Brand-new code; the old `SmartQuiz/` folder is **not** used.

**Stack:** Java 17+, Swing, `java.net.http.HttpClient`, ILMU API. **No external libraries.**

---

## 1. Hard rules (check before every commit)

- **No `java.util` collections** for storing objects: no `ArrayList`, `List`, `HashMap`, `Set`, `.stream()`, `Arrays.asList`. Use `Type[] items` + `int count`.
  Allowed: `String.split()` (returns an array), `Scanner`, `java.util.Base64`, `java.time`.
  Quick check: search the code for `ArrayList|HashMap|List<|Set<|Map<|stream\(`.
- Every invalid situation throws one of our **custom exceptions** (§5), caught in the GUI and shown in a dialog.
- All data lives in `data/` as `.txt` and is loaded on start.
- AI calls never run on the Swing thread → always `SwingWorker`.

---

## 2. Project layout

```
SmartQuizTutor/
├─ src/
│  ├─ model/      User, Student, Question, MCQQuestion, TrueFalseQuestion,
│  │              ShortAnswerQuestion, Quiz, StudySet, Attempt
│  ├─ manager/    UserManager, StudySetManager, AttemptManager
│  ├─ service/    AIService, AIResponseParser, FileManager, Config, PasswordUtil
│  ├─ exception/  QuizAppException + 10 subclasses
│  ├─ gui/        MainFrame + 7 panels
│  └─ SelfTest.java
├─ data/          (created/filled at runtime; ships with samples)
├─ config.txt     (real key — local only)
├─ config.example.txt
└─ README.md      (how to run)
```

---

## 3. Classes

### 3.1 Users — inheritance #2

| Class | Type | Key members |
|---|---|---|
| `User` | abstract | `username`, `salt`, `passwordHash`, `createdAt`; `boolean checkPassword(String)`; `abstract String getRole()`; `abstract String toFileLine()` |
| `Student` | extends `User` | `getRole()` → `"STUDENT"`; `toFileLine()` |

### 3.2 Questions — main inheritance / polymorphism

```java
abstract class Question {
    protected int number;          // 1-based within quiz
    protected String text;
    protected String studentAnswer = "";
    protected int awardedMarks = -1;   // -1 = not marked yet
    protected String feedback = "";

    abstract String getType();          // "MCQ" | "TF" | "SA"
    abstract int getMaxMarks();         // MCQ 1, TF 1, SA 3
    abstract boolean canAutoMark();     // MCQ/TF true, SA false
    abstract int autoMark();            // Java fallback marking
    abstract String correctAnswerText();// shown on results screen
    String toFileLine(String quizId);    // shared; uses abstract answerFields()
    abstract Question copyBlank();      // for "Retry same quiz"
}
```

| Subclass | Extra fields | `canAutoMark` | `autoMark()` |
|---|---|---|---|
| `MCQQuestion` | `String[] options` (4), `char correct` (A–D) | true | 1 if answer letter == correct, else 0 |
| `TrueFalseQuestion` | `boolean correct` | true | 1 if matches, else 0 |
| `ShortAnswerQuestion` | `String modelAnswer` | **false** | throws `IllegalStateException` (never called) |

GUI also uses polymorphism: `QuizPanel` asks `getType()` to show radio buttons (MCQ / TF) or a text area (SA).

### 3.3 Containers (arrays + counters)

| Class | Storage | Notes |
|---|---|---|
| `Quiz` | `Question[] questions` (size 15), `int count` | `quizId`, `setId`, `difficulty`, `mix` (MCQ/TF/SA %), `createdAt`; `add(Question)`, `get(i)`, `getTotalMarks()`, `isFullyMarked()`, `copyBlank()` keeps the settings |
| `StudySet` | `Quiz[] quizzes` + `quizCount` (grows) | `setId`, `owner` (`*` = sample, visible to all), `title`, `sourceType` (`PDF`/`TEXT`), `sourceFile`, `focus`, `createdAt`, `String notes`; `addQuiz`, `findQuiz`, `quizzesNewestFirst` |
| `Attempt` | `String[] answers`, `int[] marks`, `String[] feedback` (size = quiz count) | `attemptId`, `quizId`, `username`, `date`, `status` (`MARKED`/`PENDING`), `score`, `total`, `summary` |

### 3.4 Managers — every one uses the same array pattern

```java
private StudySet[] sets = new StudySet[20];
private int count = 0;

void add(StudySet s) {
    if (count == sets.length) {                 // grow: copy into a bigger array
        StudySet[] bigger = new StudySet[sets.length * 2];
        for (int i = 0; i < count; i++) bigger[i] = sets[i];
        sets = bigger;
    }
    sets[count++] = s;
}

void remove(int index) {                        // shift left
    for (int i = index; i < count - 1; i++) sets[i] = sets[i + 1];
    sets[--count] = null;
}
```

| Manager | Responsibilities |
|---|---|
| `UserManager` | `register(u, p)`, `login(u, p)`; validation rules R1–R3 |
| `StudySetManager` | Step 1 `createFromFiles(owner, files, focus)` / `createFromText(...)` → notes only; step 2 `generateQuiz(set, user, count, difficulty, mix)` → adds a quiz (on a sample: into the user's own copy, reused for later quizzes); `notesWithFocus(set, user, focus)` → new set from the same saved files with another focus (old set kept); `findById`, `findQuiz`, `listFor(username)` (own + samples), `delete` |
| `AttemptManager` | `submit(quiz)` → AI marking or fallback, `markPending(attemptId)`, `listFor(username)` |

### 3.5 Services

| Class | Responsibility |
|---|---|
| `Config` | Reads `config.txt` (`KEY=VALUE` lines). Missing key → `AIServiceException`. |
| `PasswordUtil` | `newSalt()` (16 bytes `SecureRandom`, Base64), `hash(password, salt)` (SHA-256 → Base64). |
| `FileManager` | Load/save every file in §6. `escape()` / `unescape()` for text fields. Copies source files into `data/sources/`. `exportNotes(StudySet, File)`. |
| `AIService` | Builds request JSON by hand, sends with `HttpClient` (timeout 100 s), extracts `choices[0].message.content`. Methods: `generateNotes(...)`, `generateQuiz(...)` (both send the original lecture files), `markAttempt(...)`. |
| `AIResponseParser` | Turns AI text into `notes + Quiz` and into marks/feedback (§4). Throws `InvalidAIResponseException`. |

---

## 4. AI integration (ILMU)

### 4.1 Config (`config.txt`)

```
API_KEY=sk-...
API_URL=https://api.ilmu.ai/v1/chat/completions
TEXT_MODEL=ilmu-mini-v3.3
VISION_MODEL=ilmu-vision-v1.3
```
`VISION_MODEL` is used only for PDF uploads. **Day 1: confirm which model accepts PDFs.**

### 4.2 Request shape

Text input:
```json
{"model":"<TEXT_MODEL>","temperature":0.3,
 "messages":[{"role":"system","content":"<prompt>"},
             {"role":"user","content":"<notes text>"}]}
```
PDF input (Base64 data URI inside `image_url`):
```json
{"model":"<VISION_MODEL>","temperature":0.3,
 "messages":[{"role":"system","content":"<prompt>"},
             {"role":"user","content":[
               {"type":"text","text":"Lecture notes attached."},
               {"type":"image_url","image_url":{"url":"data:application/pdf;base64,<...>"}}]}]}
```
JSON strings are escaped by one helper (`\` `"` newline, tab, control chars). The response `content` is extracted by a small hand-written scanner — `// shortcut: not a full JSON parser, only reads choices[0].message.content; fine for this API`.

HTTP errors → `AIServiceException` with a friendly message:
`401` bad key · `402` no credit · `413` PDF over 30 pages (→ `NotesTooLongException`) · `429` rate limit / quota · `503` or timeout → "AI took too long, try fewer pages".

### 4.3 Calls 1a / 1b — generate notes, then each quiz

The prompt below was the original single call. It is now two calls on the same uploaded files: **1a** asks only for `===NOTES===` + the bullet notes (New study set); **1b** asks only for `===QUIZ===` + the question lines, with `{N}`, `{DIFFICULTY}` and the mix chosen in the Make new quiz dialog (`AIService.generateNotes` / `generateQuiz`). A type at 0% gets "Do NOT write any … lines".

**System prompt (fill `{N}`, `{MCQ}`, `{TF}`, `{SA}`, `{DIFFICULTY}`, `{FOCUS}`):**
```
You are a university study tutor. Using ONLY the lecture notes provided{FOCUS},
write a revision summary and a quiz at {DIFFICULTY} difficulty.

Reply in EXACTLY this format, nothing else:
===NOTES===
<one-page summary, bullet points starting with "- ", grouped under "## Topic" headings>
===QUIZ===
<exactly {N} lines: {MCQ} MCQ, {TF} TF, {SA} SA lines, one question per line>

Line formats (use | only as a separator, never inside text):
MCQ|question|option A|option B|option C|option D|correct letter A-D
TF|statement|TRUE or FALSE
SA|question|model answer in 1-3 sentences
```
Mix: `MCQ = round(N*0.5)`, `TF = round(N*0.2)`, `SA = N - MCQ - TF` → 5→3/1/1, 10→5/2/3, 15→8/3/4.

**Parser rules:** split at `===NOTES===` / `===QUIZ===` (missing → exception). Each quiz line: split on `|`, check field count and values (letter A–D, TRUE/FALSE). Bad line → skip. Fewer than 3 valid questions or empty notes → `InvalidAIResponseException`.
Markers are matched leniently (`={2,}\s*WORD\s*={2,}`, any case, line breaks allowed). Two questions merged on one line (`SA|q|a|SA|q2|a2`) are split before each type tag.
**Top-up (found in live testing 8 Dec):** the PDF model writes only ~65–85% of the lines asked for (11 of 17, 17 of 25) and sometimes breaks an SA answer over two lines. So the first call asks for the per-type counts + 2 spare; while any type is still short, another call asks for just the missing counts (+2) and lists the questions already written ("write DIFFERENT ones"); duplicates are dropped; at most 6 calls (`StudySetManager.MAX_CALLS`); top-ups use temperature 0.9 (first call 0.3). Asked again, the PDF model repeats its first questions word for word (any temperature, avoid list ignored), so for a PDF set the top-ups go to the **text model with the set's notes summary** (which already follows the focus). Live check: 12/12 runs of 15 questions on four PDF sets came out at exactly 15 (before: 10–14). A plain-text line right after an SA line is joined onto it. A failed top-up keeps the questions already written. Then `pick` keeps exactly N.

### 4.4 Call 2 — mark attempt

**User message sent** (no PDF — keeps it cheap): the notes summary, then for each question:
```
Q<n> [<TYPE>, max <m> marks]: <question>
Correct/model answer: <answer>
Student answer: <answer>
```
**System prompt:**
```
You are a fair examiner. Mark each student answer. For each question output one line:
<question number>|<marks awarded>|<feedback: why it is wrong, or how it could be better; "Correct." if perfect>
Then a line ===SUMMARY=== followed by 2-3 sentences on the student's weak topics and what to revise.
Output nothing else.
```
**Java validation:** every question number 1..count appears once; `0 ≤ marks ≤ getMaxMarks()` (max comes from Java, never the AI); summary present. Any failure → one retry → if it fails again, `InvalidAIResponseException` → fallback below. Total = sum computed in Java.

### 4.5 Fallback when AI fails during marking
1. Catch `AIServiceException` / `InvalidAIResponseException`.
2. MCQ/TF → `autoMark()`; feedback = "Correct answer: …".
3. SA → status `PENDING`, feedback "Pending AI marking".
4. Attempt saved as `PENDING`; Results screen shows **Mark now** → `AttemptManager.markPending()` re-runs Call 2.

---

## 5. Custom exceptions

All extend `QuizAppException extends Exception`. GUI catches `QuizAppException` and shows `getMessage()`.

| # | Exception | Thrown when | Thrown in → caught in |
|---|---|---|---|
| 1 | `InvalidLoginException` | user not found / wrong password | `UserManager.login` → `LoginPanel` |
| 2 | `DuplicateUserException` | username taken | `UserManager.register` → `LoginPanel` |
| 3 | `InvalidInputException` | username/password format, nothing selected | managers → panels |
| 4 | `EmptyNotesException` | no file chosen / empty text | `StudySetManager` → `NewStudySetPanel` |
| 5 | `NotesTooLongException` | text > 50,000 chars, PDFs > 18 MB in total, or API 413 (> 30 pages) | `StudySetManager` / `AIService` → `NewStudySetPanel` |
| 6 | `UnsupportedFileException` | file not `.pdf` or `.txt` | `StudySetManager` → `NewStudySetPanel` |
| 7 | `UnansweredQuestionException` | submit with blank answers | `QuizPanel` (before submit) |
| 8 | `AIServiceException` | no key, network error, timeout, HTTP error | `AIService` → panels (triggers fallback when marking) |
| 9 | `InvalidAIResponseException` | AI output not in required format | `AIResponseParser` → managers |
| 10 | `DataFileException` | corrupt line in a data file | `FileManager` → logged, line skipped, app keeps running |

---

## 6. Data files (`data/`)

Text fields are escaped: `\` → `\\`, `|` → `\p`, newline → `\n`.

| File | Format | Example |
|---|---|---|
| `users.txt` | `username\|salt\|hash\|createdAt` | `ali_01\|q9X...==\|7fA...=\|2026-12-07T10:15` |
| `studysets.txt` | `setId\|owner\|title\|sourceType\|sourceFile\|focus\|createdAt` | `S0003\|ali_01\|Recursion\|PDF\|S0003.pdf\|Chapter 3\|2026-12-07T10:20` |
| `quizzes.txt` | `quizId\|setId\|difficulty\|mix\|createdAt` (mix = MCQ/TF/SA %) | `Q0007\|S0003\|HARD\|0/50/50\|2026-12-08T11:02` |

Older files (one quiz per set) had `…\|focus\|difficulty\|createdAt[\|mix]` in `studysets.txt`; such a line loads as a set with one quiz whose `quizId` is the `setId`, so the old `questions.txt` and `attempts.txt` lines still match. The next save writes the new format.
| `notes/<setId>.txt` | raw notes text | `## Recursion` / `- A method that calls itself...` |
| `questions.txt` | `quizId\|no\|TYPE\|text\|fields...` | `Q0007\|1\|MCQ\|What stops recursion?\|Loop\|Base case\|Return type\|Stack\|B` |
| `attempts.txt` | `attemptId\|quizId\|username\|date\|status\|score\|total\|summary` | `A0012\|Q0007\|ali_01\|2026-12-07T10:31\|MARKED\|7\|12\|Revise base cases.` |
| `answers.txt` | `attemptId\|no\|studentAnswer\|marks\|feedback` | `A0012\|1\|B\|1\|Correct.` |
| `sources/<setId>[-n].pdf\|.txt` | copy of each uploaded file; `sourceFile` lists them comma-separated (`S0003.pdf,S0003-2.txt`) | sent again by every "Make new quiz" |

IDs: `S` (study set) / `Q` (quiz) / `A` (attempt) + 4-digit counter (next ID = highest loaded + 1).
**Save strategy:** rewrite the whole file after each change (simple, small files). **Load:** on startup, all managers load from files; bad lines → `DataFileException` logged and skipped.
**Samples:** shipped in `data/` with `owner = *`.

---

## 7. Business rules

| ID | Rule |
|---|---|
| R1 | Username: 3–20 chars, letters/digits/underscore, unique (case-insensitive). |
| R2 | Password: ≥ 6 chars. Stored only as salted SHA-256. |
| R4 | Source: 1–5 `.pdf`/`.txt` files per set. PDFs ≤ 18 MB in total (Base64 must fit ILMU's 25 MB request limit; ~30 pages, enforced by API); text (pasted or all `.txt` files joined) 1–50,000 chars. PDFs go first in the request and the text after them (text placed first made the AI ignore the PDFs). |
| R5 | Chosen per quiz in the Make new quiz dialog: 5, 10 or 15 questions, EASY/MEDIUM/HARD, and the type mix: MCQ/TF/SA percentages in steps of 10 that add up to 100 (else `InvalidInputException`); counts = whole shares, leftovers to the largest fractions, never to a 0% type (`AIService.questionMix`). |
| R5b | Same files (byte-equal saved copies, any order) + same focus as an existing set the user can see → that set is opened instead of making new notes, no AI call (`StudySetManager.findSameSource`). |
| R5c | Delete: own sets only (samples and other users' sets → `InvalidInputException`); removes the set, all its quizzes, its notes/source files and the attempts at those quizzes. |
| R6 | Marks: MCQ 1, TF 1, SA 3. Total computed by Java. |
| R7 | All questions must be answered before submit. |
| R8 | AI marks outside 0..max → whole response rejected → fallback. |
| R9 | Every attempt is saved, including `PENDING` ones; retry creates a new attempt. |
| R10 | Students see only their own sets/attempts + samples (`owner = *`). |

---

## 8. GUI (Swing, `CardLayout` in `MainFrame`)

| Panel | Contents | Backend calls |
|---|---|---|
| `LoginPanel` | username, password, Login, Register | `UserManager` |
| `HomePanel` | list of study sets (own + samples, with quiz count); sets made from the same files (same SHA-256 of each saved source, any order) are grouped, the no-focus notes first and the focused ones indented under them ("↳ focus: …"); New Study Set, Open notes & quizzes, Delete, History, Logout | `StudySetManager.listFor` |
| `NewStudySetPanel` | step 1: file list (Add files / Remove selected / Clear all) or pasted text, Focus field, Make notes (shows "Generating…" + disables buttons) | `StudySetManager.createFrom*` via `SwingWorker` |
| `NotesPanel` | notes; quiz list (newest first) with Make new quiz… (`QuizSettingsPanel` dialog: count, difficulty, type %), Start quiz, Past results; New notes with a focus… (same files, old notes kept); Export .txt | `StudySetManager.generateQuiz` / `notesWithFocus` via `SwingWorker`, `FileManager.exportNotes` |
| `QuizPanel` | question i of N, radio buttons or text area, Prev/Next/Submit | `AttemptManager.submit` via `SwingWorker` |
| `ResultPanel` | score, per-question ✔/✘ + correct answer + feedback, summary, AI disclaimer; Retry same, Back to notes and quizzes, Mark now (if pending), Home | `AttemptManager` |
| `HistoryPanel` | table of attempts (date, set, quiz, score, status); open → `ResultPanel` read-only | `AttemptManager.listFor` |

**Frontend ↔ backend connection** (for report §3.5): the Swing panels hold references to the manager objects and call their methods directly in the same JVM; slow AI calls run in `SwingWorker.doInBackground()` and update the screen in `done()`.

---

## 9. Testing

`SelfTest.java` (plain `main` + checks, no JUnit) must pass before integration:
1. `escape`/`unescape` round-trip with `|`, `\`, newlines.
2. Parser: valid study-set text → correct notes + question count/types.
3. Parser: missing `===QUIZ===`, bad MCQ letter, < 3 questions → `InvalidAIResponseException`.
4. Marking parser: mark > max → rejected; missing question → rejected.
5. `autoMark()` for MCQ and TF.
6. Password hash: same password + salt → same hash; different salt → different hash.
7. Manager array grows past initial capacity and `remove` shifts correctly.
8. Save → reload round-trip for a user, a study set and an attempt.

**Manual demo checklist:** every exception in §5 triggered once; restart shows data; network off → sample set + MCQ/TF marking work.

---

## 10. Report / video mapping

| Brief item | Where in code |
|---|---|
| Arrays + counters | `manager/*` `add()` / `remove()` (§3.4) |
| Inheritance & polymorphism | `Question` hierarchy, `User` → `Student`, `QuizPanel` type switch |
| Custom exceptions | `exception/*` (§5) |
| File I/O | `FileManager`, `data/` (§6) |
| AI feature | `AIService` + `AIResponseParser` (§4) |
| Frontend ↔ backend | §8 last paragraph |
