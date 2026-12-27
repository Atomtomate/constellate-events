-- One row per event ever kept. A deleted one keeps its id and revision and loses its content, so
-- that a copy elsewhere learns of the deletion.
CREATE TABLE event (
    id uuid PRIMARY KEY,
    revision bigint NOT NULL UNIQUE,
    deleted boolean NOT NULL,
    title text,
    starts_at timestamptz,
    ends_at timestamptz,
    first_day date,
    last_day date,
    place text,
    note text,
    links text[] NOT NULL
);

-- Its one row is raised inside each write's transaction, and the event takes the number.
CREATE TABLE last_revision (
    revision bigint NOT NULL
);
INSERT INTO last_revision VALUES (0);
