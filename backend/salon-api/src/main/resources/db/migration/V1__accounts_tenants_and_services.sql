-- Request identity, set per transaction by the API. Unset means NULL, which matches no rows.
CREATE FUNCTION app_tenant_id() RETURNS uuid LANGUAGE sql STABLE
    AS $$ SELECT nullif(current_setting('app.tenant_id', true), '')::uuid $$;
CREATE FUNCTION app_user_id() RETURNS uuid LANGUAGE sql STABLE
    AS $$ SELECT nullif(current_setting('app.user_id', true), '')::uuid $$;

-- Global identity: not tenant-owned.
CREATE TABLE users (
    id            uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    full_name     varchar(120) NOT NULL,
    email         varchar(254) NOT NULL UNIQUE CHECK (email = lower(email)),
    password_hash varchar(100) NOT NULL,
    status        varchar(20)  NOT NULL CHECK (status IN ('ACTIVE', 'SUSPENDED')),
    created_at    timestamptz  NOT NULL DEFAULT now(),
    updated_at    timestamptz  NOT NULL DEFAULT now()
);

CREATE TABLE tenants (
    id         uuid PRIMARY KEY,
    name       varchar(120) NOT NULL,
    slug       varchar(80)  NOT NULL UNIQUE CHECK (slug ~ '^[a-z0-9]+(-[a-z0-9]+)*$'),
    status     varchar(20)  NOT NULL CHECK (status IN ('ACTIVE', 'SUSPENDED')),
    currency   varchar(3)   NOT NULL CHECK (currency ~ '^[A-Z]{3}$'),
    created_at timestamptz  NOT NULL DEFAULT now(),
    updated_at timestamptz  NOT NULL DEFAULT now()
);

CREATE TABLE refresh_tokens (
    id               uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id          uuid        NOT NULL REFERENCES users (id),
    family_id        uuid        NOT NULL,
    active_tenant_id uuid REFERENCES tenants (id),
    token_hash       varchar(64) NOT NULL UNIQUE,
    expires_at       timestamptz NOT NULL,
    used_at          timestamptz,
    revoked_at       timestamptz,
    created_at       timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX refresh_tokens_family_idx ON refresh_tokens (family_id);
CREATE INDEX refresh_tokens_user_idx ON refresh_tokens (user_id);

CREATE TABLE tenant_memberships (
    id         uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id  uuid        NOT NULL REFERENCES tenants (id),
    user_id    uuid        NOT NULL REFERENCES users (id),
    status     varchar(20) NOT NULL CHECK (status IN ('ACTIVE', 'SUSPENDED')),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (tenant_id, user_id),
    UNIQUE (tenant_id, id)
);
CREATE INDEX tenant_memberships_user_idx ON tenant_memberships (user_id);

CREATE TABLE membership_roles (
    id            uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id     uuid        NOT NULL,
    membership_id uuid        NOT NULL,
    role          varchar(30) NOT NULL CHECK (role IN ('SALON_OWNER', 'SALON_MANAGER', 'EMPLOYEE')),
    UNIQUE (membership_id, role),
    FOREIGN KEY (tenant_id, membership_id) REFERENCES tenant_memberships (tenant_id, id)
);

CREATE TABLE services (
    id               uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id        uuid           NOT NULL REFERENCES tenants (id),
    name             varchar(120)   NOT NULL,
    description      varchar(1000),
    duration_minutes integer        NOT NULL CHECK (duration_minutes BETWEEN 5 AND 1440),
    price            numeric(12, 2) NOT NULL CHECK (price >= 0),
    currency         varchar(3)     NOT NULL CHECK (currency ~ '^[A-Z]{3}$'),
    status           varchar(20)    NOT NULL CHECK (status IN ('ACTIVE', 'INACTIVE')),
    created_at       timestamptz    NOT NULL DEFAULT now(),
    updated_at       timestamptz    NOT NULL DEFAULT now(),
    UNIQUE (tenant_id, id)
);
CREATE INDEX services_tenant_name_idx ON services (tenant_id, name);

-- Tenant isolation. FORCE applies the policies to the table owner as well.
ALTER TABLE tenants            ENABLE ROW LEVEL SECURITY;
ALTER TABLE tenants            FORCE ROW LEVEL SECURITY;
ALTER TABLE tenant_memberships ENABLE ROW LEVEL SECURITY;
ALTER TABLE tenant_memberships FORCE ROW LEVEL SECURITY;
ALTER TABLE membership_roles   ENABLE ROW LEVEL SECURITY;
ALTER TABLE membership_roles   FORCE ROW LEVEL SECURITY;
ALTER TABLE services           ENABLE ROW LEVEL SECURITY;
ALTER TABLE services           FORCE ROW LEVEL SECURITY;

CREATE POLICY tenant_scope ON tenants
    USING (id = app_tenant_id()) WITH CHECK (id = app_tenant_id());
CREATE POLICY tenant_scope ON tenant_memberships
    USING (tenant_id = app_tenant_id()) WITH CHECK (tenant_id = app_tenant_id());
CREATE POLICY tenant_scope ON membership_roles
    USING (tenant_id = app_tenant_id()) WITH CHECK (tenant_id = app_tenant_id());
CREATE POLICY tenant_scope ON services
    USING (tenant_id = app_tenant_id()) WITH CHECK (tenant_id = app_tenant_id());

-- A signed-in user may read their own memberships, so they can choose a tenant.
CREATE POLICY own_memberships ON tenant_memberships FOR SELECT
    USING (user_id = app_user_id());
CREATE POLICY own_tenants ON tenants FOR SELECT
    USING (EXISTS (SELECT 1 FROM tenant_memberships m
                   WHERE m.tenant_id = tenants.id AND m.user_id = app_user_id()));
CREATE POLICY own_roles ON membership_roles FOR SELECT
    USING (EXISTS (SELECT 1 FROM tenant_memberships m
                   WHERE m.id = membership_roles.membership_id AND m.user_id = app_user_id()));

-- The API role gets no DELETE: records are deactivated or revoked.
GRANT USAGE ON SCHEMA public TO ${app_role};
GRANT SELECT, INSERT, UPDATE ON
    users, tenants, refresh_tokens, tenant_memberships, membership_roles, services TO ${app_role};
