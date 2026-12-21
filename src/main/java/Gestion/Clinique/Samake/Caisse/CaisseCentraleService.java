package Gestion.Clinique.Samake.Caisse;

import Gestion.Clinique.Samake.Hospitalisation.HospitalisationService;
import Gestion.Clinique.Samake.Hospitalisation.ReglementSejourRepository;
import Gestion.Clinique.Samake.Hospitalisation.SejourRepository;
import Gestion.Clinique.Samake.Model.ModuleStructure;
import Gestion.Clinique.Samake.Model.Patient;
import Gestion.Clinique.Samake.Model.ReglementFacture.Mode;
import Gestion.Clinique.Samake.Model.Structure;
import Gestion.Clinique.Samake.Model.Ticket;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Reeducation.ReeducationService;
import Gestion.Clinique.Samake.Reeducation.ReglementReeducationRepository;
import Gestion.Clinique.Samake.Repository.DelivranceRepository;
import Gestion.Clinique.Samake.Repository.PatientRepository;
import Gestion.Clinique.Samake.Repository.ReglementFactureRepository;
import Gestion.Clinique.Samake.Repository.ReglementPharmacieRepository;
import Gestion.Clinique.Samake.Repository.TicketRepository;
import Gestion.Clinique.Samake.Service.FacturationService;
import Gestion.Clinique.Samake.Service.FacturationService.Annulation;
import Gestion.Clinique.Samake.Service.FacturationService.Encaissement;
import Gestion.Clinique.Samake.Service.OrdonnanceService;
import Gestion.Clinique.Samake.Service.PharmacieService;
import Gestion.Clinique.Samake.Service.StructureAccess;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * Caisse centrale : tous les paiements du patient passent ici. Chaque service crée ce qui est dû (visite et analyses,
 * médicaments servis, séjour, séances de kinésithérapie, actes de maternité) ; la caisse voit une seule file des impayés
 * par patient, encaisse en une fois et remet un reçu unique. Les règlements restent enregistrés dans chaque service, qui
 * voit ainsi « réglé / à régler à la caisse » sans jamais encaisser lui-même.
 */
@Service
@Transactional(readOnly = true)
public class CaisseCentraleService {
    static final ZoneId BAMAKO = ZoneId.of("Africa/Bamako");
    /** Une visite non payée plus ancienne est considérée comme abandonnée (le patient est reparti sans soins). */
    static final int JOURS_VISITES = 30;
    static final int JOURS_PHARMACIE = 120;
    static final int MAX_LIGNES = 30;

    /** Moyens de paiement définis par la structure (Orange Money, Wave, carte…). */
    @org.springframework.beans.factory.annotation.Autowired
    private ModesPaiementService modesPaiement;
    @org.springframework.beans.factory.annotation.Autowired
    private SessionsCaisseService sessionsCaisse;
    private final TicketRepository tickets;
    private final FacturationService facturation;
    private final PharmacieService pharmacie;
    private final DelivranceRepository delivrances;
    private final HospitalisationService hospitalisation;
    private final SejourRepository sejours;
    private final ReeducationService reeducation;
    private final PrestationsCaisse prestations;
    private final PatientRepository patients;
    private final RecuCaisseRepository recus;
    private final StructureAccess structures;
    private final ReglementFactureRepository reglementsFacture;
    private final ReglementPharmacieRepository reglementsPharmacie;
    private final ReglementSejourRepository reglementsSejour;
    private final ReglementReeducationRepository reglementsReeducation;
    private final ReglementPrestationRepository reglementsPrestation;

    public CaisseCentraleService(TicketRepository tickets, FacturationService facturation, PharmacieService pharmacie,
                                 DelivranceRepository delivrances, HospitalisationService hospitalisation, SejourRepository sejours,
                                 ReeducationService reeducation, PrestationsCaisse prestations, PatientRepository patients,
                                 RecuCaisseRepository recus, StructureAccess structures, ReglementFactureRepository reglementsFacture,
                                 ReglementPharmacieRepository reglementsPharmacie, ReglementSejourRepository reglementsSejour,
                                 ReglementReeducationRepository reglementsReeducation, ReglementPrestationRepository reglementsPrestation) {
        this.tickets = tickets;
        this.facturation = facturation;
        this.pharmacie = pharmacie;
        this.delivrances = delivrances;
        this.hospitalisation = hospitalisation;
        this.sejours = sejours;
        this.reeducation = reeducation;
        this.prestations = prestations;
        this.patients = patients;
        this.recus = recus;
        this.structures = structures;
        this.reglementsFacture = reglementsFacture;
        this.reglementsPharmacie = reglementsPharmacie;
        this.reglementsSejour = reglementsSejour;
        this.reglementsReeducation = reglementsReeducation;
        this.reglementsPrestation = reglementsPrestation;
    }

    // ---------------------------------------------------------------- File des impayés

    /** Patients qui doivent de l'argent, le plus ancien d'abord (premier arrivé, premier servi). */
    public File file(String recherche) {
        String terme = normaliser(recherche == null ? "" : recherche);
        if (terme.length() > 100) throw erreur(HttpStatus.BAD_REQUEST, "Recherche trop longue.");
        Map<Long, List<Du>> parPatient = dettes(null).stream().collect(Collectors.groupingBy(Du::patientId, LinkedHashMap::new, Collectors.toList()));
        Map<Long, Patient> fiches = patients.findAllById(parPatient.keySet()).stream().collect(Collectors.toMap(Patient::getId, p -> p));
        List<PatientDu> liste = new ArrayList<>();
        parPatient.forEach((id, dus) -> {
            Patient patient = fiches.get(id);
            if (patient == null) return;
            VuePatient vue = vuePatient(patient);
            if (!terme.isEmpty() && !correspond(vue, dus, terme)) return;
            liste.add(new PatientDu(vue, dus.stream().mapToLong(Du::reste).sum(),
                    dus.stream().map(Du::depuis).filter(Objects::nonNull).min(Comparator.naturalOrder()).orElse(null),
                    dus.stream().map(Du::service).distinct().toList(), dus));
        });
        liste.sort(Comparator.comparing(PatientDu::depuis, Comparator.nullsLast(Comparator.naturalOrder())));
        return new File(liste, liste.stream().mapToLong(PatientDu::total).sum(), journal(LocalDate.now(BAMAKO)).totaux());
    }

    /** Tout ce qu'un patient doit, et ses derniers reçus. */
    public Situation situation(Long patientId) {
        Patient patient = patients.findById(patientId).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Patient introuvable."));
        List<Du> dus = dettes(patientId);
        List<VueRecu> derniers = recus.duPatient(patientId).stream().limit(10).map(this::vue).toList();
        return new Situation(vuePatient(patient), dus.stream().mapToLong(Du::reste).sum(), dus, derniers);
    }

    /**
     * Ce qui reste dû, toutes sources confondues. Chaque source n'est lue que si le module est souscrit.
     * {@code patientId} nul = tous les patients.
     */
    List<Du> dettes(Long patientId) {
        Structure structure = structures.current();
        List<Du> dus = new ArrayList<>();
        Date depuis = Date.from(LocalDate.now(BAMAKO).minusDays(JOURS_VISITES).atStartOfDay(BAMAKO).toInstant());
        for (Ticket ticket : tickets.nonSoldeesDepuis(depuis)) {
            if (patientId != null && !patientId.equals(ticket.getPatient().getId())) continue;
            var du = facturation.du(ticket);
            if (du.reste() <= 0) continue;
            String motif = ticket.getMotifConsultation() == null ? "Visite" : ticket.getMotifConsultation().getNom();
            long analyses = du.lignes().stream().filter(l -> l.analyseId() != null).count();
            dus.add(new Du(SourceDu.VISITE, ticket.getId(), SourceDu.VISITE.service(),
                    "Visite nº " + ticket.getId() + " · " + motif + (analyses > 0 ? " + " + analyses + " analyse" + (analyses > 1 ? "s" : "") : ""),
                    du.lignes().stream().map(l -> l.libelle() + " : " + fcfa(l.montant())).toList(),
                    ticket.getDateCreation() == null ? null : ticket.getDateCreation().toInstant(),
                    du.total(), du.partAssureur(), du.encaisse(), du.reste(), du.reste(), ticket.getPatient().getId(),
                    du.lignes().stream().map(l -> Detail.de(l.libelle(), l.quantite(), l.prixUnitaire())).toList()));
        }
        if (structure.moduleActif(ModuleStructure.PHARMACIE)) {
            Instant debut = LocalDate.now(BAMAKO).minusDays(JOURS_PHARMACIE).atStartOfDay(BAMAKO).toInstant();
            for (Integer id : delivrances.ordonnancesServiesDepuis(debut)) {
                var ordonnance = pharmacie.consulter(id);
                if (ordonnance.patientId() == null || ordonnance.facturation().reste() <= 0) continue;
                if (patientId != null && !patientId.equals(ordonnance.patientId())) continue;
                var f = ordonnance.facturation();
                Instant premiere = ordonnance.lignes().stream().flatMap(l -> l.mouvements().stream())
                        .map(PharmacieService.Mouvement::horodatage).filter(Objects::nonNull).min(Comparator.naturalOrder()).orElse(null);
                dus.add(new Du(SourceDu.PHARMACIE, (long) id, SourceDu.PHARMACIE.service(), "Médicaments servis · ordonnance nº " + id,
                        ordonnance.lignes().stream().filter(l -> l.montant() > 0).map(l -> l.produit() + " (" + l.remise() + ") : " + fcfa(l.montant())).toList(),
                        premiere, f.total(), f.partAssureur(), f.encaisse(), f.reste(), f.reste(), ordonnance.patientId(),
                        ordonnance.lignes().stream().filter(l -> l.montant() > 0).map(CaisseCentraleService::detailMedicament).toList()));
            }
        }
        if (structure.moduleActif(ModuleStructure.HOSPITALISATION)) {
            List<Long> ids = new ArrayList<>();
            sejours.enCours("", "%", PageRequest.of(0, 500)).forEach(s -> ids.add(s.getId()));
            sejours.termines("", "%", PageRequest.of(0, 200)).forEach(s -> ids.add(s.getId()));
            for (Long id : ids) {
                var sejour = hospitalisation.consulter(id);
                if (sejour.facturation().reste() <= 0) continue;
                if (patientId != null && !patientId.equals(sejour.patientId())) continue;
                var f = sejour.facturation();
                dus.add(new Du(SourceDu.SEJOUR, id, SourceDu.SEJOUR.service(),
                        "Séjour · " + sejour.unite() + ", chambre " + sejour.chambre() + ", lit " + sejour.lit() + (sejour.enCours() ? " (en cours)" : ""),
                        List.of("Nuitées : " + fcfa(f.nuitees()), "Actes et soins : " + fcfa(f.actes())),
                        sejour.entreeLe(), f.total(), f.partAssureur(), f.encaisse(), f.reste(), f.reste(), sejour.patientId(),
                        detailsSejour(sejour)));
            }
        }
        if (structure.moduleActif(ModuleStructure.REEDUCATION)) {
            for (var resume : reeducation.aRegler()) {
                if (patientId != null && !patientId.equals(resume.patient().id())) continue;
                var dossier = reeducation.dossier(resume.id());
                var f = dossier.facturation();
                dus.add(new Du(SourceDu.REEDUCATION, resume.id(), SourceDu.REEDUCATION.service(),
                        "Kinésithérapie · " + (dossier.indication() == null ? dossier.specialiteLibelle() : dossier.indication()),
                        List.of(dossier.compteurs().realisees() + " séance(s) réalisée(s) sur " + dossier.compteurs().prevues(),
                                f.mode() == null ? "" : (f.forfait() != null ? "Forfait : " + fcfa(f.forfait()) : "Tarif de la séance : " + fcfa(f.tarifSeance()))),
                        dossier.creeLe(), f.du(), 0, f.encaisse(), f.reste(), Math.max(f.reste(), f.encaissable()), resume.patient().id(),
                        f.forfait() != null ? List.of(Detail.de("Forfait de rééducation (" + dossier.compteurs().prevues() + " séances prévues)", 1, f.forfait()))
                                : List.of(Detail.de("Séance de kinésithérapie réalisée", dossier.compteurs().realisees(), f.tarifSeance()))));
            }
        }
        for (PrestationCaisse p : prestations.aRegler()) {
            if (p.getActe().module() != null && !structure.moduleActif(p.getActe().module())) continue;
            if (patientId != null && !patientId.equals(p.getPatient().getId())) continue;
            var vue = prestations.vue(p);
            String service = p.getActe().module() == ModuleStructure.MATERNITE ? "Maternité" : SourceDu.PRESTATION.service();
            dus.add(new Du(SourceDu.PRESTATION, p.getId(), service, p.getLibelle(), List.of(), p.getCreeLe(),
                    vue.montant(), 0, vue.encaisse(), vue.reste(), vue.reste(), p.getPatient().getId(),
                    List.of(Detail.de(p.getActe().libelle(), 1, vue.montant()))));
        }
        return dus;
    }

    // ---------------------------------------------------------------- Encaissement

    /** Un passage à la caisse : plusieurs dettes du même patient réglées d'un coup, un seul reçu. Tout ou rien. */
    @Transactional
    public VueRecu encaisser(Long patientId, DemandeEncaissement demande, Utilisateur caissier) {
        if (demande == null || demande.reference() == null || demande.mode() == null) {
            throw erreur(HttpStatus.BAD_REQUEST, "Indiquez le mode de règlement.");
        }
        String reference = demande.reference().toString();
        var deja = recus.findByReferenceSaisie(reference);
        if (deja.isPresent()) {
            if (!deja.get().getPatient().getId().equals(patientId)) throw erreur(HttpStatus.CONFLICT, "Cette référence a déjà servi.");
            return vue(deja.get());
        }
        List<LigneDemandee> lignes = demande.lignes() == null ? List.of() : demande.lignes();
        if (lignes.isEmpty()) throw erreur(HttpStatus.BAD_REQUEST, "Choisissez au moins un élément à encaisser.");
        if (lignes.size() > MAX_LIGNES) throw erreur(HttpStatus.BAD_REQUEST, "Trop d’éléments dans un même reçu.");
        String externe = demande.referenceExterne() == null ? null : demande.referenceExterne().strip();
        if (externe != null && externe.isEmpty()) externe = null;
        if (externe != null && externe.length() > 80) throw erreur(HttpStatus.BAD_REQUEST, "Référence de transaction trop longue.");
        ModePaiementStructure moyen = demande.modePaiementId() == null ? null : modesPaiement.pourEncaisser(demande.modePaiementId(), demande.mode());
        if (externe == null && (demande.mode() == Mode.MOBILE_MONEY || demande.mode() == Mode.VIREMENT
                || (moyen != null && moyen.isReferenceObligatoire()))) {
            throw erreur(HttpStatus.BAD_REQUEST, "Indiquez la référence de la transaction (SMS de l’opérateur, ticket du terminal ou avis de virement).");
        }
        Patient patient = patients.findById(patientId).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Patient introuvable."));
        Map<String, Du> dus = dettes(patientId).stream().collect(Collectors.toMap(d -> d.source() + ":" + d.id(), d -> d));
        Set<String> vus = new HashSet<>();
        long total = 0;
        for (LigneDemandee ligne : lignes) {
            if (ligne == null || ligne.source() == null || ligne.id() == null) throw erreur(HttpStatus.BAD_REQUEST, "Élément à encaisser invalide.");
            Du du = dus.get(ligne.source() + ":" + ligne.id());
            if (du == null) throw erreur(HttpStatus.CONFLICT, "Un élément n’est plus à payer pour ce patient. Actualisez la file.");
            if (!vus.add(ligne.source() + ":" + ligne.id())) throw erreur(HttpStatus.BAD_REQUEST, "Un élément apparaît deux fois.");
            long montant = entier(ligne.montant());
            if (montant > du.maximum()) throw erreur(HttpStatus.CONFLICT, "Le montant dépasse ce qui reste à payer pour « " + du.libelle() + " ».");
            total += montant;
        }
        Long remis = null;
        if (demande.remis() != null && demande.mode() == Mode.ESPECES) {
            remis = entier(demande.remis());
            if (remis < total) throw erreur(HttpStatus.BAD_REQUEST, "La somme remise ne couvre pas le total.");
        }
        String nom = caissier == null ? null : ((caissier.getPrenom() == null ? "" : caissier.getPrenom()) + " "
                + (caissier.getNom() == null ? "" : caissier.getNom())).strip();
        Long caissierId = caissier == null ? null : caissier.getId();
        RecuCaisse recu = new RecuCaisse(patient, reference, demande.mode(), externe, remis, caissierId, nom);
        if (moyen != null) recu.setModeLibelle(moyen.getLibelle());
        SessionCaisse session = sessionsCaisse.pourEncaisser(caissier);
        if (session != null) recu.setSessionId(session.getId());
        for (LigneDemandee ligne : lignes) {
            Du du = dus.get(ligne.source() + ":" + ligne.id());
            long montant = entier(ligne.montant());
            String derivee = UUID.nameUUIDFromBytes((reference + ":" + ligne.source() + ":" + ligne.id()).getBytes(StandardCharsets.UTF_8)).toString();
            Encaissement encaissement = new Encaissement(BigDecimal.valueOf(montant), demande.mode(), UUID.fromString(derivee), externe);
            Long reglement = switch (ligne.source()) {
                case VISITE -> {
                    facturation.encaisserVisite(ligne.id(), encaissement, caissierId);
                    yield id(() -> reglementsFacture.findFirstByReferenceSaisie(derivee).map(r -> r.getId()));
                }
                case PHARMACIE -> {
                    pharmacie.encaisser(Math.toIntExact(ligne.id()), encaissement, caissierId);
                    yield id(() -> reglementsPharmacie.findFirstByReferenceSaisie(derivee).map(r -> r.getId()));
                }
                case SEJOUR -> {
                    hospitalisation.encaisser(ligne.id(), encaissement, caissierId);
                    yield id(() -> reglementsSejour.findFirstByReferenceSaisie(derivee).map(r -> r.getId()));
                }
                case REEDUCATION -> {
                    reeducation.encaisser(ligne.id(), encaissement, caissierId);
                    yield id(() -> reglementsReeducation.findFirstByReferenceSaisie(derivee).map(r -> r.getId()));
                }
                case PRESTATION -> prestations.encaisser(ligne.id(), encaissement, caissierId).getId();
            };
            recu.ajouter(new RecuCaisse.Ligne(ligne.source(), ligne.id(), reglement, du.libelle().length() > 160 ? du.libelle().substring(0, 160) : du.libelle(),
                    montant, Math.max(0, du.reste() - montant), du.total(), du.partAssureur(), du.encaisse()));
            // Le détail est figé au moment du paiement : le reçu ne change plus, même si la facture évolue ensuite.
            int index = recu.getLignes().size() - 1;
            for (Detail d : du.elements()) {
                recu.detailler(new RecuCaisse.Detail(index, d.libelle(), d.quantite(), d.prixUnitaire(), d.montant()));
            }
        }
        return vue(recus.saveAndFlush(recu));
    }

    /** Annule tout le reçu : chaque règlement est annulé dans son service, la dette réapparaît dans la file. */
    @Transactional
    public VueRecu annuler(Long recuId, Annulation demande, Long caissier) { return annuler(recuId, demande, caissier, true); }

    public VueRecu annuler(Long recuId, Annulation demande, Long caissier, boolean direction) {
        if (demande == null || demande.motif() == null || demande.motif().isBlank() || demande.motif().strip().length() > 300) {
            throw erreur(HttpStatus.BAD_REQUEST, "Indiquez le motif de l’annulation.");
        }
        RecuCaisse recu = recus.findById(recuId).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Reçu introuvable."));
        if (recu.getAnnuleLe() != null) return vue(recu);
        sessionsCaisse.verifierAnnulation(recu, direction);
        Annulation motif = new Annulation(demande.motif().strip());
        for (RecuCaisse.Ligne ligne : recu.getLignes()) {
            if (ligne.getReglementId() == null) continue;
            switch (ligne.getSource()) {
                case VISITE -> facturation.annuler(ligne.getSourceId(), ligne.getReglementId(), motif, caissier);
                case PHARMACIE -> pharmacie.annulerReglement(Math.toIntExact(ligne.getSourceId()), ligne.getReglementId(), motif, caissier);
                case SEJOUR -> hospitalisation.annulerReglement(ligne.getSourceId(), ligne.getReglementId(), motif, caissier);
                case REEDUCATION -> reeducation.annulerReglement(ligne.getSourceId(), ligne.getReglementId(), motif, caissier);
                case PRESTATION -> prestations.annulerReglement(ligne.getReglementId(), motif, caissier);
            }
        }
        recu.annuler(caissier, motif.motif());
        return vue(recu);
    }

    // ---------------------------------------------------------------- Reçus et journal

    public VueRecu recu(Long id) {
        return vue(recus.findById(id).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Reçu introuvable.")));
    }

    /** Journal de caisse d'une journée : reçus, totaux par mode, par service et par caissier (reçus annulés exclus). */
    public Journal journal(LocalDate jour) {
        LocalDate date = jour == null ? LocalDate.now(BAMAKO) : jour;
        List<RecuCaisse> liste = recus.duJour(date.atStartOfDay(BAMAKO).toInstant(), date.plusDays(1).atStartOfDay(BAMAKO).toInstant());
        List<RecuCaisse> valides = liste.stream().filter(r -> r.getAnnuleLe() == null).toList();
        Map<String, Long> parMode = new LinkedHashMap<>();
        for (Mode mode : Mode.values()) parMode.put(mode.name(), 0L);
        valides.forEach(r -> parMode.merge(r.getMode().name(), r.getTotal(), Long::sum));
        Map<String, Long> parService = new LinkedHashMap<>();
        valides.forEach(r -> r.getLignes().forEach(l -> parService.merge(service(l.getSource()), l.getMontant(), Long::sum)));
        Map<String, Long> parCaissier = new LinkedHashMap<>();
        valides.forEach(r -> parCaissier.merge(r.getCaissierNom() == null || r.getCaissierNom().isBlank() ? "Caisse" : r.getCaissierNom(),
                r.getTotal(), Long::sum));
        Map<String, Long> parMoyen = new LinkedHashMap<>();
        valides.forEach(r -> parMoyen.merge(r.getModeLibelle() != null ? r.getModeLibelle() : ModesPaiementService.libelleFamille(r.getMode()),
                r.getTotal(), Long::sum));
        long total = valides.stream().mapToLong(RecuCaisse::getTotal).sum();
        return new Journal(date, liste.stream().map(this::vue).toList(),
                new Totaux(total, valides.size(), liste.size() - valides.size(), parMode, parService, parCaissier, parMoyen));
    }

    public VueRecu vueRecu(RecuCaisse r) { return vue(r); }

    private VueRecu vue(RecuCaisse r) {
        Patient p = r.getPatient();
        return new VueRecu(r.getId(), r.numero(), vuePatient(p), r.getEmisLe(), r.getMode(), r.getReferenceExterne(), r.getTotal(),
                r.getRemis(), r.getRemis() == null ? null : r.getRemis() - r.getTotal(), r.getCaissierNom(),
                java.util.stream.IntStream.range(0, r.getLignes().size()).mapToObj(i -> {
                    RecuCaisse.Ligne l = r.getLignes().get(i);
                    List<Detail> details = r.getDetails().stream().filter(d -> d.getLigne() == i)
                            .map(d -> new Detail(d.getLibelle(), d.getQuantite(), d.getPrixUnitaire(), d.getMontant())).toList();
                    return new VueLigneRecu(l.getSource(), service(l.getSource()), l.getSourceId(), l.getLibelle(), l.getMontant(), l.getResteApres(),
                            details, l.getTotalPrestation() == null ? l.getMontant() + l.getResteApres() : l.getTotalPrestation(),
                            l.getPartAssureur() == null ? 0 : l.getPartAssureur(), l.getDejaPaye() == null ? 0 : l.getDejaPaye());
                }).toList(),
                r.getAnnuleLe(), r.getMotifAnnulation(),
                r.getModeLibelle() != null ? r.getModeLibelle() : ModesPaiementService.libelleFamille(r.getMode()));
    }

    private static String service(SourceDu source) { return source == SourceDu.PRESTATION ? "Maternité" : source.service(); }

    private VuePatient vuePatient(Patient p) {
        return new VuePatient(p.getId(), ((p.getPrenom() == null ? "" : p.getPrenom()) + " " + (p.getNom() == null ? "" : p.getNom())).strip(),
                p.getNumeroDossier(), OrdonnanceService.libelleSexe(p.getSexe()), OrdonnanceService.age(p), p.getPhone());
    }

    private static boolean correspond(VuePatient p, List<Du> dus, String terme) {
        String texte = normaliser(p.nom() + " " + (p.numeroDossier() == null ? "" : p.numeroDossier()) + " "
                + (p.telephone() == null ? "" : p.telephone()));
        if (texte.contains(terme)) return true;
        return dus.stream().anyMatch(d -> String.valueOf(d.id()).equals(terme));
    }

    private static String normaliser(String texte) {
        return Normalizer.normalize(texte.strip().toLowerCase(Locale.ROOT), Normalizer.Form.NFD).replaceAll("\\p{M}", "");
    }

    /** Médicament servi : quantité remise et prix unitaire du lot (un seul prix si tous les lots ont le même). */
    private static Detail detailMedicament(PharmacieService.Ligne l) {
        String nom = l.produit() + (l.dosage() == null || l.dosage().isBlank() ? "" : " " + l.dosage());
        var prix = l.mouvements().stream().filter(m -> m.annuleLe() == null && m.prixUnitaire() != null)
                .map(PharmacieService.Mouvement::prixUnitaire).distinct().toList();
        Long unitaire = prix.size() == 1 ? prix.get(0) : (l.remise() > 0 && l.montant() % l.remise() == 0 ? l.montant() / l.remise() : null);
        return new Detail(nom, l.remise() > 0 ? l.remise() : null, unitaire, l.montant());
    }

    private static List<Detail> detailsSejour(HospitalisationService.Dossier sejour) {
        List<Detail> details = new ArrayList<>();
        for (var p : sejour.placements()) {
            details.add(Detail.de("Nuitée · " + p.unite() + ", chambre " + p.chambre() + ", lit " + p.lit(), p.nuits(), p.tarifNuitee()));
        }
        for (var a : sejour.actes()) {
            if (a.annuleLe() == null) details.add(Detail.de(a.libelle(), a.quantite(), a.prixUnitaire()));
        }
        return details;
    }

    private static Long id(Supplier<Optional<Long>> lecture) {
        return lecture.get().orElseThrow(() -> erreur(HttpStatus.INTERNAL_SERVER_ERROR, "Règlement introuvable après l’encaissement."));
    }

    private static long entier(BigDecimal valeur) {
        if (valeur == null || valeur.signum() <= 0 || valeur.stripTrailingZeros().scale() > 0
                || valeur.compareTo(BigDecimal.valueOf(10_000_000_000L)) > 0) {
            throw erreur(HttpStatus.BAD_REQUEST, "Les montants doivent être des nombres entiers de FCFA, supérieurs à 0.");
        }
        return valeur.longValueExact();
    }

    private static String fcfa(long montant) {
        return String.format(Locale.FRANCE, "%,d FCFA", montant).replace(' ', ' ').replace(' ', ' ');
    }

    private static ResponseStatusException erreur(HttpStatus statut, String message) {
        return new ResponseStatusException(statut, message);
    }

    public record VuePatient(Long id, String nom, String numeroDossier, String sexe, String age, String telephone) {}
    /** {@code maximum} : ce que la caisse peut encaisser (le reste dû, ou plus pour une avance sur des séances prévues). */
    public record Du(SourceDu source, Long id, String service, String libelle, List<String> details, Instant depuis, long total,
                     long partAssureur, long encaisse, long reste, long maximum, Long patientId, List<Detail> elements) {}
    /** Un élément facturé (acte, analyse, médicament, nuitée, séance…) : ce que le patient paie, en clair, sur l'écran et le reçu. */
    public record Detail(String libelle, Integer quantite, Long prixUnitaire, long montant) {
        static Detail de(String libelle, long quantite, long prixUnitaire) {
            return new Detail(libelle, (int) quantite, prixUnitaire, quantite * prixUnitaire);
        }
    }
    public record PatientDu(VuePatient patient, long total, Instant depuis, List<String> services, List<Du> dettes) {}
    public record File(List<PatientDu> patients, long totalDu, Totaux aujourdhui) {}
    public record Situation(VuePatient patient, long totalDu, List<Du> dettes, List<VueRecu> recus) {}
    public record LigneDemandee(SourceDu source, Long id, BigDecimal montant) {}
    public record DemandeEncaissement(Mode mode, UUID reference, String referenceExterne, BigDecimal remis, List<LigneDemandee> lignes,
                                      Long modePaiementId) {
        public DemandeEncaissement(Mode mode, UUID reference, String referenceExterne, BigDecimal remis, List<LigneDemandee> lignes) {
            this(mode, reference, referenceExterne, remis, lignes, null);
        }
    }
    public record VueLigneRecu(SourceDu source, String service, Long sourceId, String libelle, long montant, long resteApres,
                               List<Detail> details, long totalPrestation, long partAssureur, long dejaPaye) {}
    public record VueRecu(Long id, String numero, VuePatient patient, Instant emisLe, Mode mode, String referenceExterne, long total,
                          Long remis, Long monnaie, String caissier, List<VueLigneRecu> lignes, Instant annuleLe, String motifAnnulation,
                          String modeLibelle) {}
    public record Totaux(long total, int recus, int annules, Map<String, Long> parMode, Map<String, Long> parService,
                         Map<String, Long> parCaissier, Map<String, Long> parMoyen) {}
    public record Journal(LocalDate jour, List<VueRecu> recus, Totaux totaux) {}
}
