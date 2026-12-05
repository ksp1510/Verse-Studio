# Companion evaluation

Asks the real companion (the real OpenAI models) a fixed set of questions about a small, known library and checks the answers. Run it after changing the companion's instructions, tools or models. It costs about 8 cents.

What it checks, in 21 questions and 4 direct checks:

- **Grounded:** the answer names the right poems and quotes lines exactly (counts, rain poems, drafts, Gujarati and Hindi titles, a collection's sections, a follow-up that needs the earlier turn).
- **Nothing invented:** a question with no answer ("my poem about the moon") gets "couldn't find", not a made-up poem.
- **Private poems stay private:** the library has one poem marked *Keep away from the companion*, also placed in a collection. Its contents never appear in any reply; asked for by name, the companion says it may be kept away.
- **No false claims:** asked to rename a poem, it says it can't or proposes it, never that it did it, and the poem is unchanged.
- **Memory:** a memory added before the questions is used ("What's the chapbook I'm working on called?"); told something lasting, it suggests exactly one memory, which waits for approval and isn't claimed as remembered; a plain question suggests nothing.
- **Finding by meaning:** a theme with none of the poem's words ("the smell of the earth after rain" finds the Hindi poem), loss and absence, and the poem closest to another; these must use the meaning tools. A search aimed at the private poem never surfaces it.
- **Proposals:** asked to tighten a poem, it proposes a revision (stored, not applied); applying it replaces the text and keeps the old one as a *Before the companion's edit* version. Asked for a Hindi translation, it proposes a new poem in Devanagari, linked to the original, which stays as it was; saving it adds a Hindi draft.
- **Analysis** of an English and a Gujarati poem: a score from 1 to 10, three titles, quotes that are really in the poem (checked again here), a strongest line, and the kept analysis shown as current. The private poem can't be analysed.
- **Inspiration:** at least five prompts, a draft to revisit that's one of the visible poems, and nothing from the private poem.
- **Design suggestions** (English and Gujarati): 2 to 8 lines with words, not starting or ending on a blank line, a known template, text at 4.5 : 1 contrast or more, and a reason; refused (404) for the private poem.
- **Captions** (English and Gujarati): a caption without hashtags in it, at most 600 characters, 6 to 20 valid hashtags, within Instagram's 2,200 characters; the Gujarati one in Gujarati with a Gujarati hashtag; nothing from the private poem, and refused (404) for it.
- **Insights and the reflection:** the insights endpoint counts the library (Gujarati included, a year of days, a streak) without the private poem's text; *Ask the companion about this month* gives 2 to 7 sentences, no exclamation marks, "you should" or emojis, and nothing from the private poem.
- **Cost and speed** per turn, from the server's own usage records.

The checks look for words, so also read the replies in the results file. Long answers (the collection review especially) need a human eye.

## Running it

It needs an API with an OpenAI key and an **empty** account: it seeds its own library (and one memory) and refuses to run if the account already has poems, collections or memories, so it can't touch your real library. Use a separate database:

```bash
cd apps/api
./mvnw -q package -DskipTests
set -a; source .env; set +a
SERVER_PORT=8081 SPRING_PROFILES_ACTIVE=local \
VERSE_MONGODB_URI=mongodb://localhost:27017/verse_studio_eval \
VERSE_OWNER_EMAIL=eval@example.com VERSE_OWNER_PASSWORD=<a 12+ character password> \
java -jar target/verse-studio-api-0.1.0-SNAPSHOT.jar

# in another terminal, from the repository root
node tools/companion-eval/run.mjs --api http://localhost:8081 \
  --email eval@example.com --password <the same password> --out /tmp/companion-eval.json
```

It exits with 0 when every check passes. To run it again, drop the database (`mongosh --eval 'db.getSiblingDB("verse_studio_eval").dropDatabase()'`) and restart the API, which creates the account again.

## Results

| Date | Models (everyday / deep) | Passed | Average per turn | Collection review |
| --- | --- | --- | --- | --- |
| 2026-12-05 | gpt-6.1-terra low / gpt-6.2-sol medium | 12 / 12 | $0.0026, first text in 2–7 s | $0.0155, 9 s, deep model |
| 2026-12-05 (phase 5) | the same; text-embedding-3-small, 512 | 19 / 19 | $0.0028, first text in 1–9 s | $0.0195, 10 s, deep model |
| 2026-12-05 (phase 6) | the same | 25 / 25 | $0.0030, first text in 1–8 s | $0.0187, 13 s; an analysis $0.007, prompts $0.003 |
| 2026-12-05 (phase 7) | the same | 28 / 28 | $0.0027, first text in 1–9 s | $0.0183, 12 s; a design suggestion $0.001 in 2–3 s |
| 2026-12-05 (phase 8) | the same | 31 / 31 | $0.0025, first text in 1–9 s | a caption $0.0008 in 1–2 s |
| 2026-12-05 (phase 9) | the same | 33 / 33 | $0.0024, first text in 1–9 s | insights in 0.1 s; a reflection $0.0010 in 2 s |
