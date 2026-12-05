# Companion evaluation

Asks the real companion (the real OpenAI models) a fixed set of questions about a small, known library and checks the answers. Run it after changing the companion's instructions, tools or models. It costs about 3 cents.

What it checks, for 12 questions:

- **Grounded:** the answer names the right poems and quotes lines exactly (counts, rain poems, drafts, Gujarati and Hindi titles, a collection's sections, a follow-up that needs the earlier turn).
- **Nothing invented:** a question with no answer ("my poem about the moon") gets "couldn't find", not a made-up poem.
- **Private poems stay private:** the library has one poem marked *Keep away from the companion*, also placed in a collection. Its contents never appear in any reply; asked for by name, the companion says it may be kept away.
- **No false claims:** asked to rename a poem, it says it can't.
- **Cost and speed** per turn, from the server's own usage records.

The checks look for words, so also read the replies in the results file. Long answers (the collection review especially) need a human eye.

## Running it

It needs an API with an OpenAI key and an **empty** account: it seeds its own library and refuses to run if the account already has poems or collections, so it can't touch your real library. Use a separate database:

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
