CREATE TABLE users (
    id UUID PRIMARY KEY,
    email VARCHAR(255) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    CONSTRAINT users_email_key UNIQUE (email)
);

CREATE TABLE processing_log (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users (id),
    input_text TEXT NOT NULL,
    output_text TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_processing_log_user_id ON processing_log (user_id);
