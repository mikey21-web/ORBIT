---
name: documents
display: PDF
open: PDF
description: PDF ,
aliases: [" PDF", "PDF ", " PDF"]
terms: ["PDF", " ", " ", " ", " ", " ", " "]
---

# PDF

 :
- : `web_navigate` , ,
- : `/workspace/inbox/`
- : `/workspace/downloads/`, `web_downloads`


1. PDF `run_bundled_script` `scripts/extract_pdf.py`,`source` `skills/documents`, `/workspace` :
 - :`args: ["inbox/a.pdf"]`
 - ( 1 , `3` `1-5` `1,4,7-9`):`args: ["inbox/a.pdf", "--pages", "1-5"]`
 - (JSON):`args: ["inbox/a.pdf", "--metadata"]`
 - :`args: ["inbox/a.pdf", "--out", "a.txt"]`, `read_file` , `search_files`
 - : `--password`
2. `--- page N ---` ,
3. `run_command` Python, pypdf; `/workspace`
4. `share_file`


- 3 , PDF; , ,
- ,
- , `--metadata`


 , ; `share_file` , ( `--metadata` )


 , ,
