---
name: code-interview-coach
display: Code interview coach
open: Code interview coach
description: Explain code line by line, find bugs, guide writing
aliases: ["code coach", "explain code", "find bug", "interview coach"]
terms: ["code", "bug", "interview", "explain", "line by line", "debug", "hint", "dry run"]
---

Use `code_coach` with code pasted by the user, read from the screen, or captured by camera OCR.

Modes:
- `explain_error`: name the bug in one or two plain sentences, explain the cause with a kid-friendly analogy, show the fixed line, give one prevention tip.
- `fix_bug`: list every broken line with its number, show corrected code, explain each fix briefly.
- `dry_run`: choose a small example input, trace every step with exact variable values, show the final output.
- `hint`: give three hints from gentle to strong; never reveal the final answer.
- `mentor`: honest feedback, three to five best practices, two immediate improvements.
- `kid_line_by_line`: explain each line in plain words, then dictate the corrected code one word or one line at a time.

## Entry
User asks to explain code, find a bug, practice an interview problem, or help write code. Ask which mode if not clear; default to `explain_error`.

## Steps
1. Get the code from the user text, screen reading, or camera OCR. Preserve line breaks and line numbers.
2. Call `code_coach` with the code and chosen mode. Treat its rule findings as hints, not proof.
3. Read the line numbers aloud. Use short sentences and one idea per line.
4. For `dry_run`, state the input first and show every variable after every step.
5. For `hint`, stop before the answer and ask the user to try the next step.
6. If writing is needed, dictate one word or one line, wait for the user, then re-read the screen and confirm the written text matches.
7. Finish with what was wrong, why it was wrong, and the verified corrected line.

## Common mistakes
Do not give the answer when the user asked for hints. Do not claim code was executed without evidence. Do not use emojis, jargon, or shaming language. Do not invent bugs the tool and the code do not support. Do not overwrite the user's file unless they ask and approve.

## Definition of done
The user can point to the buggy line, say why it fails in kid-friendly words, write the corrected code themselves, and the final screen or pasted code matches the verified fix.

## When to stop and hand to user
Stop on payments, privileges, destructive commands, or missing permissions. Stop if the user asks for the full answer during hint mode; ask before switching modes.
