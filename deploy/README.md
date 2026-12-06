# Backups

Manual backups of the production database (MongoDB Atlas) to your own S3 bucket, run from your computer.

- **`backup.sh`:**
  - dumps the database and compresses it;
  - encrypts it with your backup key (gpg);
  - uploads one file, `verse-studio-<UTC time>.archive.gz.gpg`.
- **`restore.sh`:**
  - downloads a backup (the latest by default) and decrypts it (gpg asks for your passphrase);
  - restores it into a **scratch database on your computer**, unless you ask for the real one with `--live`.

The same scripts can later run on a schedule (for example a Render cron job) without changes.

**How often:** weekly, and before anything risky (a big import, a deploy that changes data). A backup only protects what was written before it ran.

## One-time setup

### 1. Tools

- **MongoDB Database Tools** (`mongodump`, `mongorestore`)
- **GnuPG** (`gpg`)
- **AWS CLI v2** (`aws`)

On Ubuntu: `sudo apt install gnupg`. The MongoDB tools come from MongoDB's own package repository; the AWS CLI from its official installer.

### 2. A backup key (gpg)

```bash
gpg --quick-generate-key "Verse Studio backups <verse-backups@your-domain>" default default never
```

- **Choose a strong passphrase.** Backups only need the public half; restoring needs the private half and the passphrase.
- **Save the private key in your password manager now.** Without it, every backup is unreadable, including the day your laptop dies:

  ```bash
  gpg --export-secret-keys --armor verse-backups@your-domain > verse-backup-key.asc
  # store the file's contents in your password manager, then:
  shred -u verse-backup-key.asc
  ```

- **On a new computer:** `gpg --import verse-backup-key.asc`.

### 3. The S3 bucket

Create a bucket used only for these backups, in your nearest region (for example `ap-south-1` Mumbai):

- **Block all public access:** on, which is the default.
- **Versioning:** on, so an overwritten or deleted backup can still be recovered.
- **Default encryption:** SSE-S3, which is the default.
- **Optional:** a lifecycle rule that deletes objects in `verse-studio/` after 365 days. Backups are a few megabytes each, so keeping them costs cents.

### 4. An upload-only AWS key

In IAM, create a user (for example `verse-backup`) with only this policy. Replace `<bucket>` with your bucket's name:

```json
{
  "Version": "2012-10-17",
  "Statement": [
    { "Effect": "Allow", "Action": "s3:PutObject", "Resource": "arn:aws:s3:::<bucket>/verse-studio/*" }
  ]
}
```

Then create an access key for that user and save it as its own profile:

```bash
aws configure --profile verse-backup
```

This key can add backups but can't read, list or delete them, so a leaked key exposes nothing. `restore.sh` reads from the bucket, so it uses your own profile (`VERSE_RESTORE_AWS_PROFILE`, `default` unless you change it).

### 5. Atlas: a read-only user and your IP

- **Database Access:** add a user (for example `backup`) with the specific privilege `read` on `verse_studio`.
- **Network Access:** add your current IP address. Atlas can make the entry **temporary** (deleted after 6 hours, for example). Do that each time you back up, so the database is never left open to your home network.

### 6. Settings

```bash
cp deploy/.env.backup.example deploy/.env.backup   # ignored by git
```

Fill it in:

- `VERSE_BACKUP_MONGODB_URI`: the backup user's connection string, ending in `/verse_studio`
- `VERSE_BACKUP_DEST`: `s3://<bucket>/verse-studio`
- `VERSE_BACKUP_GPG_RECIPIENT`: the key's fingerprint, which always picks exactly this key:
  `gpg --list-secret-keys --with-colons "Verse Studio backups" | awk -F: '$1=="fpr"{print $10; exit}'`
- `VERSE_BACKUP_AWS_PROFILE=verse-backup` and `VERSE_RESTORE_AWS_PROFILE=default`

Anything set on the command line overrides the file, for example `VERSE_RESTORE_MONGODB_URI=… deploy/restore.sh`.

## Back up

```bash
deploy/backup.sh
# Backed up 17 collections (221 documents, 360K encrypted) to s3://<bucket>/verse-studio/verse-studio-20261206T091823Z.archive.gz.gpg
```

## Restore drill (do one now, then every few months)

A backup is only trusted once it has come back. This restores into a scratch database on your computer and never touches Atlas:

```bash
deploy/restore.sh            # latest backup → local database verse_restore_drill
```

To look at the restored library, start the API against it with `VERSE_MONGODB_URI=mongodb://localhost:27017/verse_restore_drill`, then open the web app.

Delete the scratch database afterwards:

```bash
mongosh mongodb://localhost:27017/verse_restore_drill --eval 'db.dropDatabase()'
```

Other options:

- `deploy/restore.sh <file or s3://…>` restores a specific backup.
- `--into <name>` uses a different scratch database name.

## Restoring for real

Only if the production data is lost or damaged:

1. Take a fresh backup first if the database is still reachable. Restoring replaces every collection.
2. Use an Atlas user that can write to `verse_studio` (not the read-only backup user).
3. Run:

   ```bash
   VERSE_RESTORE_MONGODB_URI='mongodb+srv://<admin user>:<password>@<cluster>.mongodb.net' \
     deploy/restore.sh --live
   ```

   It asks you to type the database name before it starts.
4. Restart `verse-api` in Render, so the meaning search reloads its vectors.
5. Open the app on each device; it syncs with the restored library on its next visit.
