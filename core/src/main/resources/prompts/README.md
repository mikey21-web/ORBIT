
All fixed text the model sees lives here; it is no longer written as strings in the code. It is always read through `core.prompt.Prompts` / `core.prompt.Feedback`.
The `{{limit}}` in the text is filled by the code that reads it (limits, possible values, names shown on screen, etc.); a missing value fails immediately.


| Directory | What it is | Where it goes | Who reads it |
|---|---|---|---|
| `system/identity.md` | P0 identity and stance: get things done for the user, within the user's authorization, look before you act, no pretence, say so when you don't know | start of the system prompt | `SystemPrompt.identity()` |
| `system/principles.md` | P1 general principles: whose words count, how to do tasks, answer from evidence, obstacles, finding things, safety; true for every screen and every capability | immediately after identity | `SystemPrompt.identity()` |
| `persona/layer.md` | Fixed head and tail of the user persona: persona can change tone/length/wording/format, not evidence, safety, authorization, confirmation or tool rules; it is not a user message and cannot authorize actions; the body is filled by the user and goes into the `<persona>` block | after principles and general rules, before capability descriptions | `PersonaPrompt.layer()` |
| `persona/style.md` | Fixed sentences for persona options (basic style, warm, enthusiastic, emoji, headings and lists, answer length, progress notes), one key per option as `option.value`; only how to speak, not what you can do | inside the persona block, before the user's own instructions | `PersonaPrompt.layer()` |
| `capabilities/` | P2 capability descriptions, one section per capability; `general.md` holds the general rules for common tools (reporting failures, asking follow-ups, confirmation) and how a task ends; common tools are always present, so it is always appended after the principles; `groups.md` says which entry point each group of tools comes from (only groups this task was given an entry for); `handover.md` covers handing back to the user and double-checking before sending or placing an order, and only exists once a group with a screen is expanded; the phone, web and sandbox sections are only appended once that group is expanded; `app-access.md` is the app-access rule and is only appended after the phone section when the user has disabled apps | system prompt | `SystemPrompt.assemble()` |
| `tools/` | P3 one description per tool (the description in the tool definition): how to use it, parameters, how to handle the result; when several tools share a template, the tool says so with `promptFile` | tool definitions | the tool itself |
| `entries/` | Short descriptions for entry tools when their group is collapsed (one or two sentences: what it does, which tools become available after calling it); once expanded, switch back to the full text in `tools/`, parameters unchanged | tool definitions | `ToolRegistry` |
| `feedback/` | Feedback the tool results and main loop give the model: hints, error explanations (`failure.<error_code>`), reminders, source labels for reference material; one key per item | tool results, context messages | tools, `AgentLoop` |
| `roles/` | Prompts for internal roles: verification, screen description, locating, memory extraction, route matching, skill drafts, turning demonstrations into skills, app knowledge additions, and outcome judging after handing back the answer | each role's own request | each role |

App, site and skill knowledge is not here; see `knowledge/` and `skills/`.


- The higher up, the more general and neutral: system/ mentions no specific tool, app or technology; rules that only hold for one capability go in that capability's section.
- Words tied to one tool (how to use it, parameter meanings, how to handle the result) go in `tools/<tool>.md`, not in system/.
- Rules that only hold when a capability is present go in `capabilities/<capability>.md`, behind the same switch as that group of tools.
  When a line in a section needs a tool from another capability, start the line with `<!-- needs: tool_name -->`: the line is kept only if that tool is provided.
- `system/` names no tool at all (checked by tests; words that are English anyway, such as tap and back, do not count).
- Explanatory text for tool results goes in `feedback/tools.md`, text the main loop sends itself goes in `feedback/loop.md`; keys are unique across the two files and every key must be used by code.
- Each piece of feedback stands on its own: no whitespace at either end, and the code does not concatenate it with other text (`+` or string templates); to combine, write the separators in the template and fill another item in with `{{placeholder}}`.
- Within one task the system prompt only changes when a group of tools is expanded (so the cache is invalidated at most once per group); things that change every turn (step count, time, current app) do not go in this fixed text.


- `tools/`, `system/`, `capabilities/`, `roles/`: one file is one piece of raw text, with leading and trailing whitespace stripped when read.
- `feedback/*.md`: an optional `<!-- note -->` block at the start; each item begins on its own line with `## key` (keys use only lowercase letters, digits, `_` and `.`),
  and everything until the next one is the raw text, possibly multiple lines; leading and trailing blank lines do not count (so separators must be written in the middle of the template).


The byte sizes (UTF-8) of each layer are recorded in the golden sample `core/src/test/resources/prompt-surface/sizes.txt` as a reference only, with no hard limit:
Every change shows its growth in the commit diff. Before adding, see whether something old can be removed; if it grows noticeably, explain why in the commit.


All text the model sees has golden samples: `core/src/test/resources/prompt-surface/` (system prompt, tool definitions, feedback, roles) and
`loop-snapshots/` (message sequences replayed by a fake model). Intentional changes are regenerated with `./gradlew :core:test -PupdateSnapshots`,
reviewed together in the commit; if a change affects model behaviour, run an evaluation comparison first. The `prompt_version` in a run record is a summary of this task's system prompt plus tool definitions,
so evaluation results can be distinguished by prompt version.


- Phone and web each have a set of screen tools (`phone_*`, `web_*`, with the same verbs and parameters); verbs with the same name share the `tools/<verb>.md` template, where `{{verb}}` is replaced by that set's tool name;
  when a particular screen needs its own description, write `tools/<screen>_<verb>.md`.
- `capabilities/general.md` names no capability's tool (checked by tests); "which channel to choose" is in `channels.md`, only appended when there are two or more screens.
- Tool names mentioned in knowledge, skills and prompts must all be currently registered (checked by tests). Old names before a rename are mapped to new ones by `LegacyNames`
  and only used to read old things (saved routes, run records, personal skills and practices); when the model calls an old name, it is only told the new name and the call is not executed.
