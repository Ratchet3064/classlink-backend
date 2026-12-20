-- Milestone feat/auth-tenancy: institutes (tenants) and their users.

-- One row per institute. This table is NOT tenant-scoped: it is the list of tenants.
CREATE TABLE institute (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    slug       VARCHAR(40)  NOT NULL,              -- subdomain: royal -> royal.class.asell.me
    name       VARCHAR(120) NOT NULL,
    address    VARCHAR(255) NULL,
    phone      VARCHAR(30)  NULL,
    show_rank  BOOLEAN      NOT NULL DEFAULT FALSE, -- may students see their rank in a class?
    active     BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uq_institute_slug UNIQUE (slug)
);

-- Every person who can log in. Tenant-scoped by institute_id.
CREATE TABLE app_user (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    institute_id  BIGINT       NOT NULL,
    email         VARCHAR(160) NOT NULL,           -- stored lowercase
    password_hash VARCHAR(100) NOT NULL,           -- BCrypt
    full_name     VARCHAR(120) NOT NULL,
    phone         VARCHAR(30)  NULL,
    role          VARCHAR(20)  NOT NULL,           -- OWNER, STAFF, TEACHER, STUDENT, PARENT
    active        BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at    DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    -- The same email may exist in different institutes as separate accounts.
    CONSTRAINT uq_app_user_institute_email UNIQUE (institute_id, email),
    CONSTRAINT fk_app_user_institute FOREIGN KEY (institute_id) REFERENCES institute (id)
);
