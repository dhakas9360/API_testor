-- The account's latest subscription at Razorpay, paid or not.
ALTER TABLE accounts ADD COLUMN subscription_id VARCHAR(40);
ALTER TABLE accounts ADD CONSTRAINT uk_accounts_subscription UNIQUE (subscription_id);
