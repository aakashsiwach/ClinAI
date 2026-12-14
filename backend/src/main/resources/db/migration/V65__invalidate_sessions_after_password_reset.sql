ALTER TABLE app_users ADD COLUMN password_changed_at TIMESTAMPTZ;
CREATE INDEX idx_app_users_password_changed_at ON app_users(password_changed_at);
