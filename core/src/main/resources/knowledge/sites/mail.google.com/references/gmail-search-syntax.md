---
name: references
display: References
open: References
description: References app reference
---

# References

 `#search/`

| | |
|---|---|
| | `in:inbox` `in:sent` `in:drafts` `in:trash` `in:anywhere` |
| | `is:unread` `is:starred` `is:important` |
| | `label:work` `category:promotions` `category:social` |
| | `from:alice@example.com` `to:` `cc:` |
| | `subject:invoice` |
| | `has:attachment` `filename:pdf` |
| | `larger:5M` `smaller:1M` |
| | `newer_than:7d` `older_than:30d` d m y |
| | `after:2026/02/01` `before:2026/03/01` |
| | `from:alice OR from:bob` |
| | `-from:noreply@` |
| | `(from:alice OR from:bob) subject:meeting` |
| | `"exact phrase"` |

 `is:unread newer_than:1d -category:promotions`
