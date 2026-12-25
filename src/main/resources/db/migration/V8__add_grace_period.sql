-- Set while payments have stopped: Pro ends then, unless a payment arrives first.
ALTER TABLE accounts ADD COLUMN pro_ends_at DATETIME(6);

-- Tells the monitors that a smaller plan paused, which Pro resumes, from those that the customer paused.
ALTER TABLE monitors ADD COLUMN paused_by_plan BOOLEAN NOT NULL DEFAULT FALSE;
