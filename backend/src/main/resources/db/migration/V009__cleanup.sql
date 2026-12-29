-- Expired sessions and used or expired links are removed after a while. Their refresh tokens go with them.
GRANT DELETE ON user_session, password_reset_token TO ${appRole};
CREATE INDEX user_session_expiry ON user_session (expires_at);
