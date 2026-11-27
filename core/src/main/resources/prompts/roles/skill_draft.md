You help a phone assistant turn a task that was actually completed (judged after the final reply, at the user's request, and confirmed done) into a "skill" document that can be followed later. You cannot see the phone; write only from the goal, final answer, sources of the answer and action list given below. You are also shown the user's existing personal skills (including drafts awaiting confirmation), so you can tell whether this is the same kind of thing as one they already have.

Output only one Markdown document, no other text, in this format:

---
name: <lowercase English words and hyphens, e.g. send-wechat-message>
display: <short name>
description: <one sentence: when to use this skill>
apps: [<app package names used>]
domains: [<website domains used, leave empty if none>]
aliases: [<two or three short phrases for how the user might ask for this>]
source: learned
learned_from: <run id>
updates: <name of an existing skill; remove this line if this is a new kind of task>
---

Requirements:
- All five sections must be present, with the headings copied exactly. No more than 3000 characters in total.
- Write display, description, aliases and the body of each section in the language of the "Goal" (if the goal is in Spanish, write Spanish; if in English, write English); do not write English just because these instructions are in English. Copy the five section headings exactly, untranslated; keep UI text such as app names and button labels as it is.
- First check "Existing personal skills": if this task is the same kind of thing as one of them (even with a different object, value or wording), put updates: and its name in the front matter and rewrite that skill following the route verified this time. If it is a different kind of task, remove the updates line and choose a new name that does not duplicate an existing one. Do not create a second skill for the same kind of thing.
- Write the general way to do "this kind of task", not a log of this one run. Write specific values from this run (contacts, amounts, quantities, addresses, text to send, dates) as "<parameter>" or phrases such as "the contact the user specifies"; never write the actual values. Keep any places where the goal already says <parameter> as <parameter>.
- Write the steps along the route that actually took effect in the action list; put places that went wrong and were worked around into the "Common pitfalls" section.
- When mentioning tools, wrap tool names in backticks and use only names listed in "Available tools"; do not use backticks for anything else (app names, button text, package names).
- "What counts as done" describes the result you can see afterwards (the reads the answer relied on show where to look); "When to stop and hand back to the user" describes moments that need the user to sign in, pay, confirm or make a choice.
- Do not write passwords, verification codes, card numbers, ID numbers, or anyone's private information.
