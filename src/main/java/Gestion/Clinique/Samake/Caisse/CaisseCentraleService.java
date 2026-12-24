package Gestion.Clinique.Samake.Caisse;

import Gestion.Clinique.Samake.Hospitalisation.HospitalisationService;
import Gestion.Clinique.Samake.Hospitalisation.ReglementSejourRepository;
import Gestion.Clinique.Samake.Hospitalisation.Sejour;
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
    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager em;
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
    private final Gestion.Clinique.Samake.Numerotation.Numeros numeros;

    public CaisseCentraleService(TicketRepository tickets, FacturationService facturation, PharmacieService pharmacie,
                                 DelivranceRepository delivrances, HospitalisationService hospitalisation, SejourRepository sejours,
                                 ReeducationService reeducation, PrestationsCaisse prestations, PatientRepository patients,
                                 RecuCaisseRepository recus, StructureAccess structures, ReglementFactureRepository reglementsFacture,
                                 ReglementPharmacieRepository reglementsPharmacie, ReglementSejourRepository reglementsSejour,
                                 ReglementReeducationRepository reglementsReeducation, ReglementPrestationRepository reglementsPrestation,
                                 Gestion.Clinique.Samake.Numerotation.Numeros numeros) {
        this.numeros = numeros;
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

    /** Dans quel ordre montrer la file : dernier arrivé, plus ancienne dette ou plus gros montant d'abord. */
    public enum Ordre { RECENT, ANCIEN, MONTANT }
    /** Une page suffit à l'écran ; au-delà on cherche le patient par son nom. Les totaux comptent toujours tout le monde. */
    static final int PAGE_FILE = 100;
    /** Ce qu'un poste peut garder pour les coupures (voir la préparation du jour). */
    static final int FILE_MAX = 500;

    public File file(String recherche) { return file(recherche, Ordre.RECENT, null, PAGE_FILE); }

    /**
     * Patients qui doivent de l'argent. Toute la file est calculée, mais seuls les premiers sont envoyés : après des mois
     * d'impayés, l'écran reste léger même avec une connexion lente. {@code nombre}, {@code totalDu} et {@code services} portent
     * sur toute la file ; {@code trouves} sur les patients qui répondent à la recherche et au service choisi.
     */
    public File file(String recherche, Ordre ordre, String service, int taille) {
        String terme = normaliser(recherche == null ? "" : recherche);
        if (terme.length() > 100) throw erreur(HttpStatus.BAD_REQUEST, "Recherche trop longue.");
        Map<Long, List<Du>> parPatient = parPatient(dettes(null));
        long total = parPatient.values().stream().flatMap(List::stream).mapToLong(Du::reste).sum();
        int nombre = parPatient.size();
        Map<String, Long> services = new TreeMap<>();
        parPatient.values().forEach(dus -> dus.stream().map(Du::service).distinct().forEach(s -> services.merge(s, 1L, Long::sum)));
        Map<Long, Patient> fiches = new HashMap<>();
        Cherche cherche = terme.isEmpty() ? null : cherche(terme);
        if (cherche != null) {
            fiches.putAll(fiches(parPatient.keySet()));
            parPatient.entrySet().removeIf(e -> !fiches.containsKey(e.getKey()) || !cherche.trouve(vuePatient(fiches.get(e.getKey())), e.getValue()));
        }
        if (service != null && !service.isBlank()) parPatient.values().removeIf(dus -> dus.stream().noneMatch(d -> service.equals(d.service())));
        Map<Long, Instant> anciennete = new HashMap<>();
        parPatient.forEach((id, dus) -> anciennete.put(id, depuis(dus)));
        Comparator<Long> tri = switch (ordre == null ? Ordre.RECENT : ordre) {
            case ANCIEN -> Comparator.comparing(anciennete::get, Comparator.nullsLast(Comparator.naturalOrder()));
            case RECENT -> Comparator.comparing(anciennete::get, Comparator.nullsLast(Comparator.reverseOrder()));
            case MONTANT -> Comparator.comparingLong((Long id) -> parPatient.get(id).stream().mapToLong(Du::reste).sum()).reversed();
        };
        int trouves = parPatient.size();
        // « 12 » : le patient qui tient le ticket nº 12 passe en tête, avant ceux dont le téléphone ou le dossier contient 12.
        if (cherche != null && cherche.visite() != null) tri = Comparator.comparing((Long id) -> !cherche.tient(parPatient.get(id))).thenComparing(tri);
        List<Long> montres = parPatient.keySet().stream().sorted(tri).limit(Math.clamp(taille, 1, FILE_MAX)).toList();
        if (cherche == null) fiches.putAll(fiches(montres));
        Map<Long, List<Du>> complets = parPatient(aPayer(montres.stream().flatMap(id -> parPatient.get(id).stream()).toList()));
        List<PatientDu> liste = montres.stream().filter(fiches::containsKey).map(id -> {
            List<Du> dus = complets.get(id);
            return new PatientDu(vuePatient(fiches.get(id)), dus.stream().mapToLong(Du::reste).sum(), anciennete.get(id),
                    dus.stream().map(Du::service).distinct().toList(), dus);
        }).toList();
        return new File(liste, total, totauxDuJour(), nombre, services, trouves);
    }

    /** Combien de patients doivent, et combien en tout : le tableau de bord n'a pas besoin du détail. */
    public Impayes impayes() {
        List<Du> dus = dettes(null);
        return new Impayes(dus.stream().map(Du::patientId).distinct().count(), dus.stream().mapToLong(Du::reste).sum());
    }

    private static Map<Long, List<Du>> parPatient(List<Du> dus) {
        return dus.stream().collect(Collectors.groupingBy(Du::patientId, LinkedHashMap::new, Collectors.toList()));
    }

    private static Instant depuis(List<Du> dus) {
        return dus.stream().map(Du::depuis).filter(Objects::nonNull).min(Comparator.naturalOrder()).orElse(null);
    }

    private Map<Long, Patient> fiches(Collection<Long> ids) {
        return patients.findAllById(ids).stream().collect(Collectors.toMap(Patient::getId, p -> p));
    }

    /** Tout ce qu'un patient doit, et ses derniers reçus. */
    public Situation situation(Long patientId) {
        Patient patient = patients.findById(patientId).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Patient introuvable."));
        List<Du> dus = aPayer(dettes(patientId));
        List<VueRecu> derniers = recus.duPatient(patientId).stream().limit(10).map(this::vue).toList();
        return new Situation(vuePatient(patient), dus.stream().mapToLong(Du::reste).sum(), dus, derniers);
    }

    /**
     * Ce qui reste dû, toutes sources confondues. Chaque source n'est lue que si le module est souscrit, et en quelques
     * lectures quel que soit le nombre de dettes. {@code patientId} nul = tous les patients.
     */
    List<Du> dettes(Long patientId) {
        Structure structure = structures.current();
        List<Du> dus = new ArrayList<>();
        Date depuis = Date.from(LocalDate.now(BAMAKO).minusDays(JOURS_VISITES).atStartOfDay(BAMAKO).toInstant());
        List<Ticket> visites = tickets.nonSoldeesDepuis(depuis, patientId);
        var dusVisites = facturation.dus(visites);
        for (Ticket ticket : visites) {
            var du = dusVisites.get(ticket.getId());
            if (du.reste() <= 0) continue;
            String motif = ticket.getMotifConsultation() == null ? "Visite" : ticket.getMotifConsultation().getNom();
            long analyses = du.lignes().stream().filter(l -> l.analyseId() != null).count();
            dus.add(new Du(SourceDu.VISITE, ticket.getId(), SourceDu.VISITE.service(),
                    "Visite nº " + ticket.getNumero() + " · " + motif + (analyses > 0 ? " + " + analyses + " analyse" + (analyses > 1 ? "s" : "") : ""),
                    du.lignes().stream().map(l -> l.libelle() + " : " + fcfa(l.montant())).toList(),
                    ticket.getDateCreation() == null ? null : ticket.getDateCreation().toInstant(),
                    du.total(), du.partAssureur(), du.encaisse(), du.reste(), du.reste(), ticket.getPatient().getId(),
                    du.lignes().stream().map(l -> Detail.de(l.libelle(), l.quantite(), l.prixUnitaire())).toList()));
        }
        if (structure.moduleActif(ModuleStructure.PHARMACIE)) {
            Instant debut = LocalDate.now(BAMAKO).minusDays(JOURS_PHARMACIE).atStartOfDay(BAMAKO).toInstant();
            for (var ordonnance : pharmacie.consulter(delivrances.ordonnancesNonSoldees(debut, patientId))) {
                if (ordonnance.patientId() == null || ordonnance.facturation().reste() <= 0) continue;
                int id = ordonnance.id();
                var f = ordonnance.facturation();
                Instant premiere = ordonnance.lignes().stream().flatMap(l -> l.mouvements().stream())
                        .map(PharmacieService.Mouvement::horodatage).filter(Objects::nonNull).min(Comparator.naturalOrder()).orElse(null);
                dus.add(new Du(SourceDu.PHARMACIE, (long) id, SourceDu.PHARMACIE.service(), "Médicaments servis · ordonnance nº " + numeros.numero(Gestion.Clinique.Samake.Numerotation.GenreNumero.ORDONNANCE, id),
                        ordonnance.lignes().stream().filter(l -> l.montant() > 0).map(l -> l.produit() + " (" + l.remise() + ") : " + fcfa(l.montant())).toList(),
                        premiere, f.total(), f.partAssureur(), f.encaisse(), f.reste(), f.reste(), ordonnance.patientId(),
                        ordonnance.lignes().stream().filter(l -> l.montant() > 0).map(CaisseCentraleService::detailMedicament).toList()));
            }
        }
        if (structure.moduleActif(ModuleStructure.HOSPITALISATION)) {
            for (var sejour : hospitalisation.sansNoms(patientId == null ? hospitalisation.nonSoldes() : sejours.duPatient(patientId))) {
                if (sejour.facturation().reste() <= 0) continue;
                var f = sejour.facturation();
                dus.add(new Du(SourceDu.SEJOUR, sejour.id(), SourceDu.SEJOUR.service(),
                        "Séjour · " + sejour.unite() + ", chambre " + sejour.chambre() + ", lit " + sejour.lit() + (sejour.enCours() ? " (en cours)" : ""),
                        List.of("Nuitées : " + fcfa(f.nuitees()), "Actes et soins : " + fcfa(f.actes())),
                        sejour.entreeLe(), f.total(), f.partAssureur(), f.encaisse(), f.reste(), f.reste(), sejour.patientId(),
                        detailsSejour(sejour)));
            }
        }
        if (structure.moduleActif(ModuleStructure.REEDUCATION)) {
            for (var f : reeducation.dus(patientId)) {
                var seances = f.compteurs();
                dus.add(new Du(SourceDu.REEDUCATION, f.id(), SourceDu.REEDUCATION.service(), "Kinésithérapie · " + f.objet(),
                        List.of(seances.realisees() + " séance(s) réalisée(s) sur " + seances.prevues(),
                                f.mode() == null ? "" : (f.forfait() != null ? "Forfait : " + fcfa(f.forfait()) : "Tarif de la séance : " + fcfa(f.tarifSeance()))),
                        f.creeLe(), f.du(), 0, f.encaisse(), f.reste(), Math.max(f.reste(), f.encaissable()), f.patientId(),
                        f.forfait() != null ? List.of(Detail.de("Forfait de rééducation (" + seances.prevues() + " séances prévues)", 1, f.forfait()))
                                : List.of(Detail.de("Séance de kinésithérapie réalisée", seances.realisees(), f.tarifSeance()))));
            }
        }
        List<PrestationCaisse> services = prestations.aRegler(patientId);
        Map<Long, Long> encaisses = prestations.encaisses(services);
        for (PrestationCaisse p : services) {
            if (p.getActe().module() != null && !structure.moduleActif(p.getActe().module())) continue;
            var vue = PrestationsCaisse.vue(p, encaisses.getOrDefault(p.getId(), 0L));
            String service = p.getActe().module() == ModuleStructure.MATERNITE ? "Maternité" : SourceDu.PRESTATION.service();
            dus.add(new Du(SourceDu.PRESTATION, p.getId(), service, p.getLibelle(), List.of(), p.getCreeLe(),
                    vue.montant(), 0, vue.encaisse(), vue.reste(), vue.reste(), p.getPatient().getId(),
                    List.of(Detail.de(p.getActe().libelle(), 1, vue.montant()))));
        }
        return dus;
    }

    /** Pour chaque dette déjà payée en partie, ne garde que les éléments pas encore réglés (les reçus d'avant sont lus ensemble). */
    private List<Du> aPayer(List<Du> dus) {
        Map<SourceDu, List<RecuCaisse>> avant = new EnumMap<>(SourceDu.class);
        dus.stream().filter(d -> d.encaisse() > 0).collect(Collectors.groupingBy(Du::source, Collectors.mapping(Du::id, Collectors.toList())))
                .forEach((source, ids) -> avant.put(source, recus.reglantUne(source, ids)));
        return dus.stream().map(du -> du.encaisse() <= 0 ? du
                : du.reduit(ElementsAPayer.visibles(du.elements(), restes(du, avant.getOrDefault(du.source(), List.of()))))).toList();
    }

    private long[] restes(Du du) { return restes(du, du.encaisse() <= 0 ? List.of() : recus.reglant(du.source(), du.id())); }

    private static long[] restes(Du du, List<RecuCaisse> avant) {
        return ElementsAPayer.restes(du.elements(), avant.stream().map(r -> elements(r, du.source(), du.id())).filter(l -> !l.isEmpty()).toList(),
                du.partAssureur(), du.encaisse());
    }

    /** Tout ce que comptait cette dette au moment d'un reçu, déjà réglé ou non. */
    private static List<Detail> elements(RecuCaisse r, SourceDu source, Long id) {
        return r.getDetails().stream().filter(d -> {
            RecuCaisse.Ligne l = d.getLigne() < r.getLignes().size() ? r.getLignes().get(d.getLigne()) : null;
            return l != null && l.getSource() == source && l.getSourceId().equals(id);
        }).map(CaisseCentraleService::complet).toList();
    }

    private static Detail complet(RecuCaisse.Detail d) { return new Detail(d.getLibelle(), d.getQuantite(), d.getPrixUnitaire(), d.getMontant()); }

    // ---------------------------------------------------------------- Encaissement

    /** Un passage à la caisse : plusieurs dettes du même patient réglées d'un coup, un seul reçu. Tout ou rien. */
    @Transactional
    public VueRecu encaisser(Long patientId, DemandeEncaissement demande, Utilisateur caissier) {
        if (demande == null || demande.reference() == null || demande.mode() == null) {
            throw erreur(HttpStatus.BAD_REQUEST, "Indiquez le mode de règlement.");
        }
        String reference = demande.reference().toString();
        // Un passage à la caisse à la fois par patient. Quand le réseau est lent, le poste peut renvoyer un encaissement encore en
        // cours : le second envoi attend ici la fin du premier, puis reçoit le même reçu au lieu d'un refus.
        Patient patient = patients.findForUpdateById(patientId).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Patient introuvable."));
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
        Map<String, Du> dus = dettes(patientId).stream().collect(Collectors.toMap(d -> d.source() + ":" + d.id(), d -> d));
        Set<String> vus = new HashSet<>();
        // Lu avant d'enregistrer quoi que ce soit : ce reçu ne doit pas compter parmi les paiements précédents.
        Map<String, long[]> aPayer = new HashMap<>();
        long total = 0;
        for (LigneDemandee ligne : lignes) {
            if (ligne == null || ligne.source() == null || ligne.id() == null) throw erreur(HttpStatus.BAD_REQUEST, "Élément à encaisser invalide.");
            Du du = dus.get(ligne.source() + ":" + ligne.id());
            if (du == null) throw erreur(HttpStatus.CONFLICT, "Un élément n’est plus à payer pour ce patient. Actualisez la file.");
            if (!vus.add(ligne.source() + ":" + ligne.id())) throw erreur(HttpStatus.BAD_REQUEST, "Un élément apparaît deux fois.");
            long montant = entier(ligne.montant());
            if (montant > du.maximum()) throw erreur(HttpStatus.CONFLICT, "Le montant dépasse ce qui reste à payer pour « " + du.libelle() + " ».");
            total += montant;
            aPayer.put(ligne.source() + ":" + ligne.id(), restes(du));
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
            long[] restes = aPayer.get(ligne.source() + ":" + ligne.id());
            for (int i = 0; i < restes.length; i++) {
                Detail d = du.elements().get(i);
                recu.detailler(new RecuCaisse.Detail(index, d.libelle(), d.quantite(), d.prixUnitaire(), d.montant(), restes[i]));
            }
        }
        return vue(recus.saveAndFlush(recu));
    }

    /** Annule tout le reçu : chaque règlement est annulé dans son service, la dette réapparaît dans la file. */
    @Transactional
    public VueRecu annuler(Long recuId, Annulation demande, Long caissier) { return annuler(recuId, demande, caissier, true); }

    @Transactional
    public VueRecu annuler(Long recuId, Annulation demande, Long caissier, boolean direction) {
        if (demande == null || demande.motif() == null || demande.motif().isBlank() || demande.motif().strip().length() > 300) {
            throw erreur(HttpStatus.BAD_REQUEST, "Indiquez le motif de l’annulation.");
        }
        RecuCaisse recu = recus.verrouiller(recuId).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Reçu introuvable."));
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

    /**
     * Tous les reçus d'un patient, du plus récent au plus ancien, et les paiements enregistrés sans passer par la caisse
     * centrale (anciens écrans) : le relevé remis au patient ou à la direction ne doit rien oublier.
     */
    public RecusPatient recusDuPatient(Long patientId) {
        Patient patient = patients.findById(patientId).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Patient introuvable."));
        List<VueRecu> liste = recus.duPatient(patientId).stream().map(this::vue).toList();
        List<PaiementSansRecu> autres = new ArrayList<>();
        SANS_RECU.forEach((source, chemin) -> em.createQuery("select r.datePaiement, r.montant, r.mode, " + chemin + ".id from " + REGLEMENTS.get(source)
                        + " r where r.annuleLe is null and " + chemin + ".patient.id = :patient and not exists (select 1 from RecuCaisse c join c.lignes l"
                        + " where l.source = :source and l.reglementId = r.id) order by r.id desc", Object[].class)
                .setParameter("patient", patientId).setParameter("source", source).getResultList()
                .forEach(r -> autres.add(new PaiementSansRecu((Instant) r[0], service(source), (source == SourceDu.VISITE ? "Visite nº " : "Dossier nº ") + r[3],
                        (Long) r[1], ModesPaiementService.libelleFamille((Mode) r[2])))));
        autres.sort(Comparator.comparing(PaiementSansRecu::le).reversed());
        long total = liste.stream().filter(r -> r.annuleLe() == null).mapToLong(VueRecu::total).sum() + autres.stream().mapToLong(PaiementSansRecu::montant).sum();
        return new RecusPatient(vuePatient(patient), liste, autres, total, dettes(patientId).stream().mapToLong(Du::reste).sum());
    }

    private static final Map<SourceDu, String> REGLEMENTS = Map.of(SourceDu.VISITE, "ReglementFacture", SourceDu.PHARMACIE, "ReglementPharmacie",
            SourceDu.SEJOUR, "ReglementSejour", SourceDu.REEDUCATION, "ReglementReeducation", SourceDu.PRESTATION, "ReglementPrestation");
    private static final Map<SourceDu, String> SANS_RECU = Map.of(SourceDu.VISITE, "r.facture.ticket", SourceDu.PHARMACIE, "r.prescription",
            SourceDu.SEJOUR, "r.sejour", SourceDu.REEDUCATION, "r.programme", SourceDu.PRESTATION, "r.prestation");

    /** Patients qui ont au moins un reçu, même s'ils ne doivent plus rien (ils ne sont alors plus dans la file). */
    public List<VuePatient> payeurs(String recherche) {
        String terme = recherche == null ? "" : recherche.strip().toLowerCase(Locale.ROOT);
        if (terme.length() > 100) throw erreur(HttpStatus.BAD_REQUEST, "Recherche trop longue.");
        return recus.payeurs("%" + terme.replaceAll("[%_\\\\]", "") + "%", PageRequest.of(0, 12)).stream().map(this::vuePatient).toList();
    }

    /** Journal de caisse d'une journée : reçus, totaux par mode, par service et par caissier (reçus annulés exclus). */
    public Journal journal(LocalDate jour) {
        LocalDate date = jour == null ? LocalDate.now(BAMAKO) : jour;
        List<RecuCaisse> liste = duJour(date);
        return new Journal(date, liste.stream().map(this::vue).toList(), totaux(liste));
    }

    private Totaux totauxDuJour() { return totaux(duJour(LocalDate.now(BAMAKO))); }

    private List<RecuCaisse> duJour(LocalDate date) {
        return recus.duJour(date.atStartOfDay(BAMAKO).toInstant(), date.plusDays(1).atStartOfDay(BAMAKO).toInstant());
    }

    private static Totaux totaux(List<RecuCaisse> liste) {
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
        return new Totaux(total, valides.size(), liste.size() - valides.size(), parMode, parService, parCaissier, parMoyen);
    }

    public VueRecu vueRecu(RecuCaisse r) { return vue(r); }

    private VueRecu vue(RecuCaisse r) {
        Patient p = r.getPatient();
        return new VueRecu(r.getId(), r.numero(), vuePatient(p), r.getEmisLe(), r.getMode(), r.getReferenceExterne(), r.getTotal(),
                r.getRemis(), r.getRemis() == null ? null : r.getRemis() - r.getTotal(), r.getCaissierNom(),
                java.util.stream.IntStream.range(0, r.getLignes().size()).mapToObj(i -> {
                    RecuCaisse.Ligne l = r.getLignes().get(i);
                    List<RecuCaisse.Detail> figes = r.getDetails().stream().filter(d -> d.getLigne() == i).toList();
                    List<Detail> complets = figes.stream().map(CaisseCentraleService::complet).toList();
                    long part = l.getPartAssureur() == null ? 0 : l.getPartAssureur(), deja = l.getDejaPaye() == null ? 0 : l.getDejaPaye();
                    long prestation = l.getTotalPrestation() == null ? l.getMontant() + l.getResteApres() : l.getTotalPrestation();
                    // Reçus d'avant cette règle : on retrouve ce qui était déjà réglé grâce aux reçus précédents.
                    long[] restes = figes.stream().allMatch(d -> d.getAPayer() != null) ? figes.stream().mapToLong(RecuCaisse.Detail::getAPayer).toArray()
                            : ElementsAPayer.restes(complets, deja <= 0 ? List.of() : recus.reglant(l.getSource(), l.getSourceId()).stream()
                                    .filter(a -> a.getId() < r.getId()).map(a -> elements(a, l.getSource(), l.getSourceId())).toList(), part, deja);
                    List<Detail> details = ElementsAPayer.visibles(complets, restes);
                    long du = Math.max(0, prestation - part - deja);
                    long assurance = part <= 0 ? 0 : Math.max(0, details.stream().mapToLong(Detail::montant).sum() - du);
                    return new VueLigneRecu(l.getSource(), service(l.getSource()), l.getSourceId(), l.getLibelle(), l.getMontant(), l.getResteApres(),
                            details, prestation, part, deja, assurance, Math.max(0, l.getMontant() - du));
                }).toList(),
                r.getAnnuleLe(), r.getMotifAnnulation(),
                r.getModeLibelle() != null ? r.getModeLibelle() : ModesPaiementService.libelleFamille(r.getMode()));
    }

    private static String service(SourceDu source) { return source == SourceDu.PRESTATION ? "Maternité" : source.service(); }

    private VuePatient vuePatient(Patient p) {
        return new VuePatient(p.getId(), ((p.getPrenom() == null ? "" : p.getPrenom()) + " " + (p.getNom() == null ? "" : p.getNom())).strip(),
                p.getNumeroDossier(), OrdonnanceService.libelleSexe(p.getSexe()), OrdonnanceService.age(p), p.getPhone());
    }

    /** Mots cherchés dans n'importe quel ordre, téléphone avec ou sans espaces, ou numéro de ticket ; « nº 125 » : ce ticket-là seulement. */
    private record Cherche(List<String> mots, String chiffres, Long visite, boolean numeroSeul) {
        boolean tient(List<Du> dus) { return visite != null && dus.stream().anyMatch(d -> d.source() == SourceDu.VISITE && visite.equals(d.id())); }

        boolean trouve(VuePatient p, List<Du> dus) {
            if (tient(dus)) return true;
            if (numeroSeul) return false;
            String telephone = p.telephone() == null ? "" : p.telephone();
            String texte = normaliser(p.nom() + " " + (p.numeroDossier() == null ? "" : p.numeroDossier()) + " " + telephone);
            return mots.stream().allMatch(texte::contains)
                    || chiffres.length() >= 4 && telephone.replaceAll("\\D", "").contains(chiffres);
        }
    }

    private Cherche cherche(String terme) {
        String sansNumero = terme.replaceFirst("^(n[°ºo]\\s*(?=\\d)|#)", "");
        Long ticket = sansNumero.matches("\\d{1,9}") ? numeros.id(Gestion.Clinique.Samake.Numerotation.GenreNumero.TICKET, Long.parseLong(sansNumero)) : null;
        return new Cherche(List.of(terme.split("\\s+")), terme.matches("[\\d\\s+().-]+") ? terme.replaceAll("\\D", "") : "", ticket,
                !sansNumero.equals(terme));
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
    public record Du(SourceDu source, @Gestion.Clinique.Samake.Numerotation.NumeroteSelonSource Long id, String service, String libelle, List<String> details, Instant depuis, long total,
                     long partAssureur, long encaisse, long reste, long maximum, Long patientId, List<Detail> elements,
                     List<Detail> aPayer, long assurance) {
        /** Rien n'a encore été payé : tout ce qui est facturé est à payer. */
        Du(SourceDu source, Long id, String service, String libelle, List<String> details, Instant depuis, long total,
           long partAssureur, long encaisse, long reste, long maximum, Long patientId, List<Detail> elements) {
            this(source, id, service, libelle, details, depuis, total, partAssureur, encaisse, reste, maximum, patientId, elements,
                    elements.stream().filter(d -> d.montant() > 0).toList(), partAssureur);
        }

        /** {@code aPayer} : éléments pas encore réglés ; {@code assurance} : part de l'assurance sur ces éléments-là. */
        Du reduit(List<Detail> aPayer) {
            return new Du(source, id, service, libelle, details, depuis, total, partAssureur, encaisse, reste, maximum, patientId, elements, aPayer,
                    partAssureur <= 0 ? 0 : Math.max(0, aPayer.stream().mapToLong(Detail::montant).sum() - reste));
        }
    }
    /** Un élément facturé (acte, analyse, médicament, nuitée, séance…) : ce que le patient paie, en clair, sur l'écran et le reçu. */
    public record Detail(String libelle, Integer quantite, Long prixUnitaire, long montant) {
        static Detail de(String libelle, long quantite, long prixUnitaire) {
            return new Detail(libelle, (int) quantite, prixUnitaire, quantite * prixUnitaire);
        }
    }
    public record PatientDu(VuePatient patient, long total, Instant depuis, List<String> services, List<Du> dettes) {}
    /**
     * {@code nombre} et {@code totalDu} comptent tous les patients qui doivent, même au-delà de la page ; {@code services} : combien
     * de patients par service.
     */
    public record File(List<PatientDu> patients, long totalDu, Totaux aujourdhui, int nombre, Map<String, Long> services, int trouves) {}
    public record Impayes(long patients, long total) {}
    public record Situation(VuePatient patient, long totalDu, List<Du> dettes, List<VueRecu> recus) {}
    public record LigneDemandee(SourceDu source, Long id, BigDecimal montant) {}
    public record DemandeEncaissement(Mode mode, UUID reference, String referenceExterne, BigDecimal remis, List<LigneDemandee> lignes,
                                      Long modePaiementId) {
        public DemandeEncaissement(Mode mode, UUID reference, String referenceExterne, BigDecimal remis, List<LigneDemandee> lignes) {
            this(mode, reference, referenceExterne, remis, lignes, null);
        }
    }
    /**
     * {@code details} : seulement ce que le patient avait à payer ce jour-là ; {@code assurance} : part prise en charge sur ces
     * éléments ; {@code avance} : versé pour des séances pas encore faites.
     */
    public record VueLigneRecu(SourceDu source, String service, Long sourceId, String libelle, long montant, long resteApres,
                               List<Detail> details, long totalPrestation, long partAssureur, long dejaPaye, long assurance, long avance) {}
    public record PaiementSansRecu(Instant le, String service, String libelle, long montant, String modeLibelle) {}
    public record RecusPatient(VuePatient patient, List<VueRecu> recus, List<PaiementSansRecu> autres, long total, long totalDu) {}
    public record VueRecu(Long id, String numero, VuePatient patient, Instant emisLe, Mode mode, String referenceExterne, long total,
                          Long remis, Long monnaie, String caissier, List<VueLigneRecu> lignes, Instant annuleLe, String motifAnnulation,
                          String modeLibelle) {}
    public record Totaux(long total, int recus, int annules, Map<String, Long> parMode, Map<String, Long> parService,
                         Map<String, Long> parCaissier, Map<String, Long> parMoyen) {}
    public record Journal(LocalDate jour, List<VueRecu> recus, Totaux totaux) {}
}
