ALTER TABLE monthly_expenses ADD COLUMN document_kind VARCHAR(20) NOT NULL DEFAULT 'ACHAT';
ALTER TABLE monthly_expenses ADD COLUMN vat_base NUMERIC(15, 2);
ALTER TABLE monthly_expenses ADD COLUMN vat_amount NUMERIC(15, 2);
ALTER TABLE monthly_expenses ADD COLUMN deductible_vat NUMERIC(15, 2);
ALTER TABLE monthly_expenses ADD COLUMN vat_revision INTEGER NOT NULL DEFAULT 0;

ALTER TABLE monthly_expenses ADD CONSTRAINT chk_expense_document_kind
    CHECK (document_kind IN ('ACHAT', 'VENTE', 'AVOIR_ACHAT', 'AVOIR_VENTE'));
ALTER TABLE monthly_expenses ADD CONSTRAINT chk_expense_vat_values
    CHECK ((vat_base IS NULL AND vat_amount IS NULL)
        OR (vat_base IS NOT NULL AND vat_amount IS NOT NULL
            AND vat_base >= 0 AND vat_amount >= 0 AND vat_base + vat_amount = amount));
ALTER TABLE monthly_expenses ADD CONSTRAINT chk_expense_deductible_vat
    CHECK (deductible_vat IS NULL OR (vat_amount IS NOT NULL AND deductible_vat BETWEEN 0 AND vat_amount
        AND document_kind IN ('ACHAT', 'AVOIR_ACHAT') AND status = 'VALIDE'));
