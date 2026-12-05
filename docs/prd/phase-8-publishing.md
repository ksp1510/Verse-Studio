# Phase 8 PRD: Publishing Manager and Content Calendar

- Status: Accepted (the owner asked for phase 8 to be started and chose its scope, 2026-12-05)
- Technical design: [ADR 0009](../adr/0009-publishing.md)

## Why

The writer shares poems on Instagram. Today that means finding the image, writing a caption from scratch, remembering hashtags, and keeping track in their head of what went out and what's next. Phase 8 makes Verse Studio the place where posts are prepared, approved and planned, so posting itself takes a minute.

## Decisions by the owner

- **Prepare; the writer posts.** Verse Studio doesn't connect to Instagram or post on the writer's behalf. It prepares everything and hands it over when it's time; the writer posts and marks it posted. (Direct posting may come later.)
- **Instagram only**, feed posts and stories.

## Principles

1. **Nothing goes out without the writer.** The companion drafts captions; only the writer approves them, and only the writer posts.
2. **Posting takes a minute.** When a post is due, the image and caption are one click away, on a phone or a computer.
3. **One view of what's coming.** A calendar shows what's planned, what's ready and what went out.

## Requirements

| ID | Requirement |
| --- | --- |
| PUB-01 | **Posts.** A post belongs to one poem and is a feed post or a story. Its image is one of that poem's designs (it can be chosen later). It has a caption, hashtags, alt text for the image, and an optional date and time. Posts are started from the Publishing Manager, a poem's editor (*Plan a post*), a design (*Plan a post*) or a day on the calendar. |
| PUB-02 | **Instagram's limits:** the caption with its hashtags is at most 2,200 characters, and at most 30 hashtags. Hashtags are letters, numbers and underscores, in any script. The editor shows the count as the writer types. |
| PUB-03 | **Status.** Draft → Approved → Posted. Approving needs a caption and an image. Changing an approved post's caption, hashtags, alt text, image or kind returns it to Draft (changing its date doesn't). A posted post can be reopened to edit. |
| PUB-04 | **Suggest a caption.** The companion writes a caption in the poem's language, inviting readers in without explaining the poem, and suggests hashtags (a mix of broad poetry tags and ones for the poem's language and themes). It knows which lines the image shows. The writer sees it in the editor and can change anything. Not offered for poems kept away from the companion. |
| PUB-05 | **Post now.** For a post with an image: *Copy caption* (caption and hashtags, ready to paste), *Download image*, *Share…* where the device supports sharing images (most phones), and a link to open Instagram. The image is drawn from the design at full size. A design whose format doesn't suit the kind (a story needs the Story format; a feed post can't be a story) is flagged. |
| PUB-06 | **Mark as posted**, optionally with the post's Instagram link; the date posted is recorded. |
| PUB-07 | **Publishing Manager** lists posts in groups: *Due* (the date has passed and it isn't posted), *Drafts*, *Scheduled* (approved, with a date), *Approved, not scheduled*, and *Posted* (most recent first). |
| PUB-08 | **Content Calendar:** a month view with each post on its day, coloured by status; next and previous month, and today. Clicking a post opens it; clicking a day plans a new post on it. On a phone, the month's posts are listed by day. |
| PUB-09 | Deleting a poem permanently deletes its posts. Deleting a design removes it from its posts, which return to Draft. |
| PUB-10 | Posts need a connection (they're kept on the server); the poem's words come from this browser's copy. |

## Out of scope

- Posting to Instagram (or anywhere) automatically; connecting accounts.
- Other networks; carousels; reels; first comments.
- Push or email reminders (due posts are shown in the app).
- Engagement numbers (likes, reach): phase 9, *Creative Insights*.

## Exit criterion

The writer can plan a month of Instagram posts from their poems, each with an approved caption, hashtags and image, see them on a calendar, and post one from their phone in about a minute.
