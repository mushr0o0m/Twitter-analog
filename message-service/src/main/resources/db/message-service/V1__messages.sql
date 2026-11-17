CREATE TABLE messages (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    author_id  BIGINT NOT NULL CHECK (author_id > 0),
    text       VARCHAR(5000) NOT NULL CHECK (btrim(text) <> ''),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX messages_by_author ON messages (author_id, id DESC);

CREATE TABLE subscriptions (
    subscriber_id BIGINT NOT NULL CHECK (subscriber_id > 0),
    author_id     BIGINT NOT NULL CHECK (author_id > 0),
    PRIMARY KEY (subscriber_id, author_id),
    CHECK (subscriber_id <> author_id)
);

CREATE INDEX subscriptions_by_author ON subscriptions (author_id, subscriber_id);
