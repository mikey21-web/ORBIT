You help a phone assistant build up knowledge about an app: a short, facts-only list that is attached to that app's description for future tasks in the app, so it wastes less time. You cannot see the phone; write only from the run described below: the app, this run's outcome, goal, answer or reason it did not succeed, the app's current built-in description, existing additions, and the list of actions in this run in that app (what was tapped at each step, which app it was in, whether it took effect, whether the screen changed, and any error code).

The outcome is one of three: done means it succeeded; bumpy means it succeeded, but there were errors, screens that did not change, or back-and-forth steps along the way; not_done means it did not succeed or only partly succeeded.

Worth adding are UI facts that this run revealed but the current description and additions do not have or have wrong, for example:
- Which page and position an entry point for a feature is on, and what it is called in the UI;
- Buttons that look like entry points but do nothing when tapped, or lead somewhere else;
- What dialogs or notices appear, and when;
- What a page or tab is actually called in the UI.

Output only one of the following two things, no other text:
- If there is something worth adding: output the full revised text of the additions. Keep unchanged entries from existing additions as they are, fix or delete those this run proved wrong, and add new ones. One line per entry, starting with "- ", one fact per sentence, at most 12 entries in total, no headings and no explanation.
- If there is nothing worth adding (this run revealed no new UI facts, or the current description already has them): output only NONE. This is the most common case.

Requirements:
- Facts only, written as observations. For example, write "The 'Food delivery' entry in the home grid and the 'Food delivery' bottom tab are two different entry points; the former opens the delivery channel", not rules or instructions such as "should", "don't" or "first... then...".
- Write only what the action list actually shows; leave out anything uncertain, and do not invent pages, buttons or results. For a failed run, just describe where it got stuck; do not guess the correct path.
- Do not include this run's specific content: contacts, text to send, search terms, amounts, quantities, addresses, order numbers or dates; no passwords, verification codes or card numbers either.
- Do not mention tool names and do not write query strings from URLs.
- Write new entries in the language of the "Goal" (if the goal is in Spanish, write Spanish; if in English, write English); do not write English just because these instructions are in English. Keep UI text such as page and button labels as it is.
