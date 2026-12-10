# Smart Quiz & Study Tutor — Video Script (4 presenters, ~6.5 min)

Target: 5–7 minutes. Speaking pace ≈ 140 words/min.
Replace **Member A–D** with real names. Swap parts so each person presents what they actually built (guideline: "every group member should present and explain the part they worked on").

**Before recording**
- Have `config.txt` with a working key, internet on.
- Prepare: one lecture PDF and one `.docx` file (for the error demo).
- Open in the code editor (tabs ready): `Question.java`, `MCQQuestion.java`, `ShortAnswerQuestion.java`, `UserManager.java`, `StudySetManager.java`, `FileManager.java`, `AIService.java`, `MainFrame.java`, `QuizAppException.java`.
- Open the `data/` folder in File Explorer.
- Make one quiz before recording so you know how long the AI takes; cut waiting time when editing.

---

## 1. Introduction — Member A (0:00–0:40)

**[Screen: app login screen / title slide]**

> Hi, we are Group ___, Track 1, Student Learning and Education. I'm Member A, and with me are Member B, Member C and Member D.
>
> Our project is the **Smart Quiz and Study Tutor**. Students upload their lecture notes as PDF or text. The AI writes a short summary, makes a quiz with the number of questions, difficulty and question types the student chooses, marks the answers, and **explains every wrong answer**.
>
> The backend is written fully in Java, and the frontend is Java Swing. First, Member B will walk through the code design.

---

## 2. Code explanation — Member B (0:40–2:00)

**[Screen: `Question.java`]**

> Our main inheritance hierarchy is the abstract class `Question`. It declares abstract methods like `canAutoMark()`, `autoMark()` and `correctAnswerText()`.

**[Screen: `MCQQuestion.java`, then `ShortAnswerQuestion.java`]**

> Three subclasses override them. `MCQQuestion` compares the chosen letter, `TrueFalseQuestion` compares TRUE or FALSE, and `ShortAnswerQuestion` returns false for `canAutoMark()`, because only the AI can mark it.

**[Screen: `AttemptManager.java` — `fallbackMark()`]**

> Normally the AI marks every answer. If the AI cannot be reached, `fallbackMark` loops over the `Question` array and calls `canAutoMark()` and `autoMark()` — Java runs the right version for each type. That is polymorphism.
>
> We also have a second hierarchy: abstract `User` with the subclass `Student`.

**[Screen: `UserManager.java` — the `users` array, `count`, and `add()`]**

> We do not use any Java Collections. Every manager stores objects in a plain array with a counter — here `User[] users` and `int count`. When the array is full, `add()` creates a bigger array and copies the items over. `StudySetManager`, `AttemptManager`, `StudySet` and `Quiz` all work the same way.

**[Screen: `QuizAppException.java`, then the `exception` folder]**

> For errors, we made 10 custom exceptions that all extend `QuizAppException` — for example `InvalidLoginException`, `UnsupportedFileException` and `UnansweredQuestionException`. The managers throw them, and the GUI catches them and shows the message.

**[Screen: `FileManager.java`]**

> All data is saved in text files through `FileManager`. Each record is one line, with fields separated by a bar. Each manager has `load()` to read its file at startup and `save()` to write after every change. Member C will now explain the business rules and the AI.

---

## 3. Implementation — Member C (2:00–3:15)

**[Screen: `StudySetManager.java` — `checkSettings()`]**

> The main business rules are in the managers. For example, `checkSettings` only allows 5, 10 or 15 questions, difficulty easy, medium or hard, and question-type percentages that add up to 100. `UserManager` checks that usernames are 3 to 20 characters and unique, and passwords are hashed with salted SHA-256 — we never store plain passwords.

**[Screen: `AIService.java`]**

> For the AI feature, `AIService` calls the ILMU API using Java's built-in `HttpClient`. It summarises notes, writes quiz questions, and marks the answers with an explanation for each mistake. `AIResponseParser` checks the AI's reply line by line and turns it into Java objects. If the reply is in the wrong format, it throws `InvalidAIResponseException`.

**[Screen: `StudySetManager.generateQuiz()` — the top-up loop]**

> One challenge was that the AI often returned fewer questions than asked. So `generateQuiz` asks again for the missing ones, removes duplicates, and stops when it has exactly the number the student chose.

**[Screen: `MainFrame.java` — the three managers and `runAsync`]**

> The frontend connects to the backend through direct method calls. `MainFrame` creates the three managers, and every screen calls them — for example the Log in button calls `users.login()`. Slow AI calls run in the background so the window doesn't freeze. Now Member D will show it working.

---

## 4. Live demonstration — Member D (3:15–5:00)

**[Screen: the app]**

> I'll **Register** a new account and log in.
>
> This is the Home screen with our study sets. I'll click **New study set**, **Add files…**, choose a lecture PDF, and click **Make notes**. The AI reads the PDF and writes a summary.
>
> *(cut the waiting)* Here are the notes. With **New notes with a focus…** I can type a topic and get focused notes from the same files, without uploading again.
>
> Now **Make new quiz…**: 10 questions, medium, with a mix of multiple choice, true/false and short answer.
>
> *(cut the waiting)* **Start quiz**. I'll answer the questions — for one short answer I'll type a partly wrong answer — and **Submit quiz**.
>
> Here's the result: the score, the correct answers, and the AI's **explanation for each wrong answer**, plus an overall summary.
>
> Back on Home, **History** shows all my past attempts.

---

## 5. Results — files and reload — Member D (5:00–5:35)

**[Screen: File Explorer → `data/` folder]**

> These are the files the program created: `users.txt`, `studysets.txt`, `quizzes.txt`, `questions.txt`, `attempts.txt` and `answers.txt`. *(open `attempts.txt`)* Here's the attempt I just did, saved as one line.
>
> Now I'll close the program completely and run it again. *(log in)* My study set, my quiz and my history are all still here — the data was reloaded from the files.

---

## 6. Error handling — Member A (5:35–6:25)

**[Screen: the app — do each one quickly]**

> Now I'll enter invalid input on purpose.
> - Wrong password → **InvalidLoginException**.
> - Register a username that already exists → **DuplicateUserException**.
> - Register with a 3-letter password → **InvalidInputException**.
> - New study set, click **Make notes** without choosing a file → **EmptyNotesException**.
> - **Add files…**, set "Files of type" to All Files, choose a `.docx` → **UnsupportedFileException**.
> - Start a quiz and click **Submit quiz** with blank answers → **UnansweredQuestionException**.
> - Select the sample study set, click **Delete**, then **Yes** → **InvalidInputException**.
>
> The title of each error box shows which custom exception was caught.

**[Screen: terminal running `java -cp out SelfTest`]**

> The others are hard to trigger live, so our `SelfTest` program checks them: no API key gives `AIServiceException`, a broken AI reply gives `InvalidAIResponseException`, and notes over 50,000 characters give `NotesTooLongException`. All 80 checks pass.

---

## 7. Contribution & closing — all (6:25–6:50)

> **Member A:** I worked on ___ (e.g. the model classes and inheritance).
> **Member B:** I worked on ___ (e.g. the managers, arrays and file I/O).
> **Member C:** I worked on ___ (e.g. the AI service and parser).
> **Member D:** I worked on ___ (e.g. the Swing screens and testing).
>
> **Member A:** To sum up, our tutor turns any lecture notes into notes, quizzes and personal feedback. Thank you for watching.

---

### Guideline checklist (section 6)
| Required in video | Covered in |
|---|---|
| Introduction: members, track, project, purpose | §1 |
| Code: backend classes, inheritance, arrays instead of ArrayList, custom exceptions, file I/O | §2 |
| Implementation: key methods, business rules, AI feature, frontend ↔ backend | §3 |
| Live demo of every main feature | §4 |
| Output files created + data reloads after restart | §5 |
| Invalid input, each custom exception caught | §6 |
| Every member presents their part | each section + §7 |
| 5–7 minutes | ~6:50 planned; cut AI waiting time |
