-- Fail rather than silently deleting or merging existing bookings if duplicates exist.
ALTER TABLE public.slot ALTER COLUMN time_slot SET NOT NULL;
ALTER TABLE public.slot ADD CONSTRAINT uk_slot_time_slot UNIQUE (time_slot);
ALTER TABLE public.slot ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE public.appointment ADD COLUMN version BIGINT NOT NULL DEFAULT 0;

-- Optional phone numbers must not occupy the unique empty-string value.
UPDATE public.app_user SET phone = NULL WHERE TRIM(phone) = '';
