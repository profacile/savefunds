DO $$
DECLARE
    criterion TEXT;
    old_column TEXT;
    new_column TEXT;
BEGIN
    FOREACH criterion IN ARRAY ARRAY['globale', 'tresorerie', 'ratio_ca_charges', 'compte_courant']
    LOOP
        old_column := 'recommendation_' || criterion;
        new_column := 'recommandation_' || criterion;
        IF EXISTS (
            SELECT 1 FROM information_schema.columns
            WHERE table_schema = current_schema() AND table_name = 'resultats_analyse'
                AND column_name = old_column
        ) THEN
            IF EXISTS (
                SELECT 1 FROM information_schema.columns
                WHERE table_schema = current_schema() AND table_name = 'resultats_analyse'
                    AND column_name = new_column
            ) THEN
                EXECUTE format('UPDATE resultats_analyse SET %1$I = %2$I WHERE %1$I IS NULL AND %2$I IS NOT NULL',
                    new_column, old_column);
            ELSE
                EXECUTE format('ALTER TABLE resultats_analyse RENAME COLUMN %I TO %I', old_column, new_column);
            END IF;
        END IF;
    END LOOP;
END $$;
