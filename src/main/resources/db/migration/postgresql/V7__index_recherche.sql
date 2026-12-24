-- Index sur les colonnes qui relient les tables entre elles.
-- PostgreSQL n'en crée pas tout seul : sans eux, chaque lecture (les analyses d'une consultation, les lignes d'une facture…)
-- parcourt la table entière, donc les données de toutes les structures. Aucune donnée n'est modifiée.

-- Compte connecté : relu à chaque demande, sans tenir compte des majuscules
CREATE INDEX IF NOT EXISTS ix_utilisateur_email ON utilisateur (lower(email));
CREATE INDEX IF NOT EXISTS ix_utilisateur_username ON utilisateur (lower(username));

-- Listes d'une structure, de la plus récente à la plus ancienne
CREATE INDEX IF NOT EXISTS ix_utilisateur_structure ON utilisateur (tenant_id, id);
CREATE INDEX IF NOT EXISTS ix_ticket_structure ON ticket (tenant_id, id);
CREATE INDEX IF NOT EXISTS ix_consultation_structure ON consultation (tenant_id, id);
CREATE INDEX IF NOT EXISTS ix_prescription_structure ON prescription (tenant_id, id);
CREATE INDEX IF NOT EXISTS ix_analyse_structure ON "Analyse" (tenant_id, id);
CREATE INDEX IF NOT EXISTS ix_ticket_creation ON ticket (tenant_id, date_creation);
CREATE INDEX IF NOT EXISTS ix_recu_caisse_emis ON recu_caisse (tenant_id, emis_le);
CREATE INDEX IF NOT EXISTS ix_reglement_facture_paye ON reglement_facture (tenant_id, date_paiement);
CREATE INDEX IF NOT EXISTS ix_reglement_pharmacie_paye ON reglement_pharmacie (tenant_id, date_paiement);
CREATE INDEX IF NOT EXISTS ix_reglement_sejour_paye ON reglement_sejour (tenant_id, date_paiement);
CREATE INDEX IF NOT EXISTS ix_reglement_reeducation_paye ON reglement_reeducation (tenant_id, date_paiement);
CREATE INDEX IF NOT EXISTS ix_reglement_prestation_paye ON reglement_prestation (tenant_id, date_paiement);
CREATE INDEX IF NOT EXISTS ix_delivrance_horodatage ON delivrance (tenant_id, horodatage);
CREATE INDEX IF NOT EXISTS ix_journal_activite_quand ON journal_activite (tenant_id, quand);
CREATE INDEX IF NOT EXISTS ix_journal_acces_patient ON journal_acces_dossier (tenant_id, patient_id);
CREATE INDEX IF NOT EXISTS ix_journal_assistant_compte ON journal_assistant (tenant_id, utilisateur_id);
CREATE INDEX IF NOT EXISTS ix_emploi_du_temps_jour ON emploi_du_temps (tenant_id, jour);
CREATE INDEX IF NOT EXISTS ix_depense_date ON depense (tenant_id, date_depense);
CREATE INDEX IF NOT EXISTS ix_suivi_critique_structure ON suivi_critique (tenant_id, confirme_le);
CREATE INDEX IF NOT EXISTS ix_analyse_etape ON "Analyse" (tenant_id, etape, id);
CREATE INDEX IF NOT EXISTS ix_ticket_etat ON ticket (tenant_id, lower(etat));

-- Enfants à vacciner : retrouvés par leur date de naissance
CREATE INDEX IF NOT EXISTS ix_patient_naissance ON patient (date_naissance);

-- Dossier d'un patient
CREATE INDEX IF NOT EXISTS ix_ticket_patient ON ticket (patient_id);
CREATE INDEX IF NOT EXISTS ix_consultation_patient ON consultation (patient_id);
CREATE INDEX IF NOT EXISTS ix_consultation_medecin ON consultation (medecin_id);
CREATE INDEX IF NOT EXISTS ix_analyse_patient ON "Analyse" (patient_id);
CREATE INDEX IF NOT EXISTS ix_prescription_patient ON prescription (patient_id);
CREATE INDEX IF NOT EXISTS ix_rapport_laboratoire_patient ON rapport_laboratoire (patient_id);
CREATE INDEX IF NOT EXISTS ix_recu_caisse_patient ON recu_caisse (patient_id);
CREATE INDEX IF NOT EXISTS ix_prestation_caisse_patient ON prestation_caisse (patient_id);
CREATE INDEX IF NOT EXISTS ix_rendez_vous_patient ON rendez_vous (patient_id);
CREATE INDEX IF NOT EXISTS ix_programme_reeducation_patient ON programme_reeducation (patient_id);
CREATE INDEX IF NOT EXISTS ix_prescription_reeducation_patient ON prescription_reeducation (patient_id);

-- Détail d'un document
CREATE INDEX IF NOT EXISTS ix_analyse_consultation ON "Analyse" (consultation_id);
CREATE INDEX IF NOT EXISTS ix_analyse_tube ON "Analyse" (tenant_id, lower(code_echantillon)) WHERE code_echantillon IS NOT NULL;
CREATE INDEX IF NOT EXISTS ix_dossier_diagnostic_consultation ON dossier_diagnostic (consultation_id);
CREATE INDEX IF NOT EXISTS ix_prescription_consultation ON prescription (consultation_id);
CREATE INDEX IF NOT EXISTS ix_prescription_detail_ordonnance ON prescription_detail (prescription_id);
CREATE INDEX IF NOT EXISTS ix_prescription_reeducation_consultation ON prescription_reeducation (consultation_id);
CREATE INDEX IF NOT EXISTS ix_prescription_reeducation_programme ON prescription_reeducation (programme_id);
CREATE INDEX IF NOT EXISTS ix_rendez_vous_ticket ON rendez_vous (ticket_id);
CREATE INDEX IF NOT EXISTS ix_facture_ligne_facture ON facture_ligne (facture_id);
CREATE INDEX IF NOT EXISTS ix_facture_ligne_analyse ON facture_ligne (analyse_id);
CREATE INDEX IF NOT EXISTS ix_recu_caisse_session ON recu_caisse (session_id);
CREATE INDEX IF NOT EXISTS ix_recu_caisse_ligne_recu ON recu_caisse_ligne (recu_id);
CREATE INDEX IF NOT EXISTS ix_recu_caisse_ligne_source ON recu_caisse_ligne (source_id, source);
CREATE INDEX IF NOT EXISTS ix_recu_caisse_detail_recu ON recu_caisse_detail (recu_id);
CREATE INDEX IF NOT EXISTS ix_prise_en_charge_bordereau ON prise_en_charge (bordereau_id);
CREATE INDEX IF NOT EXISTS ix_prise_en_charge_organisme ON prise_en_charge (organisme_id);
CREATE INDEX IF NOT EXISTS ix_resultat_examen_analyse ON resultat_examen (analyse_id);
CREATE INDEX IF NOT EXISTS ix_rapport_laboratoire_mesure_rapport ON rapport_laboratoire_mesure (rapport_id);
CREATE INDEX IF NOT EXISTS ix_suivi_critique_contact_suivi ON suivi_critique_contact (suivi_id);

-- Pharmacie
CREATE INDEX IF NOT EXISTS ix_delivrance_lot ON delivrance (lot_id);
CREATE INDEX IF NOT EXISTS ix_mouvement_stock_lot ON mouvement_stock (lot_id);

-- Hospitalisation et soins
CREATE INDEX IF NOT EXISTS ix_placement_sejour ON placement_hospitalisation (sejour_id);
CREATE INDEX IF NOT EXISTS ix_placement_lit ON placement_hospitalisation (lit_id);
CREATE INDEX IF NOT EXISTS ix_acte_sejour_sejour ON acte_sejour (sejour_id);
CREATE INDEX IF NOT EXISTS ix_ligne_traitement_sejour ON ligne_traitement (sejour_id);
CREATE INDEX IF NOT EXISTS ix_constante_soin_sejour ON constante_soin (sejour_id);
CREATE INDEX IF NOT EXISTS ix_transmission_soin_sejour ON transmission_soin (sejour_id);
CREATE INDEX IF NOT EXISTS ix_administration_soin_ligne ON administration_soin (ligne_id);
CREATE INDEX IF NOT EXISTS ix_sortie_stock_soin_administration ON sortie_stock_soin (administration_id);
CREATE INDEX IF NOT EXISTS ix_sortie_stock_soin_lot ON sortie_stock_soin (lot_id);

-- Rééducation
CREATE INDEX IF NOT EXISTS ix_seance_reeducation_programme ON seance_reeducation (programme_id);
CREATE INDEX IF NOT EXISTS ix_bilan_reeducation_programme ON bilan_reeducation (programme_id);
CREATE INDEX IF NOT EXISTS ix_objectif_reeducation_programme ON objectif_reeducation (programme_id);

-- Anciens sous-types de compte (médecin, réceptionniste, technicien) : l'application ne les lit plus. S'il en reste des lignes,
-- elles suivent leur compte quand il est supprimé, au lieu de bloquer sa suppression.
DO $$
DECLARE lien record;
BEGIN
  FOR lien IN
    SELECT c.conname AS nom, c.conrelid::regclass AS ancienne FROM pg_constraint c
    WHERE c.contype = 'f' AND c.confdeltype = 'a' AND c.confrelid = 'utilisateur'::regclass
      AND c.conrelid IN ('medecin'::regclass, 'receptionniste'::regclass, 'technicien_laboratoire'::regclass)
  LOOP
    EXECUTE format('ALTER TABLE %s DROP CONSTRAINT %I, ADD CONSTRAINT %I FOREIGN KEY (id) REFERENCES utilisateur (id) ON DELETE CASCADE',
                   lien.ancienne, lien.nom, lien.nom);
  END LOOP;
END $$;
