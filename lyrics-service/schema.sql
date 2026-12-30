-- Lyrics listeners shared, one row per song and uploader. `song`: the YouTube video's id.
CREATE TABLE IF NOT EXISTS lyrics (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  song TEXT NOT NULL,
  text TEXT NOT NULL,
  hash TEXT NOT NULL,
  owner TEXT NOT NULL,
  title TEXT NOT NULL DEFAULT '',
  artist TEXT NOT NULL DEFAULT '',
  seconds INTEGER NOT NULL DEFAULT 0,
  created INTEGER NOT NULL,
  reports INTEGER NOT NULL DEFAULT 0,
  UNIQUE (song, owner)
);
-- Who said a song's lyrics are wrong (scrambled, different for every row): one report per person.
CREATE TABLE IF NOT EXISTS reports (lyrics INTEGER NOT NULL, who TEXT NOT NULL, PRIMARY KEY (lyrics, who));
-- Uploads and reports per person and day (scrambled, a new scramble every day; old days are deleted).
CREATE TABLE IF NOT EXISTS uses (who TEXT NOT NULL, day INTEGER NOT NULL, n INTEGER NOT NULL, PRIMARY KEY (who, day));
