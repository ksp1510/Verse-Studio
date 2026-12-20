# Verse Studio guide

What the app can do today and how to use it. This guide is updated with every phase; the roadmap in the [README](../README.md#roadmap-status) shows what's coming.

**Contents**

1. [Signing in](#1-signing-in)
2. [Companion](#2-companion)
3. [Writing Studio](#3-writing-studio)
4. [Versions](#4-versions)
5. [Poetry Library](#5-poetry-library)
6. [Trash](#6-trash)
7. [Collections](#7-collections)
8. [Exporting and printing](#8-exporting-and-printing)
9. [Importing from Diaro](#9-importing-from-diaro)
10. [Working offline and on more than one device](#10-working-offline-and-on-more-than-one-device)
11. [Appearance](#11-appearance)
12. [Memory](#12-memory)
13. [Analysis, revisions and Inspiration](#13-analysis-revisions-and-inspiration)
14. [Design Studio](#14-design-studio)
15. [Publishing Manager and Content Calendar](#15-publishing-manager-and-content-calendar)
16. [Creative Insights](#16-creative-insights)
17. [Privacy and your data](#17-privacy-and-your-data)
18. [Coming next](#18-coming-next)

**Getting around.** The sidebar on the left lists every page, with the sync status and *Sign out* at the bottom. On a phone or a narrow window it's tucked away: tap **Menu** at the top right to open it, and choose a page (or press **Escape**) to close it again. The light beside *Menu* is the sync status. The browser tab shows the name of the poem or collection you have open. Keyboard users: the first **Tab** on any page shows *Skip to content*, which jumps past the sidebar.

---

## 1. Signing in

Verse Studio has one account: yours. Open http://localhost:3000 and sign in with your email and password. There is no sign-up page.

- You stay signed in until you sign out or the session expires; the session is shared by all tabs.
- After several wrong passwords, sign-in is paused for a while to stop guessing.
- Pages that need you to be signed in send you to the sign-in page and bring you back afterwards.

## 2. Companion

**Where:** *Companion → Home* (the page you land on) and *Companion → Conversations*.

The companion is an assistant that knows your library. Ask it about your poems and collections and it looks them up before answering: it searches, reads poems, opens collections, then replies, quoting your lines exactly and linking what it looked at. It never changes anything itself: it can propose revisions and new poems, which you apply (see [section 13](#13-analysis-revisions-and-inspiration)).

**Home**

- A greeting and the message box. Type a question and press **Enter** to send (**Shift+Enter** for a new line). Each question from Home starts a new conversation.
- **Suggestions** to start from: *What have I been writing about lately?*, *Review my latest collection*, *Find my poems about rain*, *Which drafts have I left unfinished?*
- **Recent work:** your latest collection and recently edited poems, from this browser's copy, so they show offline too.
- **Recent conversations**, with a link to all of them.

**A conversation**

- While it works you see what it's doing (*Searching your poems for "rain"…*, *Reading a poem…*), then the answer appears as it's written.
- **Looked at:** under each reply, links to the poems and collections it used. Click one to open it.
- **Think harder** (next to *Send*) uses a stronger model for that one message: slower and a little more expensive, for questions that need more care. Reviewing a whole collection uses it automatically.
- **Rename** and **Delete** are at the top. Deleting removes the conversation and all its messages; it can't be undone. New conversations name themselves after the first question.
- A conversation can be *About* one poem or collection, shown as a chip under the title; **×** makes it about your whole library again.
- If a reply fails, your message is kept and **Try again** resends it (you're never charged twice for the same message). If the connection drops halfway, the reply is still saved and appears after a moment.

**Asking about one poem or collection**

In the poem editor or a collection, click **Ask the companion** (top right). A panel opens beside your work:

- It reopens your latest conversation about this poem or collection. **New** starts another; **Full view** opens it on its own page.
- One-click requests to start from. For a poem:
  - **Rate this poem:** what's fresh and what's familiar, then a score out of 10 for originality and uniqueness on the same scale as Analysis, small improvements that keep the poem almost as it is (each shown as before → after), and three titles.
  - **Light edits only:** at most five tiny edits (a word, a line break, punctuation), with reasons.
  - **Strongest and weakest lines**, **Check my line breaks**, **Does the ending land?**
  - **Read it as a stranger:** how it reads to someone seeing it for the first time.
  - **Suggest a few titles** (five, in different styles), *What's working in this poem?* and *Which of my other poems is it closest to?*
  - **Propose a tighter version:** a revision you can apply, and **Translate into …** for the other two languages, proposed as a new poem (see [section 13](#13-analysis-revisions-and-inspiration)).

  For a collection: *Review this collection*, *Is the order working?*, *Which poem feels out of place?*, *What ties these poems together?*, *Suggest a title* and *Strongest opening and closing*.
- A score is the companion's opinion, not a measurement. To get feedback in a particular shape every time, without clicking, add it as a *Preferences* memory (see [Memory](#12-memory)).
- Each time you send, your latest edits are saved and synced first, so the companion reads the poem as it is on your screen, not as it was a minute ago.

**Keeping a poem away from the companion**

Tick **Keep away from the companion** under a poem's tags. From then on the companion can't search it, read it or send it to OpenAI; in a collection it sees only *(private poem)* in its place. *Ask the companion* is greyed out for that poem, and the library marks it **Private**. It's like any other change: it works offline and syncs to your other devices. Untick it to let the companion see the poem again. If you ask for a kept-away poem by its title, the companion says it may be one you've kept away, without seeing anything in it.

**Switching it off and checking spending**

**Settings → Preferences → Companion**:

- **Use the companion:** untick to switch it off. Nothing is sent to OpenAI while it's off and the message boxes are greyed out; your conversations are kept.
- **This month:** an estimate of what the companion has cost this month (UTC calendar month), against the monthly budget, and how many model calls it made. One answer can take a few calls when it looks things up.

**Good to know**

- **It needs a connection.** Offline, the message box is greyed out with *Needs a connection*; recent work and your poems still work as usual. Conversations themselves aren't kept in this browser.
- It finds poems both by their words and by what they're about, so it can find poems on a theme even when they never use the word, in any of your languages (see [Memory](#12-memory)). If it still can't find something, try naming the poem or a word from it.
- It remembers what you've asked it to, across conversations, and may suggest remembering something you tell it (see [Memory](#12-memory)).
- The companion uses OpenAI. What it looks up to answer you (titles, lines, tags, collection outlines) is sent to OpenAI for that answer, and OpenAI isn't asked to store it. See [Privacy](#17-privacy-and-your-data).
- It runs only when the server has an OpenAI key. A typical answer costs about a third of a US cent, and reviewing a collection about 1.5 cents. Spending stops for the month at a set budget ($10 unless changed in the server's settings); if that happens, it tells you when you send a message, and Settings shows it.

## 3. Writing Studio

**Where:** *Create → Writing Studio*, or open any poem from the library.

- **New poem** starts a blank poem and opens it. Below it, **story**, **letter** or **essay** starts one of those instead.
- **Kind:** *Poem*, *Story*, *Letter* or *Essay*. Everything in the app works the same for every kind; the kind tells the companion how to read the piece. Analysis, the companion's one-click requests, design suggestions and captions follow that kind's craft (scenes and pacing for a story, voice and address for a letter, the idea and its structure for an essay). For prose, write one paragraph per line, with a blank line between paragraphs if you like. Change the kind at any time; pieces written before kinds existed are poems.
- **Title and body.** Write freely; line breaks and blank lines between stanzas are kept exactly.
- **Autosave.** Your poem saves itself a moment after you stop typing. The status at the top shows *Unsaved changes*, *Saving…* or *Saved a moment ago*. **Ctrl+S** (**⌘S** on a Mac) saves immediately. Saving happens in this browser first, so it's instant and works without a connection; the sync status in the sidebar shows when it has reached the server (see [section 10](#10-working-offline-and-on-more-than-one-device)). The browser warns you before you close a tab with unsaved text.
- **Status:** *Draft*, *Revising* or *Finished*.
- **Language:** English, ગુજરાતી (Gujarati) or हिन्दी (Hindi). This sets the right fonts, spellcheck and screen-reader voice.
- **Tags:** type a tag and press **Enter** or **,**. **Backspace** in an empty tag box removes the last one. Tags are stored in lower case.
- **Keep away from the companion** (under the tags) hides the poem from the companion (see [section 2](#2-companion)).
- **Analysis** (top right) gives a close reading of the poem with an originality score and title ideas (see [section 13](#13-analysis-revisions-and-inspiration)).
- **Ask the companion** (top right) talks about this poem in a side panel (see [section 2](#2-companion)).
- The footer shows the **word and line count** (paragraphs for prose), the **Export** options (see [section 8](#8-exporting-and-printing)), **Design an image** (see [section 14](#14-design-studio)), **Plan a post** (see [section 15](#15-publishing-manager-and-content-calendar)) and **Move to trash**.
- **Collections:** below the footer you can see which collections the poem is in and add it to another (see [section 7](#7-collections)).

## 4. Versions

Open **Versions** in the editor to see the poem's history.

| Kind | When it's made |
| --- | --- |
| **Autosaved** | Automatically while you write, at most every 10 minutes, when the text has changed. |
| **Saved** | When you type an optional name (such as "sent to workshop") at the top of the panel and click **Save**. |
| **Before restore** | Just before you restore an older version, so restoring is never destructive. |
| **Before the companion's edit** | Just before you apply a revision the companion proposed. |
| **From another tab or device** | When two places edited the poem at once; the other copy is kept here (see [section 10](#10-working-offline-and-on-more-than-one-device)). |

Click a version to read it, then **Restore this version** to make it the current text.

## 5. Poetry Library

**Where:** *Create → Poetry Library*.

- **Search** finds words in titles and lines, in any script.
- **Filter** by kind (poems, stories, letters, essays), status and tag.
- **Sort** by *Recently edited*, *Date written* or *Title*. *Date written* uses the original date for poems imported from Diaro.
- Each card shows the title, the first lines, the kind (for anything other than a poem), the status, the tags, when it was written and its word count.
- Filters live in the address bar, so a filtered view survives a reload and can be bookmarked.
- **Import** and **Export all** are at the top (see sections [8](#8-exporting-and-printing) and [9](#9-importing-from-diaro)).

## 6. Trash

**Move to trash** in the editor hides a poem from the library without deleting it.

- **Library → Trash** lists trashed poems. Open one to **Restore** it or **Delete forever**.
- *Delete forever* removes the poem and all its versions, and takes it out of every collection. It can't be undone.
- A trashed poem stays in its collections, crossed out and marked *In trash*, but is left out of manuscripts. Restoring it brings it back.

## 7. Collections

**Where:** *Create → Collections*. A collection is a chapbook, manuscript or any group of poems in an order you choose.

- **New collection** creates one and opens it. Give it a title and an optional description. Changes save automatically.
- **Sections:** a collection starts with one section; **Add section** adds more. Name a section by typing in its title. Use **↑/↓** to reorder sections and **✕** to remove one; its poems move into the section above, so nothing is lost.
- **Add poems** opens a search panel next to the collection, newest poems first. Choose which section to add to, then click **Add**. Poems already in the collection show *Added*. A poem can be in many collections but only once in each.
- **Ordering poems:** **↑/↓** moves a poem; at the top or bottom of a section it moves into the neighbouring section. With more than one section, the dropdown on each poem sends it straight to another section.
- **✕** on a poem removes it from the collection only; it stays in your library.
- **From the poem editor:** use *Add to collection…* below the footer.
- **Delete collection** (at the bottom) deletes only the collection, never its poems.

## 8. Exporting and printing

Your poems are always yours to take elsewhere.

| What | Where | Formats |
| --- | --- | --- |
| One poem | Editor footer → **Export** | Text, Markdown, PDF / Print |
| Whole library | Library → **Export all** | A `.zip` of Markdown files, one per poem, named `2023-07-26 title.md`; the trash is left out |
| A collection as a manuscript | Collection → bottom of the page | Markdown, Text, **Preview manuscript / PDF** |

- **Text** is the title, a blank line, then the poem exactly as written.
- **Markdown** starts with a header block (title, date written, status, language, tags) and keeps every line and stanza break. Lines starting with `-`, `#` or `1.` are escaped so they don't turn into lists or headings.
- **PDF:** the print view opens in a new tab; click **Print or save as PDF** and choose *Save as PDF* as the printer. Gujarati and Hindi come out correctly because the browser does the typesetting.
- **Manuscript preview** looks like a book: a title page, contents, then the poems in order. When printed, each section title and each poem starts on a new page.
- Dates in exports use your computer's time zone, so they match what the app shows.

## 9. Importing from Diaro

**Where:** *Library → Import*.

1. In Diaro, make an **unencrypted** backup (`.zip`). Encrypted `.denc` backups can't be read.
2. Choose the file in Verse Studio. You'll see a preview: which entries will be imported, which are skipped and why, and which were imported before.
3. Click **Import N poems**.

What happens to each entry:

- Its Diaro date becomes the poem's *date written*.
- Diaro tags and the folder become tags (the tags "poem", "poems" and "poetry" are dropped).
- Entries tagged *posted* become **Finished**; everything else is a **Draft**.
- The language is detected from the script (Gujarati, Hindi or English).
- **Skipped:** empty entries, archived entries, and long prose (paragraphs rather than lines).
- **Never duplicated:** each poem remembers its Diaro entry, so you can import a newer backup at any time and only new entries are added. This holds even for poems you've edited or trashed since.

## 10. Working offline and on more than one device

Every save carries the version the page started from, so two places can never silently overwrite each other.

- **A poem edited in two places:** if you're not typing, the newer text simply appears in the editor. If you are, saving stops with *Not saved* and offers **Load the latest version**; the text you had is kept as a *From another tab or device* version, so nothing is lost.
- **A collection edited in two places** (for example, a poem added from the editor while the collection is open in another tab): if you're not editing it, the change simply appears. If you are, the collection stops saving and asks you to **Reload collection**; changes made there since its last save are lost on reload.

### Writing offline

You can keep working when the connection drops (a train, a café, a laptop waking from sleep), and you can open Verse Studio without one, as long as you've used it online in this browser before:

- **Write and edit poems.** Everything saves in this browser straight away.
- **Start new poems and collections.** They get their proper address once they reach the server; the editor stays open while that happens.
- **Organise:** change status, language and tags, move poems to the trash and back, build and reorder collections, add poems to collections.
- **Search and browse the library**, including the trash.

When the connection returns, your changes are sent in the order you made them. Opening a poem or collection, or switching back to the Verse Studio window, also fetches the latest from the server straight away; otherwise changes from other devices arrive within about 30 seconds. If someone (you, on another device) changed the same poem meanwhile, the newer text wins and yours is kept in Versions as *From another tab or device*; the editor tells you when this happens.

**These need a connection**, and are greyed out while you're offline (hover for *Needs a connection*): version history, exports and PDF/print, Delete forever, deleting a collection (unless it was made offline and never synced), Export all, and importing from Diaro. A poem that has never been on this device (for example, one written elsewhere a moment ago) can't be opened offline.

**Opening without a connection.** After you've signed in online once, this browser keeps the app itself (not your poems: those live in the browser's own storage, as above), so typing the address or reopening a closed tab works offline. The studio opens on this browser's copy without asking the server who you are; once the connection returns it checks your session, and if it has expired you're asked to sign in again (changes waiting to sync are kept). Pages you've never opened on this device, such as the planned screens, say they aren't available offline. Signing out still removes your poems from this browser.

### Sync status

At the bottom of the sidebar, above your name, a small light shows whether everything has reached the server (on a phone, the light sits beside *Menu*, and the message is inside the menu):

| Light | Message | Meaning |
| --- | --- | --- |
| Green | *All changes synced* | Everything is on the server. Hover to see when it last synced. |
| Amber | *Syncing…* or *N changes waiting* | Changes are on their way. |
| Red | *Offline · N changes waiting* | No connection. Your changes are kept in this browser and sent when you're back online. |
| Red | *Can't reach the server, retrying* | The server didn't answer; it tries again after 2 seconds, then waits longer each time (up to a minute). |
| Red | *Sign in again to sync* | Your session ended. Sign in and syncing carries on; nothing waiting is lost. |

**Sync now** tries straight away. Syncing also happens on its own: when the app opens, shortly after each change, when the connection comes back, and every 30 seconds.

Verse Studio keeps a copy of your poems and collections in this browser so it can work offline. **Sign out** removes that copy; if changes are still waiting, you're asked first, because signing out would lose them.

## 11. Appearance

Open **Settings → Preferences** to choose how Verse Studio looks (the companion's settings are on the same page, see [section 2](#2-companion)):

| Theme | Look |
| --- | --- |
| **Match my device** (default) | Paper by day, Ink when your device is in dark mode |
| **Paper** | Warm white, the original look |
| **Linen** | Soft cream with dusty rose, an editorial feel |
| **Sage** | Quiet green-grey, calm for long sessions |
| **Sepia** | Old-page amber, gentle on the eyes |
| **Ink** | Dark and warm, for writing at night |
| **Midnight** | Deep blue-black with moonlit blue |

The change is instant, and other open tabs switch too. Each device keeps its own choice (your laptop can be Sepia while your phone matches its dark mode), and it works offline. Every theme keeps text at a comfortable contrast. Printed poems and manuscripts are always black on white.

## 12. Memory

**Where:** *Settings → Memory*. Needs a connection.

The companion can remember a few things about you and your work, so you don't have to repeat them: that you want blunt feedback on line breaks, that you're putting together a monsoon chapbook, that you write in Gujarati and English. **It only remembers what you approve**, and everything it remembers is on this page.

**Memories**

- Each memory is one short sentence (up to 300 characters) of one kind: **About me**, **Preferences**, **Projects** or **Style**. You can keep up to 200.
- **Add** one at the top of *Remembered*: choose the kind, type it, press **Enter**.
- **Edit** or **Delete** any memory from its row. Memories the companion suggested are marked *suggested by the companion*.
- The companion knows every remembered memory in every conversation, wherever you start it. It uses them quietly rather than reciting them, and what you say in the moment wins over a memory.

**Suggestions**

When you tell the companion something lasting about yourself, your preferences or your projects, it may suggest remembering it. The suggestion appears under its reply:

- **Remember** keeps it (choose **Edit** first to change the words).
- **Dismiss** throws it away, and the companion won't suggest the same thing again.
- Doing nothing leaves it waiting; it's also listed on the Memory page under *Suggested by the companion*.

It never suggests conclusions drawn from your poems (a poem's speaker isn't you), or sensitive things like health or relationships unless you ask it to remember them. To make it forget something, delete it on the Memory page.

**Use memories**

Untick **Use memories** to stop sharing your memories with the companion. They're kept, and it won't suggest new ones, until you tick it again.

**Finding poems by meaning**

The companion can find your poems by what they're about, not only by their words, and across languages: ask for *poems about leaving home* or *which of my poems is this one closest to?* To do this, each poem is sent to OpenAI once to be "understood" (turned into numbers that capture its meaning), and again when you change its title, tags or lines. The Memory page shows how many poems are ready and how many new or changed ones are waiting; they're picked up within a minute or two.

- Poems kept away from the companion, and poems in the trash, are never sent, and anything stored for them is removed.
- It runs only while the companion is on. Understanding a few hundred poems costs well under one US cent, counted in the month's companion usage.

**Your memory data**

- **Download memories** saves them as a file (`verse-studio-memories.json`).
- **Forget everything** deletes every memory and suggestion, and what was stored to find your poems by meaning, after asking you to confirm. It can't be undone. Your poems and conversations aren't touched. (Meaning search rebuilds itself from your poems while the companion is on.)

## 13. Analysis, revisions and Inspiration

All of these need a connection and the companion switched on, and count toward its monthly budget. Poems kept away from the companion can't be analysed, revised or used for prompts.

**Analysis**

In the poem editor, click **Analysis** (top right). The first time, click **Analyse this poem**; it takes up to half a minute. You get:

- what the poem does, in two or three sentences;
- **Originality** as a score out of 10, with the reason. The score follows a fixed scale (1–2 clichéd throughout, 5–6 competent with some fresh choices, 9–10 surprising and fully its own), and the reading is done before the score is given, so scores use the whole range rather than settling around 6;
- the **strongest line** and why, and notes on its **imagery**, **sound**, **form** and **tone**, each tied to lines from the poem;
- up to three light-touch things **to work on**;
- three **title ideas**: **Use** puts one in the title box (Versions still has the old one).

A story, letter or essay gets the same reading in its own terms: *Imagery and detail*, *Voice and rhythm* and *Structure* for a story; *Detail*, *Voice and address* and *Shape* for a letter; *Examples and images*, *Voice and style* and *Structure* for an essay.

Every quote is checked against your poem; anything the companion "quoted" that isn't really there is left out. The analysis is kept: opening the panel again shows it at no cost. Once you change the poem's title, lines or kind, the panel says so and offers **Analyse again**. An analysis uses the companion's deeper model and costs about one US cent (more for a long poem). Like a score from a friend, it's an opinion, not a measurement.

**Revisions you apply**

Ask the companion to edit, tighten, shorten, fix or rewrite a poem (or say yes to edits it suggested), and it **proposes** a revised version. The proposal appears under its reply:

- the changes marked line by line: in a reworded line, only the words that changed are marked (old words struck through, new ones highlighted); whole lines added or removed are marked the same way; and a new title, if you asked for one;
- a note on what changed;
- **Apply** replaces the poem's title and text with the proposal. The text it replaced is kept in Versions as *Before the companion's edit*, so you can always go back. In the editor's panel, the editor shows the new text straight away.
- **Dismiss** throws it away. Doing nothing leaves it waiting in the conversation.

If you've edited the poem since the proposal was made, the card says so: applying would replace your newer text (which is still kept in Versions). Ask again for a proposal based on your latest text if you'd rather. A newer proposal for the same poem in the same conversation replaces the older one. The companion never changes a poem by itself.

**Translations and new poems**

In a poem's companion panel, **Translate into English**, **Gujarati** or **Hindi** (the poem's own language is left out) asks for a translation. Translations, variations and drafts you ask for are proposed as **new poems**, never as replacements: **Save as a new poem** adds it to your library as a draft in the right language, and links to it. The original stays exactly as it was. **Propose a tighter version** is another one-click request in the panel.

**Inspiration**

**Where:** *Create → Inspiration*.

**Give me prompts** asks for six writing prompts drawn from your own poems: two or three themes you keep returning to, approached from a new angle; a form that might suit you; a draft worth another look; and one wildcard. If you write in more than one language, some prompts are in each. They're based on your recent poems, older drafts, tags and languages, and what you've asked the companion to remember.

- **Start writing** opens a new poem with the prompt shown above it; **Dismiss** hides the prompt (it isn't saved in the poem).
- **Open the poem** (on a *Revisit* prompt) opens the draft it suggests returning to.
- **New prompts** makes a fresh set. The last set stays on the page, so coming back costs nothing. A set costs well under one US cent.

## 14. Design Studio

**Where:** *Create → Design Studio*, or **Design an image** in a poem's footer. Needs a connection (designs are kept on the server; the poem's words come from this browser's copy).

Turn a poem into an image to share: the words set in fonts that have English, Gujarati and Hindi, in your colours and signature, the same on every device.

**Starting a design**

- **New design** on the Design Studio page: find a poem and choose it. Or click **Design an image** at the bottom of a poem's editor.
- A new design takes the template and font from your brand kit, and the poem's title as its name.
- *Your designs* shows every design with a small preview; click one to open it.

**The editor**

The preview on the left is exactly what you'll download. Everything saves a moment after you change it.

- **Format:** Square (1080 × 1080), Portrait (1080 × 1350, the tallest a feed shows), Story (1080 × 1920) or Landscape (1600 × 900).
- **Carousel** (under Format) spreads the text over several slides for one Instagram post, which readers swipe through. Good for long poems and for stories, letters and essays. Each slide holds as much as fits at a readable size: whole stanzas or paragraphs stay together where they fit, and a stanza too long for one slide is split by lines, a paragraph by sentences. The title is on the first slide, and every slide is numbered beside your signature (*— Kishan · 2/5*). All slides share the design's look and picture. **‹ ›** under the preview steps through them. Instagram takes at most 20; if the text needs more, the editor says so. Use Square or Portrait for carousels.
- **Template:** Paper, Minimal, Night, Bold, Frame or Dusk set everything at once; change anything afterwards.
- **Text:** the font (Serif, Sans, Display or Hand), left or centred, text size and line spacing.
- **Background picture:** **Paint a background** has a picture made for this design by Google's Gemini image model. The companion reads the piece and writes a description of one visual idea from it (a medium, palette, light and composition, with a calm area in the middle for the words); only that description goes to Google, never your words. Add an **Idea** if you have one in mind (*paper boats in a gutter*), and tap a **style** to choose the look: *Watercolour*, *Film photo*, *Ink wash*, *Risograph*, *Paper cut* or *Oil paint* (tap it again to let the companion choose). It takes up to half a minute, and the text colour is switched to near-white or near-black, whichever reads better on the picture. **Shade** lays a dark (or light) veil over the picture so the words stand out; raise it if the text is hard to read. **Paint another** replaces the picture, **Remove picture** goes back to your colours. A picture is painted for the design's shape: after changing the format, the old one is cropped to fit, so paint another for the best result. Each picture costs about US$0.03 from the companion's monthly budget, needs a connection and the companion switched on, and isn't offered for pieces kept away from the companion. It only appears if the server has a Gemini key. Gemini makes pictures only for keys with billing turned on: with a free-tier key, the editor says so instead of painting, and nothing is charged.
- **Use your photo** puts one of your own photos behind the text instead. It needs no companion and no Gemini key, costs nothing, and works for every piece, including those kept away from the companion. Your browser shrinks the photo (to 1920 pixels on its long side) and removes its camera and location details before it's uploaded. Text colour and **Shade** are set for readability just as for a painted picture. A new photo or painted picture replaces the old one. JPEG and PNG work everywhere; if your browser can't open a photo (some iPhone HEIC files), the editor says so: save it as a JPEG first.
- **Colours:** background (tick **Gradient** for two colours, top to bottom; shown while a picture loads, or if it can't), text and accent (title, signature and frame). Your brand colours appear as round swatches beside each colour. If the text would be hard to read on the background, a warning says so.
- **Extras:** a line or double frame, and whether to show the title and your signature.
- **Lines:** the **whole poem**, or **chosen lines**: tick the ones you want; a gap between ticked lines becomes a stanza break. With the whole poem, the design follows your later edits to it. For prose each line is a paragraph: pick one or two short ones, as a long paragraph won't fit an image.
- **Download PNG** saves the image at full size (**Download slides** for a carousel: one file per slide, numbered in order; your browser may ask once to allow several downloads). **Plan a post** starts an Instagram post with this design as its image (see [section 15](#15-publishing-manager-and-content-calendar)).
- **Duplicate** makes a copy to try a variation (with its own copy of the picture); **Delete design** removes it (the poem isn't touched).

The text is sized to fit: a line too wide makes the text smaller, then wraps (indented when left-aligned). If even the smallest size doesn't fit, the editor says so: choose fewer lines, smaller text, or a taller format.

**Suggest a design**

**Suggest a design** asks the companion to pick the 2 to 8 lines that stand best on their own (for a story, letter or essay: one to three short paragraphs, up to about 90 words), and a template, font and colours that suit the poem's mood. It applies them straight away, with a sentence on why; change anything you like. It always keeps the text readable on the background. It costs well under one US cent and isn't offered for poems kept away from the companion.

**Brand kit**

At the bottom of the Design Studio page:

- **Signature:** your name or handle (up to 60 characters), shown at the bottom of designs with *Show the signature* ticked.
- **Colours:** up to six, offered beside every colour in the editor.
- **Font** and **template for new designs**.

Click **Save brand kit** to keep the changes.

The fonts are part of Verse Studio itself: designing doesn't contact Google or any other font service.

## 15. Publishing Manager and Content Calendar

**Where:** *Publish → Publishing Manager*, **Plan a post** in a poem's footer or in a design, and *Publish → Content Calendar*. Needs a connection (posts are kept on the server; the poem's words come from this browser's copy).

Prepare your Instagram posts here: an image from the Design Studio, a caption and hashtags, approved by you and given a date. Verse Studio never posts for you and never asks for your Instagram account: when a post is due, it hands you the image and caption, you post them, and you mark it posted.

**Starting a post**

- **New post** on the Publishing Manager page: choose a poem.
- **Plan a post** at the bottom of a poem's editor, or beside *Download PNG* in a design (that design becomes the post's image).

**The post editor**

- **Image:** choose one of the poem's designs, or **Make a new design**. **Edit this design** opens it. The preview shows the image as it will be posted.
- **Kind:** *Feed post* or *Story*. A story needs a design in the Story format, and a feed post can't use one; a warning says so if they don't match.
- **Caption:** what you'd like to say with the image. **Hashtags:** type them (with or without #) and press space, comma or Enter; paste several at once if you like. They can have letters, numbers and underscores in any script (#ગુજરાતીકવિતા works); anything else is left out with a note. Click × on a hashtag to remove it.
- The counter shows the caption and hashtags together, as Instagram counts them: at most **2,200 characters** and **30 hashtags**.
- **Suggest a caption** asks the companion for a caption in the poem's language and 8 to 15 hashtags (fewer for a story). It knows which lines your image shows. The suggestion appears below the button: **Use this** puts it in the caption and hashtags (replacing what's there), **Dismiss** throws it away, **Suggest another** asks again. It costs well under one US cent and isn't offered for poems kept away from the companion.
- **Alt text** describes the image for people using screen readers; paste it into Instagram's *Accessibility → Write alt text*. **Fill in from the image** writes one from the poem's title and the lines shown. For a carousel there's one box per slide, since Instagram takes alt text for each image: **Fill in from the slides** writes them all (*Slide 2 of 5 of “Monsoon”, text: …*), and **Copy** beside each slide copies it, ready to paste into that image's alt text. If the design later has fewer slides, text for the missing slides is kept but not used.
- **When:** a date and time, in your own time zone. **No date** removes it.
- Everything saves a moment after you change it.

**Draft, Approved, Posted**

- A new post is a **Draft**. **Approve** it when the caption and image are final (it needs both).
- Changing an approved post's image, kind, caption, hashtags or alt text returns it to Draft, so nothing you haven't approved goes out. Changing its date doesn't.
- **Delete post** removes it; the poem and its designs aren't touched.

**Posting**

For a post with an image, **Post now** has everything:

- **Share…** (on most phones): copies the caption, then opens your phone's share sheet with the image (all the slides, in order, for a carousel). Choose Instagram, then paste the caption.
- **Copy caption** copies the caption and hashtags, ready to paste. **Download image** saves the image at full size (**Download slides** for a carousel). **Open Instagram** opens it in a new tab.
- Afterwards, click **Mark as posted**, optionally with the link to the post on Instagram. A posted post can't be changed; **Reopen** returns it to Draft if you need to.
- **Engagement:** a posted post shows boxes for **Likes**, **Comments**, **Saves** and **Accounts reached**. Copy them from the post's insights on Instagram (whole numbers; leave any box empty) and click **Save engagement**; update them whenever you like. Creative Insights uses them to show which posts reached people, and the Publishing Manager shows the likes beside posted posts.

**The Publishing Manager page** lists your posts in groups:

- **Due:** the date has passed and it isn't marked posted (draft or approved).
- **Drafts**, **Scheduled** (approved, with a date, soonest first), **Approved, not scheduled**, and **Posted** (most recent first).

**The Content Calendar** shows a month of posts, each on its day with its time and poem, coloured by where it is: amber for due, plain for drafts, accent for approved, green for posted. Today's date is highlighted.

- **← Previous**, **Today** and **Next →** move between months.
- Click a post to open it. Click **+** on a day to plan a post on it: choose a poem, and the post is created for 6 pm that day (change the time in the post).
- On a phone, the month is a list of the days that have posts, with **Plan a post today** at the top.
- Posts without a date aren't on the calendar; find them in the Publishing Manager.

If you delete a design, posts that used it lose their image and approved ones return to Draft. Deleting a poem for good deletes its posts.

## 16. Creative Insights

**Creative Insights** (under *Discover* in the sidebar) shows your writing back to you: when and how much you write, what you return to, how collections and posts are doing, and a few things worth noticing. It's worked out fresh from your library each time you open it, so it needs a connection. Poems in the trash don't count. Days, weeks and times of day are in your browser's time zone.

- **Noticed:** up to five short observations, the most useful first, each with a link where it helps. For example: a post due to go out, a few weeks since you last wrote, a draft untouched for months, a post that reached people much more than the others, a streak, a collection nearly finished, a theme you keep coming back to, nothing planned to post next week, the time you usually write, and posted posts still missing their likes. These follow fixed rules on your own data; no AI is involved.
- **Ask the companion about this month:** a few warm sentences from the companion on your last 30 days. It sees that month's numbers, tags and poem titles, never the poems themselves, and nothing about poems marked *Keep away from the companion*. The reflection isn't saved; click **Ask again** for another. It's unavailable while the companion is off.
- **At a glance:** poems (finished, revising, drafts), words, languages, collections, posts posted, and days you wrote this year.
- **Activity:** a square for each day of the last year, darker on days you wrote more (poems started, poems edited and versions saved), with your current and longest run of days in a row. Today doesn't break a streak before you've written. Hover a square for its date and count.
- **Poems by month:** the last 12 months, as bars.
- **When you write:** a grid of weekdays by night (midnight–6 am), morning, afternoon and evening, counting the poems you started in the last year.
- **Languages** and **Themes:** poems and words per language; your 15 most used tags, with **↑ rising** on those you've used more in the last three months than the three before. Click a tag to see its poems in the library.
- **Collections:** how many of each collection's poems are finished, revising or drafts.
- **Publishing:** what you've posted, the posts that reached people most (from the likes, comments and saves you entered on each posted post, see section 15) and, once there's enough to compare, average likes by language and by feed or story.
- **Timeline:** milestones, newest first: your first poem, every 50th, the first in each language, the longest, each collection started and your first post.

Screen readers get each chart as a table or a sentence.

## 17. Privacy and your data

- Everything is stored in your own MongoDB database. Nothing is shared or published unless you export it.
- The browser only talks to the app's own address; your session cookie can't be read by scripts, and every change is protected against cross-site requests.
- An audit log records actions such as sign-ins, imports, exports and deletions, never the text of your poems.
- **The companion** sends what it looks up for an answer (poem titles and text, tags, collection outlines) to OpenAI, without asking OpenAI to store it. Poems marked *Keep away from the companion* are never sent, and you can switch the companion off entirely in Settings. Conversations are kept in your database until you delete them. The server records how many tokens each answer used and its estimated cost, never the text.
- **Memory:** your remembered memories are sent to OpenAI with each message while *Use memories* is on. To find poems by meaning, each poem's title, tags and lines are sent to OpenAI's embedding service, and the resulting numbers are stored in your database. Kept-away and trashed poems are never sent. The audit log records memory changes by kind, never their words.
- **Analysis, revisions and prompts** send the poem (or, for prompts, your recent poems' titles and opening lines, tags and remembered memories) to OpenAI in the same way. Analyses, proposals and the last few sets of prompts are kept in your database; a conversation's proposals are deleted with it.
- **Designs** store how a design looks and which line numbers it shows, not the poem's words; images are made in your browser and downloaded straight to your device. *Suggest a design* sends the poem's lines to OpenAI like any companion request. *Paint a background* sends the lines shown in the design to OpenAI, which writes a picture description; only that description goes to Google Gemini, which returns the picture (Google adds its invisible SynthID watermark to every generated image). Pictures (painted ones and your own photos) are kept in your database and deleted with their design or poem. Your photos never go to Google or OpenAI.
- **Creative Insights** is worked out on your server and not stored. *Ask the companion about this month* sends that month's numbers, tags and the titles of poems not kept away to OpenAI like any companion request, never poem text; the reflection isn't saved.
- **Posts** are kept in your database with their captions, hashtags and dates; Verse Studio never connects to Instagram or posts anything. *Suggest a caption* sends the poem to OpenAI like any companion request.
- For offline use, this browser keeps a copy of your poems and collections (unencrypted, like any website's stored data). Signing out deletes it; signing in with a different account on the same browser starts with an empty copy.

## 18. Coming next

| Phase | What it adds |
| --- | --- |
| 10 | iOS app |
