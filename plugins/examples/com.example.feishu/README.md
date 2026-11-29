
manifest.json P1a
manifest.full.json P1b send webhook only_skills_supported
skills/feishu/SKILL.md
scripts/send.py POST webhook
build.py zip Python


```bash
python plugins/examples/com.example.feishu/build.py
python plugins/examples/com.example.feishu/build.py --only skill

zip `/` manifest `skills/` `scripts/`



- `com.example.feishu/feishu` `skill_read` `plugin:com.example.feishu/feishu`


- manifest `send` `mcp_com_example_feishu__send` `external`
- JSON P1b `ORBIT_PLUGIN_ARGS` JSON
- `network` Orbit

### P3 secret

- webhook/secret `secrets.bin` `ORBIT_PLUGIN_SECRETS` webhook P1b


```bash
echo '{"webhook":"https://open.feishu.cn/open-apis/bot/v2/hook/xxx","text":" Orbit "}' \
 | python plugins/examples/com.example.feishu/scripts/send.py

 webhook webhook/secret `{"ok": false, "error": ...}`
