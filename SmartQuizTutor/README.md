# Smart Quiz & Study Tutor

FOP Hackathon 2026 — Track 1: Student Learning & Education.
Upload lecture notes (PDF or text) → AI writes a summary and a quiz → AI marks your answers and explains mistakes.

Design docs: `../PRD.md` (what) and `../SPEC.md` (how).

## Requirements
- JDK 17 or newer. No other libraries.
- An ILMU API key (https://console.ilmu.ai) for the AI features. Without a key the app still opens the sample study set, and Java marks the multiple-choice and True/False questions.

## Setup
1. Copy `config.example.txt` to `config.txt`.
2. Replace `PUT_YOUR_KEY_HERE` with the API key.

## Run (from this folder)
PowerShell:
```
javac --release 17 -encoding UTF-8 -d out (Get-ChildItem -Recurse src -Filter *.java).FullName
java -cp out gui.MainFrame
```
macOS / Linux / Git Bash:
```
javac --release 17 -encoding UTF-8 -d out $(find src -name "*.java")
java -cp out gui.MainFrame
```
IntelliJ: open this folder, mark `src` as Sources Root, set the working directory to this folder, run `gui.MainFrame`.

Always run from this folder: the app reads `config.txt` and the `data/` folder from the working directory.

## Run with Docker (no JDK needed)
For teammates without JDK 17. Needs Docker Desktop (or Docker on Linux). From this folder:
```
docker compose up --build
```
Then open http://localhost:6080/vnc.html?autoconnect=1&resize=scale in a browser; the app window appears there.
- Do the Setup step (`config.txt`) first for AI features.
- This folder is shared with the container, so `data/` is saved on your computer, and code edits apply after restarting (`Ctrl+C`, then `docker compose up`).
- Self-test in Docker: `docker compose run --rm app test`
- PDF upload: copy the PDF into this folder first; inside the app it is under `/app`.

## Self-test
```
java -cp out SelfTest
```
Checks the file format, AI-reply parsing, marking rules, password hashing, arrays and save/reload. It does not call the AI.

## Folders
| Folder | Contents |
|---|---|
| `src/model` | `User` → `Student`, `Question` → `MCQQuestion` / `TrueFalseQuestion` / `ShortAnswerQuestion`, `Quiz`, `StudySet`, `Attempt` |
| `src/manager` | `UserManager`, `StudySetManager`, `AttemptManager` (plain arrays + counters) |
| `src/service` | `AIService` (ILMU HTTP calls), `AIResponseParser`, `FileManager`, `Config`, `PasswordUtil` |
| `src/exception` | `QuizAppException` and 10 custom exceptions |
| `src/gui` | Swing screens (`MainFrame` + 7 panels) |
| `data/` | All saved data as `.txt` (ships with one sample study set) |

## Before submitting
- Remove `config.txt` (it holds the real key) and the `out/` folder from the zip.
- Search the code for `ArrayList|HashMap|List<|Set<|Map<|stream(` — there should be no matches.
