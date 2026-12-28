-- Preflight: stop for evidence review if either link contains zero.
-- The enforced ALTER also validates existing rows, including concurrent writes.
ALTER TABLE goods_receipt_note
    ADD CONSTRAINT chk_grn_supersedes_positive
        CHECK (supersedes_grn_id IS NULL OR supersedes_grn_id > 0) ENFORCED,
    ADD CONSTRAINT chk_grn_duplicate_positive
        CHECK (duplicate_of_grn_id IS NULL OR duplicate_of_grn_id > 0) ENFORCED;
