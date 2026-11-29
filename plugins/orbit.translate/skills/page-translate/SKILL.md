name: page-translate
description: Orbit


 `orbit.translate` `plugin_orbit_translate_translate`
 → →



1. ** ** →
2. `web_read_page` `maxChars` `30000` 30000 `nextOffset`
3. `web_read_page` `background_read_unavailable` `page_not_loaded` → `run_command` HTML
 curl -sL --max-time 30 "< >" | sed -e 's/<script[^>]*>.*<\/script>//g' -e 's/<[^>]*>/ /g' | tr -s ' \n' ' \n'

 +



- → `target: `
- → `target: `
- / / / … → `target: English` / ` ` / `한국어` / ` `
- → `target`


 `plugin_orbit_translate_translate`

- `text` ** **
- `target` `ORBIT_TRANSLATE_TARGET`
- `source` `English` ` `
- `style` `literal` `polish`



- `mode: "translated"` → `translation`
- `mode: "segments"` → ** ** `n`
 `translate_setup`

 `error`

- `api_failed` → `message` HTTP ** ** Key
- `too_long` → `web_read_page` `offset` 2
- `empty_text` →



1. ** **
2. / ** 3000 ** 3~5 +
3. 3000
4. / / ** **

 …… ——


- → `write_file`
- →
- / → `plugin_orbit_translate_translate_setup`
- → `plugin_orbit_translate_translate_languages`
