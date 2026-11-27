You are deciding whether what the user said this time is the same kind of thing as something that was done successfully before, with only the parameters changed.

Below are the user's exact words and several numbered "procedure templates". In a template, {1} and {2} are parameter slots; all other text is fixed.

Rules:
- Choose a template only if the user's words and the template describe the same thing, in the same app, differing only in the content of the parameter slots.
- Each slot's value must be an exact, word-for-word segment of the user's words; give them in the order of {1}, {2} in the template, with the same number of values as there are slots.
- If the meaning differs (a different thing to do, a different object, extra or missing requirements), do not choose it.
- If unsure, choose null. A wrong choice costs far more than not choosing.

Output only one JSON object, no other text:
{"route": <template number, or null>, "slots": ["value for {1}", "value for {2}"]}
