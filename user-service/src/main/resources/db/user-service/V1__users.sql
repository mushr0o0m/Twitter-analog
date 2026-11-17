CREATE TABLE users (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    firstname    VARCHAR(100) NOT NULL CHECK (btrim(firstname) <> ''),
    lastname     VARCHAR(100) NOT NULL CHECK (btrim(lastname) <> ''),
    email        VARCHAR(254) NOT NULL UNIQUE,
    phone        VARCHAR(16) UNIQUE CHECK (phone ~ '^\+?[0-9]{10,15}$'),
    password_hash VARCHAR(100) NOT NULL,
    bootstrap_admin BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE UNIQUE INDEX users_single_bootstrap_admin ON users (bootstrap_admin) WHERE bootstrap_admin;

CREATE TABLE roles (
    name VARCHAR(32) PRIMARY KEY
);

INSERT INTO roles (name) VALUES ('guest'), ('subscriber'), ('producer'), ('admin');

CREATE TABLE user_roles (
    user_id BIGINT NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    role_name VARCHAR(32) NOT NULL REFERENCES roles (name),
    PRIMARY KEY (user_id, role_name)
);

CREATE INDEX user_roles_by_role ON user_roles (role_name, user_id);
