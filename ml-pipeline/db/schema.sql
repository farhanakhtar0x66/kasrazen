-- Kasrazen foods.db: read-only reference data. Per-100 g values; the app never writes here.
PRAGMA user_version = 1;
CREATE TABLE pack (id TEXT PRIMARY KEY, name TEXT NOT NULL, version TEXT, source TEXT, licence TEXT, rows INTEGER);
CREATE TABLE food (
  id       INTEGER PRIMARY KEY,
  pack     TEXT NOT NULL,
  src_id   TEXT,
  name     TEXT NOT NULL,
  kind     TEXT NOT NULL,          -- ingredient | dish | packaged
  prep     TEXT,                   -- grilled|boiled|fried|curry|raw|baked|steamed|other
  kcal REAL NOT NULL, protein REAL NOT NULL, carbs REAL NOT NULL, fat REAL NOT NULL,
  fiber REAL, sugar REAL, sodium REAL,   -- sodium in mg
  quality  INTEGER NOT NULL,       -- 3 lab, 2 survey/recipe, 1 label or estimate
  rank     REAL NOT NULL DEFAULT 0 -- how common; breaks search ties (Indian staples high)
);
CREATE TABLE portion (food INTEGER NOT NULL, label TEXT NOT NULL, grams REAL NOT NULL, main INTEGER NOT NULL DEFAULT 0);
CREATE INDEX portion_food ON portion(food);
CREATE TABLE barcode (code TEXT PRIMARY KEY, food INTEGER NOT NULL, brand TEXT, serving_g REAL);
CREATE TABLE combo (id INTEGER PRIMARY KEY, name TEXT NOT NULL, aliases TEXT);
CREATE TABLE combo_item (combo INTEGER NOT NULL, food INTEGER NOT NULL, grams REAL NOT NULL, label TEXT);
-- Words folded to one spelling before indexing and before searching: rajmah→rajma, curd→dahi, chawal→rice.
CREATE TABLE synonym (word TEXT PRIMARY KEY, canon TEXT NOT NULL);
-- terms = name + aliases, folded through synonym. External content: rowid = food.id (negative for combos).
CREATE VIRTUAL TABLE food_fts USING fts5(terms, tokenize = 'unicode61 remove_diacritics 2');
CREATE VIRTUAL TABLE food_tri USING fts5(terms, tokenize = 'trigram');
