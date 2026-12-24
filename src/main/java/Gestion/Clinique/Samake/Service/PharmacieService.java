package Gestion.Clinique.Samake.Service;

import Gestion.Clinique.Samake.Assurance.PriseEnCharge.Source;
import Gestion.Clinique.Samake.Assurance.TiersPayant;
import Gestion.Clinique.Samake.Model.*;
import Gestion.Clinique.Samake.Model.ReglementFacture.Mode;
import Gestion.Clinique.Samake.Repository.*;
import Gestion.Clinique.Samake.Service.FacturationService.Annulation;
import Gestion.Clinique.Samake.Service.FacturationService.Encaissement;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.*;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
@Transactional(readOnly = true)
public class PharmacieService {
    /** Une alerte de péremption est levée pour les lots qui expirent dans ce délai. */
    public static final int JOURS_PEREMPTION_PROCHE = 90;
    private static final int TAILLE_PAGE = 30;
    private final PrescriptionRepository prescriptions;
    private final LotPharmacieRepository lots;
    private final DelivranceRepository delivrances;
    private final MedicamentRepository medicaments;
    private final ReglementPharmacieRepository reglements;
    private static final ZoneId ZONE = ZoneId.of("Africa/Bamako");
    private final TiersPayant tiersPayant;
    private final MouvementStockRepository mouvementsStock;

    public PharmacieService(PrescriptionRepository prescriptions, LotPharmacieRepository lots, DelivranceRepository delivrances,
                            MedicamentRepository medicaments, ReglementPharmacieRepository reglements, TiersPayant tiersPayant,
                            MouvementStockRepository mouvementsStock) {
        this.mouvementsStock = mouvementsStock;
        this.tiersPayant = tiersPayant;
        this.prescriptions = prescriptions;
        this.lots = lots;
        this.delivrances = delivrances;
        this.medicaments = medicaments;
        this.reglements = reglements;
    }

    // ---------------------------------------------------------------- Référentiel des médicaments

    public Slice<VueMedicament> medicaments(String recherche, int page, boolean inclureInactifs) {
        verifierRecherche(recherche, page);
        var pagination = PageRequest.of(page, TAILLE_PAGE);
        Slice<Medicament> trouves = inclureInactifs
                ? medicaments.findByNomContainingIgnoreCaseOrderByNomAscIdAsc(recherche.strip(), pagination)
                : medicaments.findByActifTrueAndNomContainingIgnoreCaseOrderByNomAscIdAsc(recherche.strip(), pagination);
        Map<String, Long> stocks = stocks(trouves.getContent());
        return trouves.map(m -> new VueMedicament(m, stocks.getOrDefault(cle(m.getNom()), 0L)));
    }

    @Transactional
    public VueMedicament creerMedicament(FicheMedicament fiche) {
        String nom = texte(fiche.nom(), 120);
        verifierNomLibre(nom, null);
        Medicament medicament = new Medicament(nom, optionnel(fiche.forme(), 60), optionnel(fiche.dosage(), 60),
                optionnel(fiche.presentation(), 120), prix(fiche.prixVente()), seuil(fiche.seuilAlerte()));
        medicaments.save(medicament);
        return new VueMedicament(medicament, stock(medicament));
    }

    @Transactional
    public VueMedicament modifierMedicament(Long id, FicheMedicament fiche) {
        Medicament medicament = medicaments.findById(id).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Médicament introuvable."));
        String nom = texte(fiche.nom(), 120);
        if (!nom.equalsIgnoreCase(medicament.getNom())) {
            if (lots.existsByProduitIgnoreCase(medicament.getNom())) {
                throw erreur(HttpStatus.CONFLICT, "Des lots existent déjà sous ce nom : il ne peut plus être modifié.");
            }
            verifierNomLibre(nom, id);
        }
        medicament.modifier(nom, optionnel(fiche.forme(), 60), optionnel(fiche.dosage(), 60), optionnel(fiche.presentation(), 120),
                prix(fiche.prixVente()), seuil(fiche.seuilAlerte()), fiche.actif() == null || fiche.actif());
        return new VueMedicament(medicament, stock(medicament));
    }

    private void verifierNomLibre(String nom, Long id) {
        if (medicaments.findByNomIgnoreCase(nom).stream().anyMatch(m -> !m.getId().equals(id))) {
            throw erreur(HttpStatus.CONFLICT, "Ce médicament existe déjà dans le référentiel.");
        }
    }

    private long stock(Medicament medicament) {
        return stocks(List.of(medicament)).getOrDefault(cle(medicament.getNom()), 0L);
    }

    /** Stock utilisable (lots non périmés) des médicaments de la page, en une seule requête groupée. */
    private Map<String, Long> stocks(List<Medicament> liste) {
        Map<String, Long> stocks = new HashMap<>();
        if (liste.isEmpty()) return stocks;
        var noms = liste.stream().map(m -> cle(m.getNom())).toList();
        for (Object[] ligne : lots.stockUtilisable(noms, aujourdhui())) {
            stocks.put((String) ligne[0], ((Number) ligne[1]).longValue());
        }
        return stocks;
    }

    private static String cle(String nom) {
        return nom.toLowerCase(Locale.ROOT);
    }

    // ---------------------------------------------------------------- Stock et alertes

    public Slice<Stock> stock(String recherche, int page, boolean disponible) {
        verifierRecherche(recherche, page);
        var pagination = PageRequest.of(page, TAILLE_PAGE);
        Slice<LotPharmacie> trouves = disponible
                ? lots.findByProduitIgnoreCaseAndDisponibleGreaterThanAndPeremptionGreaterThanEqualOrderByPeremptionAscIdAsc(
                        recherche.strip(), 0, aujourdhui(), pagination)
                : lots.findByProduitContainingIgnoreCaseOrderByPeremptionAscIdAsc(recherche.strip(), pagination);
        return trouves.map(lot -> new Stock(lot, disponible ? prixDeVente(lot) : null));
    }

    @Transactional
    public Stock recevoir(Reception demande, Long auteur) {
        if (demande.peremption() == null || expire(demande.peremption())) {
            throw erreur(HttpStatus.BAD_REQUEST, "La date de péremption doit permettre la mise en stock.");
        }
        int quantite = quantite(demande.quantite());
        Medicament medicament = null;
        String produit;
        String presentation;
        if (demande.medicamentId() != null) {
            medicament = medicaments.findById(demande.medicamentId()).filter(Medicament::isActif)
                    .orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Médicament introuvable dans le référentiel."));
            produit = medicament.getNom();
            presentation = demande.presentation() == null || demande.presentation().isBlank()
                    ? texte(medicament.getPresentation(), 120) : texte(demande.presentation(), 120);
        } else {
            produit = texte(demande.produit(), 120);
            presentation = texte(demande.presentation(), 120);
        }
        LotPharmacie lot = new LotPharmacie(produit, presentation, texte(demande.numeroLot(), 60), demande.peremption(), quantite, auteur);
        if (medicament != null) lot.rattacher(medicament);
        try {
            return new Stock(lots.saveAndFlush(lot));
        } catch (DataIntegrityViolationException e) {
            throw erreur(HttpStatus.CONFLICT, "Ce lot est déjà enregistré.");
        }
    }

    /** Retire du stock des unités qui ne seront pas vendues : périmées, cassées, perdues, rendues… */
    @Transactional
    public Stock sortir(Long lotId, SortieStock demande, Utilisateur auteur) {
        if (demande.type() == null || demande.type() == MouvementStock.Type.INVENTAIRE) {
            throw erreur(HttpStatus.BAD_REQUEST, "Indiquez pourquoi ces unités sortent du stock.");
        }
        int quantite = quantite(demande.quantite());
        String motif = optionnel(demande.motif(), 300);
        if (motif == null && demande.type() == MouvementStock.Type.PERTE) {
            throw erreur(HttpStatus.BAD_REQUEST, "Expliquez en quelques mots la perte ou le vol.");
        }
        LotPharmacie lot = verrouillerLot(lotId);
        if (demande.type() == MouvementStock.Type.PERIME && !expire(lot.getPeremption())) {
            throw erreur(HttpStatus.CONFLICT, "Ce lot n’est pas encore périmé : choisissez une autre raison.");
        }
        if (quantite > lot.getDisponible()) {
            throw erreur(HttpStatus.CONFLICT, "Il ne reste que " + lot.getDisponible() + " unité(s) dans ce lot.");
        }
        lot.retirer(quantite);
        mouvementsStock.save(new MouvementStock(lot, demande.type(), -quantite, motif, auteur));
        return new Stock(lot);
    }

    /** Inventaire : le nombre compté sur l'étagère remplace le stock théorique, l'écart reste tracé. */
    @Transactional
    public Stock inventorier(Long lotId, Comptage demande, Utilisateur auteur) {
        BigDecimal compte = demande.compte();
        if (compte == null || compte.signum() < 0 || compte.compareTo(BigDecimal.valueOf(100_000)) > 0 || compte.stripTrailingZeros().scale() > 0) {
            throw erreur(HttpStatus.BAD_REQUEST, "Indiquez le nombre d’unités comptées (0 si l’étagère est vide).");
        }
        LotPharmacie lot = verrouillerLot(lotId);
        if (demande.attendu() != null && demande.attendu() != lot.getDisponible()) {
            throw erreur(HttpStatus.CONFLICT, "Le stock a changé pendant le comptage (" + lot.getDisponible() + " unité(s) maintenant) : recomptez ce lot.");
        }
        int ecart = compte.intValueExact() - lot.getDisponible();
        String motif = optionnel(demande.motif(), 300);
        if (ecart != 0) lot.restaurer(ecart);
        mouvementsStock.save(new MouvementStock(lot, MouvementStock.Type.INVENTAIRE, ecart, motif, auteur));
        return new Stock(lot);
    }

    public Slice<VueMouvement> mouvementsStock(String recherche, int page) {
        verifierRecherche(recherche, page);
        String terme = recherche.strip().toLowerCase(Locale.ROOT).replace("%", "").replace("_", "").replace("\\", "");
        return mouvementsStock.recents(terme, "%" + terme + "%", PageRequest.of(page, TAILLE_PAGE)).map(VueMouvement::new);
    }

    public long nombreStockBas() { return medicaments.compterStockBas(aujourdhui()); }

    public Alertes alertes() {
        LocalDate jour = aujourdhui();
        return new Alertes(JOURS_PEREMPTION_PROCHE,
                medicaments.compterStockBas(jour),
                lots.countByDisponibleGreaterThanAndPeremptionBetween(0, jour, jour.plusDays(JOURS_PEREMPTION_PROCHE)),
                lots.countByDisponibleGreaterThanAndPeremptionLessThan(0, jour),
                stockBas(0).getContent(), peremptionsProches(0).getContent(), perimes(0).getContent());
    }

    public Slice<VueMedicament> stockBas(int page) {
        verifierRecherche("", page);
        Slice<Medicament> trouves = medicaments.stockBas(aujourdhui(), PageRequest.of(page, TAILLE_PAGE));
        Map<String, Long> stocks = stocks(trouves.getContent());
        return trouves.map(m -> new VueMedicament(m, stocks.getOrDefault(cle(m.getNom()), 0L)));
    }

    public Slice<Stock> peremptionsProches(int page) {
        verifierRecherche("", page);
        LocalDate jour = aujourdhui();
        return lots.findByDisponibleGreaterThanAndPeremptionBetweenOrderByPeremptionAscIdAsc(
                0, jour, jour.plusDays(JOURS_PEREMPTION_PROCHE), PageRequest.of(page, TAILLE_PAGE)).map(Stock::new);
    }

    public Slice<Stock> perimes(int page) {
        verifierRecherche("", page);
        return lots.findByDisponibleGreaterThanAndPeremptionLessThanOrderByPeremptionAscIdAsc(
                0, aujourdhui(), PageRequest.of(page, TAILLE_PAGE)).map(Stock::new);
    }

    // ---------------------------------------------------------------- Ordonnances, délivrances et encaissements

    @Transactional(readOnly = true)
    public List<AServir> aServir() {
        java.util.Date depuis = java.util.Date.from(aujourdhui().minusDays(7).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant());
        return prescriptions.aServir(depuis, PageRequest.of(0, 30)).stream().map(p -> new AServir(p.getId(),
                p.getPatient() == null ? "Patient non renseigné" : (nul(p.getPatient().getPrenom()) + " " + nul(p.getPatient().getNom())).trim(),
                p.getDatePrescription(),
                p.getMedecin() == null ? null : ("Dr " + nul(p.getMedecin().getPrenom()) + " " + nul(p.getMedecin().getNom())).trim(),
                p.getPrescriptionDetails() == null ? 0 : p.getPrescriptionDetails().size())).toList();
    }

    private static String nul(String texte) { return texte == null ? "" : texte; }

    public Ordonnance consulter(int id) {
        return vue(prescriptions.findById(id).orElseThrow(PharmacieService::ordonnanceIntrouvable));
    }

    /** Plusieurs ordonnances lues ensemble (file de la caisse) : quelques lectures en tout, et non plusieurs par ordonnance. */
    public List<Ordonnance> consulter(java.util.Collection<Integer> ids) {
        if (ids.isEmpty()) return List.of();
        var servies = delivrances.desOrdonnances(ids).stream()
                .collect(java.util.stream.Collectors.groupingBy(d -> d.getDetail().getPrescription().getId()));
        var regles = reglements.findByPrescription_IdInOrderByIdAsc(ids).stream()
                .collect(java.util.stream.Collectors.groupingBy(r -> r.getPrescription().getId()));
        var prises = tiersPayant.parDocument(Source.ORDONNANCE, ids.stream().map(Integer::longValue).toList());
        return prescriptions.avecPatient(ids).stream().map(p -> vue(p, servies.getOrDefault(p.getId(), List.of()),
                regles.getOrDefault(p.getId(), List.of()), prises.get((long) p.getId()))).toList();
    }

    @Transactional
    public Ordonnance delivrer(int id, Remise demande, Long auteur) {
        Prescription ordonnance = prescriptions.findForUpdateById(id).orElseThrow(PharmacieService::ordonnanceIntrouvable);
        if (ordonnance.getPatient() == null || demande.reference() == null || demande.lotId() == null) {
            throw erreur(HttpStatus.BAD_REQUEST, "Sélectionnez une ordonnance et un lot valides.");
        }
        tiersPayant.verifierModifiable(Source.ORDONNANCE, (long) id);
        int quantite = quantite(demande.quantite());
        int autorisee = quantite(demande.quantiteAutorisee());
        PrescriptionDetail detail = ordonnance.getPrescriptionDetails().stream()
                .filter(d -> d.getId() == demande.detailId()).findFirst()
                .orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Ligne d’ordonnance introuvable."));
        var historique = mouvements(id, detail.getId());
        String reference = demande.reference().toString();
        var precedente = historique.stream().filter(d -> reference.equals(d.getReferenceSaisie())).findFirst();
        if (precedente.isPresent()) {
            Delivrance mouvement = precedente.get();
            if (!demande.lotId().equals(mouvement.getLot().getId()) || quantite != mouvement.getQuantite()
                    || autorisee != mouvement.getQuantiteAutorisee()) {
                throw erreur(HttpStatus.CONFLICT, "Cette référence a déjà été utilisée.");
            }
            return vue(ordonnance);
        }
        LotPharmacie lot = verrouillerLot(demande.lotId());
        if (detail.getNomMedicament() == null || !detail.getNomMedicament().strip().equalsIgnoreCase(lot.getProduit())) {
            throw erreur(HttpStatus.CONFLICT, "Le nom du produit doit correspondre à la ligne de l’ordonnance.");
        }
        var active = historique.stream().filter(d -> d.getAnnuleLe() == null).findFirst();
        if (active.isPresent()) {
            Delivrance premiere = active.get();
            if (autorisee != premiere.getQuantiteAutorisee()
                    || !lot.getPresentation().equalsIgnoreCase(premiere.getLot().getPresentation())) {
                throw erreur(HttpStatus.CONFLICT, "Conservez la quantité totale et la présentation de la première délivrance.");
            }
        }
        if (quantite > autorisee - total(historique)) {
            throw erreur(HttpStatus.CONFLICT, "La quantité dépasse le reste à délivrer.");
        }
        if (expire(lot.getPeremption()) || lot.getDisponible() < quantite) {
            throw erreur(HttpStatus.CONFLICT, "Le stock de ce lot ne permet pas cette délivrance.");
        }
        lot.retirer(quantite);
        delivrances.save(new Delivrance(detail, lot, reference, quantite, autorisee, auteur, prixDeVente(lot)));
        return vue(ordonnance);
    }

    /** Prix du référentiel au moment de la délivrance ; 0 si le produit n'y figure pas encore. */
    private long prixDeVente(LotPharmacie lot) {
        if (lot.getMedicament() != null) return lot.getMedicament().getPrixVente();
        return medicaments.findFirstByNomIgnoreCaseAndActifTrue(lot.getProduit()).map(Medicament::getPrixVente).orElse(0L);
    }

    @Transactional
    public Ordonnance annuler(int id, Long mouvementId, Correction correction, Long auteur) {
        Prescription ordonnance = prescriptions.findForUpdateById(id).orElseThrow(PharmacieService::ordonnanceIntrouvable);
        List<Delivrance> historique = delivrances.findByDetail_Prescription_IdOrderByIdAsc(id);
        Delivrance mouvement = historique.stream()
                .filter(d -> mouvementId.equals(d.getId())).findFirst()
                .orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Délivrance introuvable."));
        String motif = texte(correction.motif(), 300);
        if (mouvement.getAnnuleLe() == null) {
            tiersPayant.verifierModifiable(Source.ORDONNANCE, (long) id);
            long totalApres = montant(historique) - mouvement.montant();
            long patientApres = totalApres - tiersPayant.part(Source.ORDONNANCE, (long) id, totalApres);
            if (encaisse(reglements.findByPrescription_IdOrderByIdAsc(id)) > patientApres) {
                throw erreur(HttpStatus.CONFLICT, "Cette délivrance est déjà encaissée : annulez d’abord le règlement correspondant.");
            }
            verrouillerLot(mouvement.getLot().getId()).restaurer(mouvement.getQuantite());
            mouvement.annuler(auteur, motif);
        }
        return vue(ordonnance);
    }

    @Transactional
    public Ordonnance encaisser(int id, Encaissement demande, Long caissier) {
        Prescription ordonnance = prescriptions.findForUpdateById(id).orElseThrow(PharmacieService::ordonnanceIntrouvable);
        long montant = entier(demande.montant());
        if (demande.reference() == null || demande.mode() == null) {
            throw erreur(HttpStatus.BAD_REQUEST, "Indiquez un montant et un mode de règlement.");
        }
        String externe = demande.referenceExterne() == null ? null : demande.referenceExterne().strip();
        if (externe != null && externe.isEmpty()) externe = null;
        if (externe != null && externe.length() > 80) throw erreur(HttpStatus.BAD_REQUEST, "Référence de transaction trop longue.");
        if (externe == null && (demande.mode() == Mode.MOBILE_MONEY || demande.mode() == Mode.VIREMENT)) {
            throw erreur(HttpStatus.BAD_REQUEST, "Indiquez la référence de la transaction (SMS de l’opérateur ou avis de virement).");
        }
        String reference = demande.reference().toString();
        var historique = reglements.findByPrescription_IdOrderByIdAsc(id);
        var precedent = historique.stream().filter(r -> reference.equals(r.getReferenceSaisie())).findFirst();
        if (precedent.isPresent()) {
            ReglementPharmacie reglement = precedent.get();
            if (reglement.getMontant() != montant || reglement.getMode() != demande.mode()) {
                throw erreur(HttpStatus.CONFLICT, "Cette référence a déjà servi pour un autre règlement.");
            }
            return vue(ordonnance);
        }
        long total = montant(delivrances.findByDetail_Prescription_IdOrderByIdAsc(id));
        long reste = total - tiersPayant.part(Source.ORDONNANCE, (long) id, total) - encaisse(historique);
        if (montant > reste) throw erreur(HttpStatus.CONFLICT, "Le montant dépasse le reste à payer.");
        reglements.saveAndFlush(new ReglementPharmacie(ordonnance, reference, montant, demande.mode(), caissier, externe));
        return vue(ordonnance);
    }

    @Transactional
    public Ordonnance annulerReglement(int id, Long reglementId, Annulation demande, Long caissier) {
        Prescription ordonnance = prescriptions.findForUpdateById(id).orElseThrow(PharmacieService::ordonnanceIntrouvable);
        if (demande.motif() == null || demande.motif().isBlank() || demande.motif().strip().length() > 300) {
            throw erreur(HttpStatus.BAD_REQUEST, "Indiquez le motif de l’annulation.");
        }
        ReglementPharmacie reglement = reglements.findByPrescription_IdOrderByIdAsc(id).stream()
                .filter(r -> reglementId.equals(r.getId())).findFirst()
                .orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Règlement introuvable."));
        if (reglement.getAnnuleLe() == null) reglement.annuler(caissier, demande.motif().strip());
        return vue(ordonnance);
    }

    private Ordonnance vue(Prescription ordonnance) {
        long id = ordonnance.getId();
        return vue(ordonnance, delivrances.findByDetail_Prescription_IdOrderByIdAsc(ordonnance.getId()),
                reglements.findByPrescription_IdOrderByIdAsc(ordonnance.getId()), tiersPayant.parDocument(Source.ORDONNANCE, List.of(id)).get(id));
    }

    private Ordonnance vue(Prescription ordonnance, List<Delivrance> historique, List<ReglementPharmacie> paiements,
                           Gestion.Clinique.Samake.Assurance.PriseEnCharge prise) {
        var lignes = ordonnance.getPrescriptionDetails().stream().map(detail -> {
            List<Delivrance> mouvements = historique.stream().filter(d -> d.getDetail().getId() == detail.getId()).toList();
            Integer autorisee = mouvements.stream().filter(d -> d.getAnnuleLe() == null)
                    .map(Delivrance::getQuantiteAutorisee).findFirst().orElse(null);
            return new Ligne(detail.getId(), detail.getNomMedicament(), detail.getDosage(), detail.getFrequence(),
                    detail.getDuree(), detail.getInstructions(), autorisee, total(mouvements), montant(mouvements),
                    mouvements.stream().map(Mouvement::new).toList(), detail.getForme(), detail.getVoie(), detail.getQuantite(),
                    Boolean.TRUE.equals(detail.getNonSubstituable()), detail.getRenouvellements() == null ? 0 : detail.getRenouvellements());
        }).toList();
        long montant = montant(historique);
        long encaisse = encaisse(paiements);
        Patient patient = ordonnance.getPatient();
        long part = prise == null ? 0 : prise.partPour(montant);
        return new Ordonnance(ordonnance.getId(), patient == null ? null : patient.getPrenom() + " " + patient.getNom(), lignes,
                new Facturation(montant, encaisse, montant - part - encaisse, paiements.stream().map(Recu::new).toList(), part,
                        TiersPayant.vue(prise, montant)),
                patient == null ? null : patient.getId());
    }

    private List<Delivrance> mouvements(int ordonnance, int detail) {
        return delivrances.findByDetail_Prescription_IdOrderByIdAsc(ordonnance).stream()
                .filter(d -> d.getDetail().getId() == detail).toList();
    }

    private int total(List<Delivrance> historique) {
        return historique.stream().filter(d -> d.getAnnuleLe() == null).mapToInt(Delivrance::getQuantite).sum();
    }

    private long montant(List<Delivrance> historique) {
        return historique.stream().filter(d -> d.getAnnuleLe() == null).mapToLong(Delivrance::montant).sum();
    }

    private long encaisse(List<ReglementPharmacie> paiements) {
        return paiements.stream().filter(r -> r.getAnnuleLe() == null).mapToLong(ReglementPharmacie::getMontant).sum();
    }

    // ---------------------------------------------------------------- Contrôles

    private LotPharmacie verrouillerLot(Long id) {
        return lots.findForUpdateById(id).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Lot introuvable."));
    }

    private void verifierRecherche(String recherche, int page) {
        if (page < 0 || page > 100_000 || recherche.length() > 120) throw erreur(HttpStatus.BAD_REQUEST, "Recherche invalide.");
    }

    private int quantite(BigDecimal nombre) {
        if (nombre == null || nombre.compareTo(BigDecimal.ONE) < 0
                || nombre.compareTo(BigDecimal.valueOf(100_000)) > 0 || nombre.stripTrailingZeros().scale() > 0) {
            throw erreur(HttpStatus.BAD_REQUEST, "La quantité doit être un nombre entier positif.");
        }
        return nombre.intValueExact();
    }

    private long prix(BigDecimal nombre) {
        if (nombre == null || nombre.signum() < 0 || nombre.compareTo(BigDecimal.valueOf(100_000_000)) > 0
                || nombre.stripTrailingZeros().scale() > 0) {
            throw erreur(HttpStatus.BAD_REQUEST, "Le prix de vente doit être un montant entier en FCFA.");
        }
        return nombre.longValueExact();
    }

    private int seuil(BigDecimal nombre) {
        if (nombre == null) return 0;
        if (nombre.signum() < 0 || nombre.compareTo(BigDecimal.valueOf(100_000)) > 0 || nombre.stripTrailingZeros().scale() > 0) {
            throw erreur(HttpStatus.BAD_REQUEST, "Le seuil d’alerte doit être un nombre entier positif.");
        }
        return nombre.intValueExact();
    }

    private long entier(BigDecimal valeur) {
        if (valeur == null || valeur.compareTo(BigDecimal.ONE) < 0
                || valeur.compareTo(BigDecimal.valueOf(10_000_000_000_000L)) > 0 || valeur.stripTrailingZeros().scale() > 0) {
            throw erreur(HttpStatus.BAD_REQUEST, "Le montant doit être un nombre entier de FCFA.");
        }
        return valeur.longValueExact();
    }

    private String texte(String valeur, int maximum) {
        if (valeur == null || valeur.isBlank() || valeur.strip().length() > maximum) {
            throw erreur(HttpStatus.BAD_REQUEST, "Vérifiez les informations saisies.");
        }
        return valeur.strip();
    }

    private String optionnel(String valeur, int maximum) {
        if (valeur == null || valeur.isBlank()) return null;
        return texte(valeur, maximum);
    }

    private static LocalDate aujourdhui() {
        return LocalDate.now(ZONE);
    }

    private static boolean expire(LocalDate date) {
        return date.isBefore(aujourdhui());
    }

    private static ResponseStatusException ordonnanceIntrouvable() {
        return erreur(HttpStatus.NOT_FOUND, "Ordonnance introuvable.");
    }

    private static ResponseStatusException erreur(HttpStatus code, String message) {
        return new ResponseStatusException(code, message);
    }

    // ---------------------------------------------------------------- Vues

    public record FicheMedicament(String nom, String forme, String dosage, String presentation, BigDecimal prixVente,
                                  BigDecimal seuilAlerte, Boolean actif) {}
    public record VueMedicament(Long id, String nom, String forme, String dosage, String presentation, long prixVente,
                                int seuilAlerte, boolean actif, long stock, boolean stockBas) {
        VueMedicament(Medicament m, long stock) {
            this(m.getId(), m.getNom(), m.getForme(), m.getDosage(), m.getPresentation(), m.getPrixVente(), m.getSeuilAlerte(),
                    m.isActif(), stock, m.getSeuilAlerte() > 0 && stock <= m.getSeuilAlerte());
        }
    }
    public record Alertes(int joursPeremption, long nombreStockBas, long nombrePeremptionsProches, long nombrePerimes,
                          List<VueMedicament> stockBas, List<Stock> peremptionsProches, List<Stock> perimes) {}
    public record Reception(String produit, String presentation, String numeroLot, LocalDate peremption, BigDecimal quantite,
                            Long medicamentId) {}
    public record Remise(int detailId, Long lotId, BigDecimal quantite, BigDecimal quantiteAutorisee, UUID reference) {}
    public record Correction(String motif) {}
    public record SortieStock(MouvementStock.Type type, BigDecimal quantite, String motif) {}
    /** attendu : stock affiché à l'écran au moment du comptage, pour refuser si une vente est passée entre-temps. */
    public record Comptage(BigDecimal compte, Integer attendu, String motif) {}
    public record VueMouvement(Long id, Long lotId, String produit, String numeroLot, MouvementStock.Type type, String libelle, int variation,
                               int stockApres, String motif, String auteur, Instant faitLe) {
        VueMouvement(MouvementStock m) {
            this(m.getId(), m.getLot().getId(), m.getLot().getProduit(), m.getLot().getNumeroLot(), m.getType(), m.getType().libelle(),
                    m.getVariation(), m.getStockApres(), m.getMotif(), m.getAuteurNom(), m.getFaitLe());
        }
    }
    public record Stock(Long id, String produit, String presentation, String numeroLot, LocalDate peremption,
                        int disponible, int quantiteInitiale, boolean expire, Instant receptionneLe, Long receptionnePar, Long prixVente) {
        Stock(LotPharmacie lot) { this(lot, null); }

        /** Prix à l'unité donné quand on choisit un lot à remettre ; 0 = produit sans prix au référentiel. */
        Stock(LotPharmacie lot, Long prixVente) {
            this(lot.getId(), lot.getProduit(), lot.getPresentation(), lot.getNumeroLot(), lot.getPeremption(),
                    lot.getDisponible(), lot.getQuantiteInitiale(), PharmacieService.expire(lot.getPeremption()),
                    lot.getReceptionneLe(), lot.getReceptionnePar(), prixVente);
        }
    }
    public record AServir(@Gestion.Clinique.Samake.Numerotation.Numerote(Gestion.Clinique.Samake.Numerotation.GenreNumero.ORDONNANCE) int id, String patient, java.util.Date date, String prescripteur, int medicaments) {}
    public record Ordonnance(@Gestion.Clinique.Samake.Numerotation.Numerote(Gestion.Clinique.Samake.Numerotation.GenreNumero.ORDONNANCE) int id, String patient, List<Ligne> lignes, Facturation facturation, Long patientId) {}
    public record Facturation(long total, long encaisse, long reste, List<Recu> paiements, long partAssureur,
                              TiersPayant.Vue priseEnCharge) {}
    public record Recu(Long id, long montant, Mode mode, Instant datePaiement, Long caissierId, String referenceExterne,
                       Instant annuleLe, Long annulePar, String motifAnnulation) {
        Recu(ReglementPharmacie r) {
            this(r.getId(), r.getMontant(), r.getMode(), r.getDatePaiement(), r.getCaissierId(), r.getReferenceExterne(),
                    r.getAnnuleLe(), r.getAnnulePar(), r.getMotifAnnulation());
        }
    }
    public record Ligne(int id, String produit, String dosage, String frequence, String duree, String instructions,
                        Integer autorisee, int remise, long montant, List<Mouvement> mouvements,
                        String forme, String voie, String quantitePrescrite, boolean nonSubstituable, int renouvellements) {}
    public record Mouvement(Long id, String lot, String presentation, int quantite, Long prixUnitaire, Long auteur,
                            Instant horodatage, Instant annuleLe, Long annulePar, String motifAnnulation) {
        Mouvement(Delivrance d) {
            this(d.getId(), d.getLot().getNumeroLot(), d.getLot().getPresentation(), d.getQuantite(), d.getPrixUnitaire(),
                    d.getAuteur(), d.getHorodatage(), d.getAnnuleLe(), d.getAnnulePar(), d.getMotifAnnulation());
        }
    }
}
