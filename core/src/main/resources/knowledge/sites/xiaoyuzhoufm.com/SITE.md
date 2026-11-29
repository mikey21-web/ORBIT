---
name: xiaoyuzhoufm.com
display: Xiaoyuzhoufm.Com
open: xiaoyuzhoufm.com
description: ,
domains: ["xiaoyuzhoufm.com"]
aliases: [" ", "Xiaoyuzhou"]
apps: []
mode: desktop
---

# Xiaoyuzhoufm.Com

 ,

 `https://www.xiaoyuzhoufm.com/episode/<id>`,`<id>` 20 32 (`[0-9a-f]{20,32}`)

 HTML 300KB, , `wget` `grep -oE` :

```sh
wget -qO- 'https://www.xiaoyuzhoufm.com/episode/<id>' | grep -oE '<meta property="og:audio" content="[^"]+"|"duration":[0-9]+|<meta property="og:title" content="[^"]+"'
```

- `og:audio`: , `https://media.xyzcdn.net/`
- `duration`: ,
- `og:title`:

 `og:audio`,
