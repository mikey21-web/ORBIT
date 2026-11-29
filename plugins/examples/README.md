

| | | | |
|---|---|---|---|
| [`com.example.feishu/`](com.example.feishu/) | capability pack | `manifest.json` P1a `manifest.full.json` webhook P1b | P1a P1b P3 secret |
| [`com.example.feishu-connector/`](com.example.feishu-connector/) | connector | P4 manifest / / App | P4 PR #160 |


 `orbit-feishu` / `/api/v1` Orbit `kind: "connector"` ** App** P4

`com.example.feishu/` App webhook

- webhook
- App


1. zip

 ```bash
 python plugins/examples/com.example.feishu/build.py

 `plugins/examples/com.example.feishu/dist/com.example.feishu-skill-0.1.0.zip`

2. App › › › zip
3. `skill_search` `com.example.feishu/feishu` `skill_read`


`build.py` `com.example.feishu-full-0.2.0.zip` manifest `tools`/`permissions` ** P1a `only_skills_supported` ** P1b `mcp_com_example_feishu__send`


`com.example.feishu-connector/manifest.json` `installDocs`/`command`/`statusApi` P4 PR #160 `docs/feishu.md` `/api/v1` P1a/P1b `kind: "capability"`


- App /Key
- webhook secret P3 secret
