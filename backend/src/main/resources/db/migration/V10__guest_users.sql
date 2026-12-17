-- specs/001-guest-garage: visitors can try Pit Stop without an account.
-- A guest is a normal users row with a placeholder email and a random
-- password; registering converts the same row in place.
ALTER TABLE users ADD COLUMN guest BOOLEAN NOT NULL DEFAULT false;
ALTER TABLE users ADD COLUMN guest_expires_at TIMESTAMP WITH TIME ZONE;
CREATE INDEX idx_users_guest_expires ON users (guest_expires_at) WHERE guest;
