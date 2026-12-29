CREATE TABLE member (
    id            bigint PRIMARY KEY,
    login_id      text NOT NULL CONSTRAINT uq_member_login_id UNIQUE,
    name          text NOT NULL,
    role          text NOT NULL CONSTRAINT ck_member_role CHECK (role IN ('MEMBER', 'ADMIN')),
    password_hash text NOT NULL
);

CREATE SEQUENCE member_id_seq OWNED BY member.id;
