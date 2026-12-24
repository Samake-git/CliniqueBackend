package Gestion.Clinique.Samake.Assurance;

import Gestion.Clinique.Samake.Assurance.PriseEnCharge.Source;
import Gestion.Clinique.Samake.Hospitalisation.HospitalisationService;
import Gestion.Clinique.Samake.Hospitalisation.SejourRepository;
import Gestion.Clinique.Samake.Model.Patient;
import Gestion.Clinique.Samake.Model.ReglementFacture.Mode;
import Gestion.Clinique.Samake.Repository.PatientRepository;
import Gestion.Clinique.Samake.Repository.PrescriptionRepository;
import Gestion.Clinique.Samake.Repository.TicketRepository;
import Gestion.Clinique.Samake.Service.FacturationService;
import Gestion.Clinique.Samake.Service.FacturationService.Annulation;
import Gestion.Clinique.Samake.Service.FacturationService.Encaissement;
import Gestion.Clinique.Samake.Service.PharmacieService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;

/**
 * Tiers payant : organismes et conventions, droits des patients, prises en charge sur les documents de la structure,
 * bordereaux envoyés aux organismes et suivi de leurs paiements.
 */
@Service
@Transactional(readOnly = true)
public class AssuranceService {
    static final ZoneId ZONE = ZoneId.of("Africa/Bamako");

    private final OrganismeRepository organismes;
    private final ConventionRepository conventions;
    private final CouvertureRepository couvertures;
    private final PriseEnChargeRepository prises;
    private final BordereauRepository bordereaux;
    private final RecouvrementRepository recouvrements;
    private final PatientRepository patients;
    private final TicketRepository tickets;
    private final PrescriptionRepository prescriptions;
    private final SejourRepository sejours;
    private final FacturationService facturation;
    private final PharmacieService pharmacie;
    private final HospitalisationService hospitalisation;

    public AssuranceService(OrganismeRepository organismes, ConventionRepository conventions, CouvertureRepository couvertures,
                            PriseEnChargeRepository prises, BordereauRepository bordereaux, RecouvrementRepository recouvrements,
                            PatientRepository patients, TicketRepository tickets, PrescriptionRepository prescriptions,
                            SejourRepository sejours, FacturationService facturation, PharmacieService pharmacie,
                            HospitalisationService hospitalisation) {
        this.organismes = organismes;
        this.conventions = conventions;
        this.couvertures = couvertures;
        this.prises = prises;
        this.bordereaux = bordereaux;
        this.recouvrements = recouvrements;
        this.patients = patients;
        this.tickets = tickets;
        this.prescriptions = prescriptions;
        this.sejours = sejours;
        this.facturation = facturation;
        this.pharmacie = pharmacie;
        this.hospitalisation = hospitalisation;
    }

    // ---------------------------------------------------------------- Organismes et conventions

    public List<VueOrganisme> organismes() {
        Map<Long, List<VueConvention>> parOrganisme = new HashMap<>();
        for (Convention c : conventions.toutes()) {
            parOrganisme.computeIfAbsent(c.getOrganisme().getId(), id -> new ArrayList<>()).add(new VueConvention(c));
        }
        return organismes.findAllByOrderByNomAscIdAsc().stream()
                .map(o -> new VueOrganisme(o, parOrganisme.getOrDefault(o.getId(), List.of()))).toList();
    }

    @Transactional
    public List<VueOrganisme> enregistrerOrganisme(Long id, FicheOrganisme fiche) {
        String nom = texte(fiche.nom(), 120);
        if (fiche.type() == null) throw erreur(HttpStatus.BAD_REQUEST, "Indiquez le type d’organisme.");
        boolean doublon = organismes.findAll().stream().anyMatch(o -> !o.getId().equals(id) && o.getNom().equalsIgnoreCase(nom));
        if (doublon) throw erreur(HttpStatus.CONFLICT, "Un organisme porte déjà ce nom.");
        int delai = fiche.delaiPaiementJours() == null ? 30 : fiche.delaiPaiementJours();
        if (delai < 0 || delai > 365) throw erreur(HttpStatus.BAD_REQUEST, "Le délai de paiement doit être compris entre 0 et 365 jours.");
        Organisme organisme = id == null ? organismes.save(new Organisme(nom, fiche.type()))
                : organismes.findById(id).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Organisme introuvable."));
        organisme.modifier(nom, fiche.type(), optionnel(fiche.telephone(), 30), optionnel(fiche.email(), 120),
                optionnel(fiche.adresse(), 200), delai, fiche.actif() == null || fiche.actif());
        organismes.flush();
        return organismes();
    }

    @Transactional
    public List<VueOrganisme> enregistrerConvention(Long id, FicheConvention fiche) {
        String nom = texte(fiche.nom(), 120);
        int actes = taux(fiche.tauxActes());
        int pharmacie = taux(fiche.tauxPharmacie());
        int hospitalisation = taux(fiche.tauxHospitalisation());
        Long plafond = fiche.plafondParDocument() == null ? null : montant(fiche.plafondParDocument(), 1);
        Convention convention;
        if (id == null) {
            if (fiche.organismeId() == null) throw erreur(HttpStatus.BAD_REQUEST, "Choisissez l’organisme.");
            Organisme organisme = organismes.findById(fiche.organismeId())
                    .orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Organisme introuvable."));
            convention = new Convention(organisme);
        } else {
            convention = conventions.findById(id).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Convention introuvable."));
        }
        convention.modifier(nom, actes, pharmacie, hospitalisation, plafond, fiche.actif() == null || fiche.actif());
        conventions.saveAndFlush(convention);
        return organismes();
    }

    // ---------------------------------------------------------------- Droits des patients

    public List<VueCouverture> couvertures(Long patientId) {
        patient(patientId);
        LocalDate jour = LocalDate.now(ZONE);
        return couvertures.duPatient(patientId).stream().map(c -> new VueCouverture(c, jour)).toList();
    }

    @Transactional
    public List<VueCouverture> ajouterCouverture(Long patientId, FicheCouverture fiche, Long auteur) {
        Patient patient = patient(patientId);
        if (fiche.conventionId() == null) throw erreur(HttpStatus.BAD_REQUEST, "Choisissez la convention.");
        Convention convention = conventions.findById(fiche.conventionId())
                .orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Convention introuvable."));
        if (!convention.isActif() || !convention.getOrganisme().isActif()) {
            throw erreur(HttpStatus.CONFLICT, "Cette convention n’est plus active.");
        }
        LocalDate debut = fiche.debut() == null ? LocalDate.now(ZONE) : fiche.debut();
        if (fiche.fin() != null && fiche.fin().isBefore(debut)) {
            throw erreur(HttpStatus.BAD_REQUEST, "La fin des droits précède leur début.");
        }
        Couverture.Qualite qualite = fiche.qualite() == null ? Couverture.Qualite.ASSURE_PRINCIPAL : fiche.qualite();
        String principal = optionnel(fiche.assurePrincipal(), 160);
        if (qualite != Couverture.Qualite.ASSURE_PRINCIPAL && principal == null) {
            throw erreur(HttpStatus.BAD_REQUEST, "Indiquez le nom de l’assuré principal.");
        }
        couvertures.saveAndFlush(new Couverture(patient, convention, texte(fiche.numeroAssure(), 60), qualite,
                principal, debut, fiche.fin(), auteur));
        return couvertures(patientId);
    }

    @Transactional
    public List<VueCouverture> resilierCouverture(Long id) {
        Couverture couverture = couvertures.findById(id).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Couverture introuvable."));
        if (couverture.getResilieeLe() == null) couverture.resilier();
        return couvertures(couverture.getPatient().getId());
    }

    // ---------------------------------------------------------------- Prises en charge

    public Optional<TiersPayant.Vue> priseEnCharge(Source source, Long id) {
        Document document = document(source, id);
        return prises.duDocument(source, id).map(p -> new TiersPayant.Vue(p, document.total()));
    }

    @Transactional
    public TiersPayant.Vue appliquer(Source source, Long id, Application demande, Long auteur) {
        verrouillerDocument(source, id);
        Document document = document(source, id);
        if (prises.duDocument(source, id).isPresent()) {
            throw erreur(HttpStatus.CONFLICT, "Ce document a déjà une prise en charge : retirez-la avant d’en appliquer une autre.");
        }
        if (demande.couvertureId() == null) throw erreur(HttpStatus.BAD_REQUEST, "Choisissez la couverture du patient.");
        Couverture couverture = couvertures.findById(demande.couvertureId())
                .orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Couverture introuvable."));
        if (!couverture.getPatient().getId().equals(document.patientId())) {
            throw erreur(HttpStatus.CONFLICT, "Cette couverture appartient à un autre patient.");
        }
        if (!couverture.valideLe(LocalDate.now(ZONE))) throw erreur(HttpStatus.CONFLICT, "Les droits de ce patient ne sont pas valides aujourd’hui.");
        if (!couverture.getConvention().isActif() || !couverture.getConvention().getOrganisme().isActif()) {
            throw erreur(HttpStatus.CONFLICT, "Cette convention n’est plus active.");
        }
        PriseEnCharge prise = new PriseEnCharge(source, id, couverture, optionnel(demande.numeroBon(), 60), document.patient(), auteur);
        if (document.encaisse() > document.total() - prise.partPour(document.total())) {
            throw erreur(HttpStatus.CONFLICT, "Le patient a déjà réglé plus que sa part : annulez d’abord un règlement en caisse.");
        }
        prises.saveAndFlush(prise);
        if (source == Source.FACTURE) facturation.priseEnChargeModifiee(id);
        return new TiersPayant.Vue(prise, document.total());
    }

    @Transactional
    public void retirer(Source source, Long id) {
        verrouillerDocument(source, id);
        PriseEnCharge prise = prises.duDocument(source, id)
                .orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Aucune prise en charge sur ce document."));
        if (prise.getBordereau() != null) {
            throw erreur(HttpStatus.CONFLICT, "Cette prise en charge figure sur le bordereau " + prise.getBordereau().getNumero() + ".");
        }
        prises.delete(prise);
        prises.flush();
        if (source == Source.FACTURE) facturation.priseEnChargeModifiee(id);
    }

    // ---------------------------------------------------------------- Bordereaux

    public List<ResumeBordereau> bordereaux() {
        Map<Long, List<PriseEnCharge>> lignes = new HashMap<>();
        for (PriseEnCharge p : prises.facturees()) lignes.computeIfAbsent(p.getBordereau().getId(), b -> new ArrayList<>()).add(p);
        Map<Long, Long> recus = new HashMap<>();
        for (Recouvrement r : recouvrements.findByAnnuleLeIsNull()) recus.merge(r.getBordereau().getId(), r.getMontant(), Long::sum);
        LocalDate jour = LocalDate.now(ZONE);
        return bordereaux.tous().stream().map(b -> new ResumeBordereau(b, lignes.getOrDefault(b.getId(), List.of()),
                recus.getOrDefault(b.getId(), 0L), jour)).toList();
    }

    public DetailBordereau bordereau(Long id) {
        Bordereau bordereau = bordereaux.findById(id).orElseThrow(AssuranceService::bordereauIntrouvable);
        List<PriseEnCharge> lignes = prises.findByBordereau_IdOrderByCreeLeAscIdAsc(id);
        List<Recouvrement> paiements = recouvrements.findByBordereau_IdOrderByIdAsc(id);
        long recu = paiements.stream().filter(r -> r.getAnnuleLe() == null).mapToLong(Recouvrement::getMontant).sum();
        return new DetailBordereau(new ResumeBordereau(bordereau, lignes, recu, LocalDate.now(ZONE)),
                bordereau.getOrganisme().getAdresse(), new VueOrganismePayeur(bordereau.getOrganisme()), lignes.stream().map(LigneBordereau::new).toList(),
                paiements.stream().map(RecuOrganisme::new).toList());
    }

    /** Documents d'un organisme prêts à être facturés : part du patient soldée et séjour terminé. */
    public List<LigneBordereau> aFacturer(Long organismeId) {
        organismes.findById(organismeId).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Organisme introuvable."));
        List<LigneBordereau> lignes = new ArrayList<>();
        List<PriseEnCharge> enAttente = prises.nonFacturees(organismeId);
        Map<Long, Document> documents = documents(enAttente);
        for (PriseEnCharge p : enAttente) {
            Document document = documents.get(p.getId());
            if (document == null) continue;
            lignes.add(new LigneBordereau(p, document.total(), p.partPour(document.total()), eligible(p, document)));
        }
        return lignes;
    }

    @Transactional
    public DetailBordereau creerBordereau(NouveauBordereau demande, Long auteur) {
        if (demande.organismeId() == null || demande.debut() == null || demande.fin() == null || demande.fin().isBefore(demande.debut())) {
            throw erreur(HttpStatus.BAD_REQUEST, "Choisissez l’organisme et une période valide.");
        }
        // Un seul bordereau à la fois par organisme : les mêmes documents ne partent jamais sur deux bordereaux.
        Organisme organisme = organismes.verrouiller(demande.organismeId())
                .orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Organisme introuvable."));
        Instant debut = demande.debut().atStartOfDay(ZONE).toInstant();
        Instant fin = demande.fin().plusDays(1).atStartOfDay(ZONE).toInstant();
        List<PriseEnCharge> verrouillees = new ArrayList<>();
        for (PriseEnCharge candidate : prises.aFacturer(organisme.getId(), debut, fin)) {
            PriseEnCharge prise = prises.verrouiller(candidate.getId()).orElseThrow();
            if (prise.getBordereau() == null) verrouillees.add(prise);
        }
        List<PriseEnCharge> retenues = new ArrayList<>();
        Map<Long, Long> totaux = new HashMap<>();
        Map<Long, Document> documents = documents(verrouillees);
        for (PriseEnCharge prise : verrouillees) {
            Document document = documents.get(prise.getId());
            if (document != null && eligible(prise, document)) {
                retenues.add(prise);
                totaux.put(prise.getId(), document.total());
            }
        }
        if (retenues.isEmpty()) {
            throw erreur(HttpStatus.CONFLICT, "Aucune prise en charge soldée côté patient sur cette période pour cet organisme.");
        }
        String prefixe = "BRD-" + LocalDate.now(ZONE).getYear() + "-";
        String dernier = bordereaux.dernierNumero(prefixe);
        String numero = prefixe + String.format("%04d", dernier == null ? 1 : Long.parseLong(dernier.substring(prefixe.length())) + 1);
        Bordereau bordereau = bordereaux.save(new Bordereau(numero, organisme, demande.debut(), demande.fin(), auteur));
        for (PriseEnCharge prise : retenues) prise.figer(bordereau, totaux.get(prise.getId()));
        bordereaux.flush();
        return bordereau(bordereau.getId());
    }

    @Transactional
    public DetailBordereau retirerLigne(Long id, Long priseId) {
        Bordereau bordereau = bordereauEnPreparation(id);
        PriseEnCharge prise = ligne(bordereau, priseId);
        prise.liberer();
        prises.flush();
        if (prises.findByBordereau_IdOrderByCreeLeAscIdAsc(id).isEmpty()) {
            bordereaux.delete(bordereau);
            return null;
        }
        return bordereau(id);
    }

    @Transactional
    public void abandonner(Long id) {
        Bordereau bordereau = bordereauEnPreparation(id);
        prises.findByBordereau_IdOrderByCreeLeAscIdAsc(id).forEach(PriseEnCharge::liberer);
        prises.flush();
        bordereaux.delete(bordereau);
    }

    @Transactional
    public DetailBordereau envoyer(Long id) {
        bordereauEnPreparation(id).envoyer(LocalDate.now(ZONE));
        return bordereau(id);
    }

    @Transactional
    public DetailBordereau rejeter(Long id, Long priseId, Rejet demande) {
        Bordereau bordereau = bordereaux.verrouiller(id).orElseThrow(AssuranceService::bordereauIntrouvable);
        if (bordereau.getStatut() != Bordereau.Statut.ENVOYE) {
            throw erreur(HttpStatus.CONFLICT, "Les rejets se saisissent sur un bordereau envoyé et pas encore réglé.");
        }
        PriseEnCharge prise = ligne(bordereau, priseId);
        long montant = demande.montant() == null ? 0 : montant(demande.montant(), 0);
        if (montant > prise.getMontantAssureur()) throw erreur(HttpStatus.BAD_REQUEST, "Le rejet dépasse la part facturée à l’organisme.");
        String motif = montant == 0 ? null : texte(demande.motif(), 300);
        prise.rejeter(montant, motif);
        prises.flush();
        actualiserStatut(bordereau);
        return bordereau(id);
    }

    @Transactional
    public DetailBordereau encaisser(Long id, Encaissement demande, Long caissier) {
        Bordereau bordereau = bordereaux.verrouiller(id).orElseThrow(AssuranceService::bordereauIntrouvable);
        if (bordereau.getStatut() == Bordereau.Statut.EN_PREPARATION) {
            throw erreur(HttpStatus.CONFLICT, "Envoyez d’abord le bordereau à l’organisme.");
        }
        if (demande.reference() == null || demande.mode() == null) {
            throw erreur(HttpStatus.BAD_REQUEST, "Indiquez un montant et un mode de règlement.");
        }
        long montant = montant(demande.montant(), 1);
        String externe = optionnel(demande.referenceExterne(), 80);
        if (externe == null && demande.mode() != Mode.ESPECES) {
            throw erreur(HttpStatus.BAD_REQUEST, "Indiquez la référence du virement, du chèque ou de la transaction.");
        }
        String reference = demande.reference().toString();
        List<Recouvrement> historique = recouvrements.findByBordereau_IdOrderByIdAsc(id);
        var precedent = historique.stream().filter(r -> reference.equals(r.getReferenceSaisie())).findFirst();
        if (precedent.isPresent()) {
            if (precedent.get().getMontant() != montant || precedent.get().getMode() != demande.mode()) {
                throw erreur(HttpStatus.CONFLICT, "Cette référence a déjà servi pour un autre paiement.");
            }
            return bordereau(id);
        }
        long attendu = prises.findByBordereau_IdOrderByCreeLeAscIdAsc(id).stream().mapToLong(PriseEnCharge::montantAccepte).sum();
        long recu = historique.stream().filter(r -> r.getAnnuleLe() == null).mapToLong(Recouvrement::getMontant).sum();
        if (montant > attendu - recu) throw erreur(HttpStatus.CONFLICT, "Le montant dépasse le reste dû par l’organisme.");
        recouvrements.saveAndFlush(new Recouvrement(bordereau, reference, montant, demande.mode(), caissier, externe));
        actualiserStatut(bordereau);
        return bordereau(id);
    }

    @Transactional
    public DetailBordereau annulerRecouvrement(Long id, Long recouvrementId, Annulation demande, Long caissier) {
        Bordereau bordereau = bordereaux.verrouiller(id).orElseThrow(AssuranceService::bordereauIntrouvable);
        String motif = texte(demande.motif(), 300);
        Recouvrement recouvrement = recouvrements.findByBordereau_IdOrderByIdAsc(id).stream()
                .filter(r -> r.getId().equals(recouvrementId)).findFirst()
                .orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Paiement introuvable."));
        if (recouvrement.getAnnuleLe() == null) recouvrement.annuler(caissier, motif);
        recouvrements.flush();
        actualiserStatut(bordereau);
        return bordereau(id);
    }

    /** Créances par organisme : part à facturer, facturée en attente de paiement et en retard. */
    public List<Creance> creances() {
        LocalDate jour = LocalDate.now(ZONE);
        Map<Long, long[]> sommes = new LinkedHashMap<>();
        List<Organisme> liste = organismes.findAllByOrderByNomAscIdAsc();
        for (Organisme o : liste) sommes.put(o.getId(), new long[5]);
        List<PriseEnCharge> nonFacturees = prises.findByBordereauIsNull();
        Map<Long, Document> documents = documents(nonFacturees);
        for (PriseEnCharge p : nonFacturees) {
            long[] s = sommes.get(p.getOrganisme().getId());
            Document document = documents.get(p.getId());
            if (s == null || document == null) continue;
            s[0] += p.partPour(document.total());
            s[1]++;
        }
        for (ResumeBordereau b : bordereaux()) {
            if (b.statut() == Bordereau.Statut.EN_PREPARATION) continue;
            long[] s = sommes.get(b.organismeId());
            if (s == null) continue;
            s[2] += b.reste();
            if (b.enRetard()) s[3] += b.reste();
            s[4] += b.recu();
        }
        return liste.stream().map(o -> {
            long[] s = sommes.get(o.getId());
            return new Creance(o.getId(), o.getNom(), o.getType(), s[0], s[1], s[2], s[3], s[4]);
        }).toList();
    }

    // ---------------------------------------------------------------- Outils

    private void actualiserStatut(Bordereau bordereau) {
        long attendu = prises.findByBordereau_IdOrderByCreeLeAscIdAsc(bordereau.getId()).stream()
                .mapToLong(PriseEnCharge::montantAccepte).sum();
        long recu = recouvrements.findByBordereau_IdOrderByIdAsc(bordereau.getId()).stream()
                .filter(r -> r.getAnnuleLe() == null).mapToLong(Recouvrement::getMontant).sum();
        bordereau.solder(recu >= attendu);
    }

    private boolean eligible(PriseEnCharge prise, Document document) {
        return document.clos() && document.total() > 0 && prise.partPour(document.total()) > 0
                && document.total() - prise.partPour(document.total()) - document.encaisse() <= 0;
    }

    private Bordereau bordereauEnPreparation(Long id) {
        Bordereau bordereau = bordereaux.verrouiller(id).orElseThrow(AssuranceService::bordereauIntrouvable);
        if (bordereau.getStatut() != Bordereau.Statut.EN_PREPARATION) {
            throw erreur(HttpStatus.CONFLICT, "Ce bordereau a déjà été envoyé à l’organisme.");
        }
        return bordereau;
    }

    private PriseEnCharge ligne(Bordereau bordereau, Long priseId) {
        return prises.findByBordereau_IdOrderByCreeLeAscIdAsc(bordereau.getId()).stream()
                .filter(p -> p.getId().equals(priseId)).findFirst()
                .orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Ligne introuvable sur ce bordereau."));
    }

    private void verrouillerDocument(Source source, Long id) {
        boolean trouve = switch (source) {
            case FACTURE -> tickets.findForUpdateById(id).isPresent();
            case ORDONNANCE -> id <= Integer.MAX_VALUE && prescriptions.findForUpdateById(id.intValue()).isPresent();
            case SEJOUR -> sejours.verrouiller(id).isPresent();
        };
        if (!trouve) throw erreur(HttpStatus.NOT_FOUND, "Document introuvable.");
    }

    /** Montants de plusieurs documents, par numéro de prise en charge : quelques lectures en tout, même pour un mois entier. */
    private Map<Long, Document> documents(List<PriseEnCharge> liste) {
        Map<Source, Map<Long, Document>> parSource = new java.util.EnumMap<>(Source.class);
        for (Source source : Source.values()) {
            List<Long> ids = liste.stream().filter(p -> p.getSource() == source).map(PriseEnCharge::getSourceId).toList();
            Map<Long, Document> lus = new HashMap<>();
            parSource.put(source, lus);
            if (ids.isEmpty()) continue;
            switch (source) {
                case FACTURE -> {
                    var visites = tickets.avecPatient(ids);
                    var dus = facturation.dus(visites);
                    visites.forEach(t -> lus.put(t.getId(), new Document(t.getPatient().getId(), nom(t.getPatient().getPrenom(), t.getPatient().getNom()),
                            dus.get(t.getId()).total(), dus.get(t.getId()).encaisse(), true)));
                }
                case ORDONNANCE -> pharmacie.consulter(ids.stream().map(Math::toIntExact).toList()).forEach(o -> lus.put((long) o.id(),
                        new Document(o.patientId(), o.patient(), o.facturation().total(), o.facturation().encaisse(), true)));
                case SEJOUR -> hospitalisation.consulter(sejours.avecPatient(ids)).forEach(s -> lus.put(s.id(),
                        new Document(s.patientId(), s.patient(), s.facturation().total(), s.facturation().encaisse(), !s.enCours())));
            }
        }
        Map<Long, Document> documents = new HashMap<>();
        for (PriseEnCharge p : liste) {
            Document document = parSource.get(p.getSource()).get(p.getSourceId());
            if (document != null) documents.put(p.getId(), document);
        }
        return documents;
    }

    /** Montants d'un document vus par sa caisse : total, déjà encaissé auprès du patient, et s'il est clôturé. */
    private Document document(Source source, Long id) {
        return switch (source) {
            case FACTURE -> {
                var dossier = facturation.consulter(id);
                if (dossier.facture() == null) throw erreur(HttpStatus.CONFLICT, "Ouvrez d’abord la facture de cette visite.");
                var f = dossier.facture();
                yield new Document(dossier.visite().patientId(), nom(dossier.visite().prenom(), dossier.visite().nom()),
                        f.total(), f.encaisse(), true);
            }
            case ORDONNANCE -> {
                if (id > Integer.MAX_VALUE) throw erreur(HttpStatus.NOT_FOUND, "Ordonnance introuvable.");
                var ordonnance = pharmacie.consulter(id.intValue());
                if (ordonnance.patientId() == null) throw erreur(HttpStatus.CONFLICT, "Cette ordonnance n’a pas de patient.");
                yield new Document(ordonnance.patientId(), ordonnance.patient(), ordonnance.facturation().total(),
                        ordonnance.facturation().encaisse(), true);
            }
            case SEJOUR -> {
                var sejour = hospitalisation.consulter(id);
                yield new Document(sejour.patientId(), sejour.patient(), sejour.facturation().total(),
                        sejour.facturation().encaisse(), !sejour.enCours());
            }
        };
    }

    private Patient patient(Long id) {
        return patients.findById(id).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Patient introuvable."));
    }

    private static String nom(String prenom, String nom) {
        return ((prenom == null ? "" : prenom) + " " + (nom == null ? "" : nom)).strip();
    }

    private static int taux(Integer valeur) {
        if (valeur == null || valeur < 0 || valeur > 100) throw erreur(HttpStatus.BAD_REQUEST, "Un taux est compris entre 0 et 100 %.");
        return valeur;
    }

    private static long montant(BigDecimal valeur, long minimum) {
        if (valeur == null || valeur.compareTo(BigDecimal.valueOf(minimum)) < 0 || valeur.compareTo(BigDecimal.valueOf(10_000_000_000L)) > 0
                || valeur.stripTrailingZeros().scale() > 0) {
            throw erreur(HttpStatus.BAD_REQUEST, "Le montant doit être un nombre entier de FCFA.");
        }
        return valeur.longValueExact();
    }

    private static String texte(String valeur, int maximum) {
        if (valeur == null || valeur.isBlank() || valeur.strip().length() > maximum) {
            throw erreur(HttpStatus.BAD_REQUEST, "Vérifiez les informations saisies.");
        }
        return valeur.strip();
    }

    private static String optionnel(String valeur, int maximum) {
        return valeur == null || valeur.isBlank() ? null : texte(valeur, maximum);
    }

    private static ResponseStatusException bordereauIntrouvable() {
        return erreur(HttpStatus.NOT_FOUND, "Bordereau introuvable.");
    }

    private static ResponseStatusException erreur(HttpStatus code, String message) {
        return new ResponseStatusException(code, message);
    }

    // ---------------------------------------------------------------- Demandes et vues

    private record Document(Long patientId, String patient, long total, long encaisse, boolean clos) {}

    public record FicheOrganisme(String nom, Organisme.Type type, String telephone, String email, String adresse,
                                 Integer delaiPaiementJours, Boolean actif) {}
    public record FicheConvention(Long organismeId, String nom, Integer tauxActes, Integer tauxPharmacie,
                                  Integer tauxHospitalisation, BigDecimal plafondParDocument, Boolean actif) {}
    public record FicheCouverture(Long conventionId, String numeroAssure, Couverture.Qualite qualite, String assurePrincipal,
                                  LocalDate debut, LocalDate fin) {}
    public record Application(Long couvertureId, String numeroBon) {}
    public record NouveauBordereau(Long organismeId, LocalDate debut, LocalDate fin) {}
    public record Rejet(BigDecimal montant, String motif) {}

    public record VueConvention(Long id, Long organismeId, String nom, int tauxActes, int tauxPharmacie, int tauxHospitalisation,
                                Long plafondParDocument, boolean actif) {
        VueConvention(Convention c) {
            this(c.getId(), c.getOrganisme().getId(), c.getNom(), c.getTauxActes(), c.getTauxPharmacie(), c.getTauxHospitalisation(),
                    c.getPlafondParDocument(), c.isActif());
        }
    }
    public record VueOrganisme(Long id, String nom, Organisme.Type type, String telephone, String email, String adresse,
                               int delaiPaiementJours, boolean actif, List<VueConvention> conventions) {
        VueOrganisme(Organisme o, List<VueConvention> conventions) {
            this(o.getId(), o.getNom(), o.getType(), o.getTelephone(), o.getEmail(), o.getAdresse(), o.getDelaiPaiementJours(),
                    o.isActif(), conventions);
        }
    }
    public record VueCouverture(Long id, Long conventionId, String organisme, String convention, String numeroAssure,
                                Couverture.Qualite qualite, String assurePrincipal, LocalDate debut, LocalDate fin, boolean resiliee,
                                boolean valide, int tauxActes, int tauxPharmacie, int tauxHospitalisation, Long plafondParDocument) {
        VueCouverture(Couverture c, LocalDate jour) {
            this(c.getId(), c.getConvention().getId(), c.getConvention().getOrganisme().getNom(), c.getConvention().getNom(),
                    c.getNumeroAssure(), c.getQualite(), c.getAssurePrincipal(), c.getDebut(), c.getFin(), c.getResilieeLe() != null,
                    c.valideLe(jour) && c.getConvention().isActif() && c.getConvention().getOrganisme().isActif(),
                    c.getConvention().getTauxActes(), c.getConvention().getTauxPharmacie(), c.getConvention().getTauxHospitalisation(),
                    c.getConvention().getPlafondParDocument());
        }
    }
    public record LigneBordereau(Long id, Source source, Long sourceId, String patient, String numeroAssure, String numeroBon,
                                 Instant date, int taux, long montantDocument, long montantAssureur, long montantRejete,
                                 String motifRejet, boolean pret, Couverture.Qualite qualite, String assurePrincipal, String convention) {
        LigneBordereau(PriseEnCharge p) {
            this(p.getId(), p.getSource(), p.getSourceId(), p.getPatient(), p.getCouverture().getNumeroAssure(), p.getNumeroBon(),
                    p.getCreeLe(), p.getTaux(), p.getMontantDocument(), p.getMontantAssureur(), p.getMontantRejete(), p.getMotifRejet(), true,
                    p.getCouverture().getQualite(), p.getCouverture().getAssurePrincipal(), p.getCouverture().getConvention().getNom());
        }
        LigneBordereau(PriseEnCharge p, long total, long part, boolean pret) {
            this(p.getId(), p.getSource(), p.getSourceId(), p.getPatient(), p.getCouverture().getNumeroAssure(), p.getNumeroBon(),
                    p.getCreeLe(), p.getTaux(), total, part, 0, null, pret,
                    p.getCouverture().getQualite(), p.getCouverture().getAssurePrincipal(), p.getCouverture().getConvention().getNom());
        }
    }
    public record ResumeBordereau(Long id, String numero, Long organismeId, String organisme, LocalDate debut, LocalDate fin,
                                  Bordereau.Statut statut, int nombre, long montant, long rejete, long accepte, long recu, long reste,
                                  Instant creeLe, Instant envoyeLe, LocalDate echeance, boolean enRetard) {
        ResumeBordereau(Bordereau b, List<PriseEnCharge> lignes, long recu, LocalDate jour) {
            this(b, lignes.size(), lignes.stream().mapToLong(PriseEnCharge::getMontantAssureur).sum(),
                    lignes.stream().mapToLong(PriseEnCharge::getMontantRejete).sum(), recu, jour);
        }
        private ResumeBordereau(Bordereau b, int nombre, long montant, long rejete, long recu, LocalDate jour) {
            this(b.getId(), b.getNumero(), b.getOrganisme().getId(), b.getOrganisme().getNom(), b.getDebut(), b.getFin(), b.getStatut(),
                    nombre, montant, rejete, montant - rejete, recu, montant - rejete - recu, b.getCreeLe(), b.getEnvoyeLe(),
                    b.getEcheance(), b.getStatut() == Bordereau.Statut.ENVOYE && b.getEcheance() != null && b.getEcheance().isBefore(jour)
                            && montant - rejete - recu > 0);
        }
    }
    public record RecuOrganisme(Long id, long montant, Mode mode, Instant datePaiement, String referenceExterne, Instant annuleLe,
                                String motifAnnulation) {
        RecuOrganisme(Recouvrement r) {
            this(r.getId(), r.getMontant(), r.getMode(), r.getDatePaiement(), r.getReferenceExterne(), r.getAnnuleLe(),
                    r.getMotifAnnulation());
        }
    }
    /** Destinataire imprimé sur le bordereau. */
    public record VueOrganismePayeur(Organisme.Type type, String telephone, String email, String adresse, int delaiPaiementJours) {
        VueOrganismePayeur(Organisme o) { this(o.getType(), o.getTelephone(), o.getEmail(), o.getAdresse(), o.getDelaiPaiementJours()); }
    }
    public record DetailBordereau(ResumeBordereau resume, String adresseOrganisme, VueOrganismePayeur destinataire, List<LigneBordereau> lignes,
                                  List<RecuOrganisme> paiements) {}
    public record Creance(Long organismeId, String organisme, Organisme.Type type, long aFacturer, long documentsAFacturer,
                          long enAttente, long enRetard, long recu) {}
}
