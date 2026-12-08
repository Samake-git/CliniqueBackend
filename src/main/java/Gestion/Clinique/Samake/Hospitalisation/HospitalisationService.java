package Gestion.Clinique.Samake.Hospitalisation;

import Gestion.Clinique.Samake.Assurance.PriseEnCharge.Source;
import Gestion.Clinique.Samake.Assurance.TiersPayant;
import Gestion.Clinique.Samake.Model.Patient;
import Gestion.Clinique.Samake.Model.ReglementFacture.Mode;
import Gestion.Clinique.Samake.Service.FacturationService.Annulation;
import Gestion.Clinique.Samake.Service.FacturationService.Encaissement;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Hospitalisation : services, chambres et lits, puis séjours (admission, transfert de lit, sortie).
 * Chaque nuitée est facturée au tarif de la chambre figé au moment du placement ; un séjour compte au moins une nuitée.
 */
@Service
@Transactional(readOnly = true)
public class HospitalisationService {
    static final ZoneId ZONE = ZoneId.of("Africa/Bamako");
    private static final int TAILLE_PAGE = 30;
    private static final Set<Lit.Etat> ETATS_MANUELS = EnumSet.of(Lit.Etat.LIBRE, Lit.Etat.NETTOYAGE, Lit.Etat.HORS_SERVICE);

    private final UniteRepository unites;
    private final ChambreRepository chambres;
    private final LitRepository lits;
    private final SejourRepository sejours;
    private final PlacementRepository placements;
    private final ActeSejourRepository actes;
    private final ReglementSejourRepository reglements;
    private final TiersPayant tiersPayant;

    public HospitalisationService(UniteRepository unites, ChambreRepository chambres, LitRepository lits, SejourRepository sejours,
                                  PlacementRepository placements, ActeSejourRepository actes, ReglementSejourRepository reglements,
                                  TiersPayant tiersPayant) {
        this.tiersPayant = tiersPayant;
        this.unites = unites;
        this.chambres = chambres;
        this.lits = lits;
        this.sejours = sejours;
        this.placements = placements;
        this.actes = actes;
        this.reglements = reglements;
    }

    // ---------------------------------------------------------------- Plan des lits

    public Plan plan() {
        List<Lit> tous = lits.plan();
        Map<Long, Sejour> occupants = tous.isEmpty() ? Map.of() : sejours.enCoursSurLits(tous.stream().map(Lit::getId).toList())
                .stream().collect(Collectors.toMap(s -> s.getLit().getId(), Function.identity(), (a, b) -> a));
        Map<Long, List<VueLit>> litsParChambre = new HashMap<>();
        for (Lit lit : tous) {
            litsParChambre.computeIfAbsent(lit.getChambre().getId(), id -> new ArrayList<>())
                    .add(new VueLit(lit, occupants.get(lit.getId())));
        }
        Map<Long, List<VueChambre>> chambresParUnite = new HashMap<>();
        for (Chambre chambre : chambres.toutes()) {
            chambresParUnite.computeIfAbsent(chambre.getUnite().getId(), id -> new ArrayList<>())
                    .add(new VueChambre(chambre, litsParChambre.getOrDefault(chambre.getId(), List.of())));
        }
        long total = 0, libres = 0, occupes = 0, nettoyage = 0, horsService = 0;
        for (Lit lit : tous) {
            if (!lit.getChambre().isActif() || !lit.getChambre().getUnite().isActif()) continue;
            total++;
            switch (lit.getEtat()) {
                case LIBRE -> libres++;
                case OCCUPE -> occupes++;
                case NETTOYAGE -> nettoyage++;
                case HORS_SERVICE -> horsService++;
            }
        }
        long disponibles = total - horsService;
        int taux = disponibles == 0 ? 0 : (int) Math.round(occupes * 100.0 / disponibles);
        var vues = unites.findAllByOrderByNomAscIdAsc().stream()
                .map(u -> new VueUnite(u.getId(), u.getNom(), u.getDescription(), u.isActif(),
                        chambresParUnite.getOrDefault(u.getId(), List.of())))
                .toList();
        return new Plan(new Compteurs(total, libres, occupes, nettoyage, horsService, taux), vues);
    }

    // ---------------------------------------------------------------- Configuration

    @Transactional
    public Plan creerUnite(FicheUnite fiche) {
        String nom = texte(fiche.nom(), 80);
        if (nomPris(nom, null)) throw erreur(HttpStatus.CONFLICT, "Un service porte déjà ce nom.");
        unites.saveAndFlush(new Unite(nom, optionnel(fiche.description(), 200)));
        return plan();
    }

    @Transactional
    public Plan modifierUnite(Long id, FicheUnite fiche) {
        Unite unite = unites.findById(id).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Service introuvable."));
        String nom = texte(fiche.nom(), 80);
        if (nomPris(nom, id)) {
            throw erreur(HttpStatus.CONFLICT, "Un service porte déjà ce nom.");
        }
        boolean actif = fiche.actif() == null || fiche.actif();
        if (!actif && lits.plan().stream().anyMatch(l -> l.getChambre().getUnite().getId().equals(id) && l.getEtat() == Lit.Etat.OCCUPE)) {
            throw erreur(HttpStatus.CONFLICT, "Des patients sont hospitalisés dans ce service : faites-les sortir ou transférez-les d’abord.");
        }
        unite.modifier(nom, optionnel(fiche.description(), 200), actif);
        return plan();
    }

    @Transactional
    public Plan creerChambre(FicheChambre fiche) {
        if (fiche.uniteId() == null) throw erreur(HttpStatus.BAD_REQUEST, "Choisissez le service de la chambre.");
        Unite unite = unites.findById(fiche.uniteId()).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Service introuvable."));
        String numero = texte(fiche.numero(), 30);
        if (chambres.existsByUnite_IdAndNumeroIgnoreCase(unite.getId(), numero)) {
            throw erreur(HttpStatus.CONFLICT, "Cette chambre existe déjà dans le service.");
        }
        Chambre chambre = chambres.saveAndFlush(new Chambre(unite, numero, categorie(fiche.categorie()), montant(fiche.tarifNuitee(), true)));
        int nombre = fiche.nombreLits() == null ? 0 : fiche.nombreLits();
        if (nombre < 0 || nombre > 40) throw erreur(HttpStatus.BAD_REQUEST, "Une chambre compte au plus 40 lits.");
        for (int i = 1; i <= nombre; i++) lits.save(new Lit(chambre, String.valueOf(i)));
        lits.flush();
        return plan();
    }

    @Transactional
    public Plan modifierChambre(Long id, FicheChambre fiche) {
        Chambre chambre = chambres.findById(id).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Chambre introuvable."));
        String numero = texte(fiche.numero(), 30);
        if (!numero.equalsIgnoreCase(chambre.getNumero())
                && chambres.existsByUnite_IdAndNumeroIgnoreCase(chambre.getUnite().getId(), numero)) {
            throw erreur(HttpStatus.CONFLICT, "Cette chambre existe déjà dans le service.");
        }
        boolean actif = fiche.actif() == null || fiche.actif();
        if (!actif && lits.plan().stream().anyMatch(l -> l.getChambre().getId().equals(id) && l.getEtat() == Lit.Etat.OCCUPE)) {
            throw erreur(HttpStatus.CONFLICT, "Un patient occupe encore un lit de cette chambre.");
        }
        // Le nouveau tarif ne vaut que pour les placements suivants : les nuitées déjà commencées gardent leur prix.
        chambre.modifier(numero, categorie(fiche.categorie()), montant(fiche.tarifNuitee(), true), actif);
        return plan();
    }

    @Transactional
    public Plan creerLit(FicheLit fiche) {
        if (fiche.chambreId() == null) throw erreur(HttpStatus.BAD_REQUEST, "Choisissez la chambre du lit.");
        Chambre chambre = chambres.findById(fiche.chambreId()).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Chambre introuvable."));
        String numero = texte(fiche.numero(), 20);
        if (lits.existsByChambre_IdAndNumeroIgnoreCase(chambre.getId(), numero)) {
            throw erreur(HttpStatus.CONFLICT, "Ce lit existe déjà dans la chambre.");
        }
        lits.saveAndFlush(new Lit(chambre, numero));
        return plan();
    }

    @Transactional
    public Plan renommerLit(Long id, FicheLit fiche) {
        Lit lit = lits.findById(id).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Lit introuvable."));
        String numero = texte(fiche.numero(), 20);
        if (!numero.equalsIgnoreCase(lit.getNumero()) && lits.existsByChambre_IdAndNumeroIgnoreCase(lit.getChambre().getId(), numero)) {
            throw erreur(HttpStatus.CONFLICT, "Ce lit existe déjà dans la chambre.");
        }
        lit.renommer(numero);
        return plan();
    }

    /** Fin du nettoyage, mise hors service ou remise en service d'un lit inoccupé. */
    @Transactional
    public Plan changerEtat(Long id, ChangementEtat demande) {
        if (demande.etat() == null || !ETATS_MANUELS.contains(demande.etat())) {
            throw erreur(HttpStatus.BAD_REQUEST, "Un lit devient occupé uniquement par une admission ou un transfert.");
        }
        Lit lit = lits.verrouiller(id).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Lit introuvable."));
        if (lit.getEtat() == Lit.Etat.OCCUPE) {
            throw erreur(HttpStatus.CONFLICT, "Ce lit est occupé : il se libère à la sortie ou au transfert du patient.");
        }
        lit.passer(demande.etat());
        return plan();
    }

    // ---------------------------------------------------------------- Séjours

    public Slice<ResumeSejour> sejours(boolean enCours, String recherche, int page) {
        String terme = recherche == null ? "" : recherche.strip().toLowerCase(Locale.ROOT);
        if (page < 0 || page > 100_000 || terme.length() > 120) throw erreur(HttpStatus.BAD_REQUEST, "Recherche invalide.");
        String motif = "%" + terme.replace("\\", "").replace("%", "").replace("_", "") + "%";
        var pagination = PageRequest.of(page, TAILLE_PAGE);
        return (enCours ? sejours.enCours(terme, motif, pagination) : sejours.termines(terme, motif, pagination)).map(ResumeSejour::new);
    }

    public Dossier consulter(Long id) {
        return vue(sejours.findById(id).orElseThrow(HospitalisationService::sejourIntrouvable));
    }

    @Transactional
    public Dossier admettre(Admission demande, Long auteur) {
        if (demande.patientId() == null || demande.litId() == null) {
            throw erreur(HttpStatus.BAD_REQUEST, "Choisissez le patient et le lit.");
        }
        Patient patient = sejours.verrouillerPatient(demande.patientId())
                .orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Patient introuvable."));
        if (sejours.existsByPatient_IdAndSortieLeIsNull(patient.getId())) {
            throw erreur(HttpStatus.CONFLICT, "Ce patient est déjà hospitalisé.");
        }
        if (demande.sortiePrevue() != null && demande.sortiePrevue().isBefore(LocalDate.now(ZONE))) {
            throw erreur(HttpStatus.BAD_REQUEST, "La date de sortie prévue est déjà passée.");
        }
        Lit lit = litDisponible(demande.litId());
        Sejour sejour = sejours.save(new Sejour(patient, lit, texte(demande.motif(), 300),
                optionnel(demande.medecinReferent(), 160), demande.sortiePrevue(), auteur));
        placements.save(new Placement(sejour, lit, lit.getChambre().getTarifNuitee(), "Admission", auteur));
        lit.passer(Lit.Etat.OCCUPE);
        sejours.flush();
        return vue(sejour);
    }

    @Transactional
    public Dossier transferer(Long id, Transfert demande, Long auteur) {
        Sejour sejour = sejourEnCours(id);
        if (demande.litId() == null) throw erreur(HttpStatus.BAD_REQUEST, "Choisissez le lit d’arrivée.");
        Long depart = sejour.getLit().getId();
        if (depart.equals(demande.litId())) throw erreur(HttpStatus.BAD_REQUEST, "Le patient occupe déjà ce lit.");
        String motif = texte(demande.motif(), 300);
        // Verrouillage dans un ordre fixe pour éviter un interblocage entre deux transferts croisés.
        Lit ancien, nouveau;
        if (depart < demande.litId()) {
            ancien = lits.verrouiller(depart).orElseThrow();
            nouveau = litDisponible(demande.litId());
        } else {
            nouveau = litDisponible(demande.litId());
            ancien = lits.verrouiller(depart).orElseThrow();
        }
        placementCourant(sejour).terminer();
        ancien.passer(Lit.Etat.NETTOYAGE);
        placements.save(new Placement(sejour, nouveau, nouveau.getChambre().getTarifNuitee(), motif, auteur));
        nouveau.passer(Lit.Etat.OCCUPE);
        sejour.deplacer(nouveau);
        sejours.flush();
        return vue(sejour);
    }

    @Transactional
    public Dossier sortir(Long id, Sortie demande, Long auteur) {
        Sejour sejour = sejourEnCours(id);
        if (demande.mode() == null) throw erreur(HttpStatus.BAD_REQUEST, "Indiquez le mode de sortie.");
        Lit lit = lits.verrouiller(sejour.getLit().getId()).orElseThrow();
        placementCourant(sejour).terminer();
        lit.passer(Lit.Etat.NETTOYAGE);
        sejour.sortir(demande.mode(), optionnel(demande.resume(), 2000), auteur);
        sejours.flush();
        return vue(sejour);
    }

    @Transactional
    public Dossier ajouterActe(Long id, NouvelActe demande, Long auteur) {
        Sejour sejour = sejourEnCours(id);
        int quantite = quantite(demande.quantite());
        actes.saveAndFlush(new ActeSejour(sejour, texte(demande.libelle(), 120), quantite, montant(demande.prixUnitaire(), true), auteur));
        return vue(sejour);
    }

    /** Acte facturé par les soins infirmiers (prise d'un médicament fourni par la structure, soin tarifé). */
    @Transactional
    public ActeSejour facturerSoin(Long id, String libelle, int quantite, long prixUnitaire, Long auteur) {
        Sejour sejour = sejourEnCours(id);
        String texte = libelle.length() > 120 ? libelle.substring(0, 120) : libelle;
        return actes.saveAndFlush(new ActeSejour(sejour, texte, quantite, prixUnitaire, auteur));
    }

    @Transactional
    public Dossier annulerActe(Long id, Long acteId, Annulation demande, Long auteur) {
        Sejour sejour = verrouiller(id);
        String motif = texte(demande.motif(), 300);
        ActeSejour acte = actes.findBySejour_IdOrderByIdAsc(id).stream().filter(a -> a.getId().equals(acteId)).findFirst()
                .orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Acte introuvable."));
        if (acte.getAnnuleLe() != null) return vue(sejour);
        tiersPayant.verifierModifiable(Source.SEJOUR, id);
        Facturation facturation = facturation(sejour);
        long totalApres = facturation.total() - acte.montant();
        if (totalApres - tiersPayant.part(Source.SEJOUR, id, totalApres) < facturation.encaisse()) {
            throw erreur(HttpStatus.CONFLICT, "Cet acte est déjà réglé : annulez d’abord le règlement en caisse.");
        }
        acte.annuler(auteur, motif);
        return vue(sejour);
    }

    @Transactional
    public Dossier encaisser(Long id, Encaissement demande, Long caissier) {
        Sejour sejour = verrouiller(id);
        long montant = montant(demande.montant(), false);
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
        var precedent = reglements.findBySejour_IdOrderByIdAsc(id).stream()
                .filter(r -> reference.equals(r.getReferenceSaisie())).findFirst();
        if (precedent.isPresent()) {
            if (precedent.get().getMontant() != montant || precedent.get().getMode() != demande.mode()) {
                throw erreur(HttpStatus.CONFLICT, "Cette référence a déjà servi pour un autre règlement.");
            }
            return vue(sejour);
        }
        if (montant > facturation(sejour).reste()) throw erreur(HttpStatus.CONFLICT, "Le montant dépasse le reste à payer à ce jour.");
        reglements.saveAndFlush(new ReglementSejour(sejour, reference, montant, demande.mode(), caissier, externe));
        return vue(sejour);
    }

    @Transactional
    public Dossier annulerReglement(Long id, Long reglementId, Annulation demande, Long caissier) {
        Sejour sejour = verrouiller(id);
        String motif = texte(demande.motif(), 300);
        ReglementSejour reglement = reglements.findBySejour_IdOrderByIdAsc(id).stream()
                .filter(r -> r.getId().equals(reglementId)).findFirst()
                .orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Règlement introuvable."));
        if (reglement.getAnnuleLe() == null) reglement.annuler(caissier, motif);
        return vue(sejour);
    }

    // ---------------------------------------------------------------- Calculs

    /** Nombre de nuits entre deux instants, compté sur les dates calendaires de Bamako. */
    static long nuits(Instant debut, Instant fin) {
        return Math.max(0, ChronoUnit.DAYS.between(LocalDate.ofInstant(debut, ZONE), LocalDate.ofInstant(fin, ZONE)));
    }

    private Facturation facturation(Sejour sejour) {
        return facturation(placements.duSejour(sejour.getId()), actes.findBySejour_IdOrderByIdAsc(sejour.getId()),
                reglements.findBySejour_IdOrderByIdAsc(sejour.getId()), sejour);
    }

    private static List<Periode> periodes(List<Placement> liste, Sejour sejour) {
        Instant maintenant = Instant.now();
        List<Periode> periodes = new ArrayList<>();
        for (Placement p : liste) {
            Instant fin = p.getFin() != null ? p.getFin() : sejour.getSortieLe() != null ? sejour.getSortieLe() : maintenant;
            periodes.add(new Periode(p, nuits(p.getDebut(), fin)));
        }
        // Un séjour entamé compte au moins une nuitée, facturée au dernier lit occupé.
        if (!periodes.isEmpty() && periodes.stream().mapToLong(Periode::nuits).sum() == 0) {
            Periode derniere = periodes.remove(periodes.size() - 1);
            periodes.add(new Periode(derniere.placement(), 1));
        }
        return periodes;
    }

    private Facturation facturation(List<Placement> liste, List<ActeSejour> actes, List<ReglementSejour> paiements, Sejour sejour) {
        long nuitees = periodes(liste, sejour).stream().mapToLong(p -> p.nuits() * p.placement().getTarifNuitee()).sum();
        long montantActes = actes.stream().mapToLong(ActeSejour::montant).sum();
        long encaisse = paiements.stream().filter(r -> r.getAnnuleLe() == null).mapToLong(ReglementSejour::getMontant).sum();
        long total = nuitees + montantActes;
        long part = tiersPayant.part(Source.SEJOUR, sejour.getId(), total);
        return new Facturation(nuitees, montantActes, total, encaisse, total - part - encaisse, paiements.stream().map(Recu::new).toList(),
                part, tiersPayant.vue(Source.SEJOUR, sejour.getId(), total));
    }

    private Dossier vue(Sejour sejour) {
        List<Placement> liste = placements.duSejour(sejour.getId());
        List<ActeSejour> actesSejour = actes.findBySejour_IdOrderByIdAsc(sejour.getId());
        List<ReglementSejour> paiements = reglements.findBySejour_IdOrderByIdAsc(sejour.getId());
        Patient patient = sejour.getPatient();
        Lit lit = sejour.getLit();
        return new Dossier(sejour.getId(), patient.getId(), nomComplet(patient), patient.getNumeroDossier(),
                lit.getId(), lit.getChambre().getUnite().getNom(), lit.getChambre().getNumero(), lit.getNumero(),
                sejour.getMotif(), sejour.getMedecinReferent(), sejour.getEntreeLe(), sejour.getSortiePrevue(),
                sejour.getSortieLe(), sejour.getModeSortie(), sejour.getResumeSortie(), sejour.enCours(),
                periodes(liste, sejour).stream().map(VuePlacement::new).toList(),
                actesSejour.stream().map(VueActe::new).toList(),
                facturation(liste, actesSejour, paiements, sejour));
    }

    // ---------------------------------------------------------------- Contrôles

    private Sejour verrouiller(Long id) {
        return sejours.verrouiller(id).orElseThrow(HospitalisationService::sejourIntrouvable);
    }

    private Sejour sejourEnCours(Long id) {
        Sejour sejour = verrouiller(id);
        if (!sejour.enCours()) throw erreur(HttpStatus.CONFLICT, "Ce séjour est clôturé.");
        return sejour;
    }

    private Placement placementCourant(Sejour sejour) {
        return placements.duSejour(sejour.getId()).stream().filter(p -> p.getFin() == null).reduce((a, b) -> b)
                .orElseThrow(() -> erreur(HttpStatus.CONFLICT, "Placement du séjour introuvable."));
    }

    private Lit litDisponible(Long id) {
        Lit lit = lits.verrouiller(id).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Lit introuvable."));
        if (!lit.getChambre().isActif() || !lit.getChambre().getUnite().isActif()) {
            throw erreur(HttpStatus.CONFLICT, "Cette chambre n’accueille plus de patients.");
        }
        if (lit.getEtat() != Lit.Etat.LIBRE) {
            throw erreur(HttpStatus.CONFLICT, switch (lit.getEtat()) {
                case OCCUPE -> "Ce lit est déjà occupé.";
                case NETTOYAGE -> "Ce lit attend son nettoyage.";
                default -> "Ce lit est hors service.";
            });
        }
        return lit;
    }

    /** Comparaison faite en Java : la casse des lettres accentuées ne dépend pas de la collation de la base. */
    private boolean nomPris(String nom, Long sauf) {
        return unites.findAll().stream().anyMatch(u -> !u.getId().equals(sauf) && u.getNom().equalsIgnoreCase(nom));
    }

    private static Chambre.Categorie categorie(Chambre.Categorie categorie) {
        return categorie == null ? Chambre.Categorie.COMMUNE : categorie;
    }

    private static long montant(BigDecimal valeur, boolean zeroPermis) {
        BigDecimal minimum = zeroPermis ? BigDecimal.ZERO : BigDecimal.ONE;
        if (valeur == null || valeur.compareTo(minimum) < 0 || valeur.compareTo(BigDecimal.valueOf(10_000_000_000L)) > 0
                || valeur.stripTrailingZeros().scale() > 0) {
            throw erreur(HttpStatus.BAD_REQUEST, "Le montant doit être un nombre entier de FCFA.");
        }
        return valeur.longValueExact();
    }

    private static int quantite(BigDecimal valeur) {
        if (valeur == null || valeur.compareTo(BigDecimal.ONE) < 0 || valeur.compareTo(BigDecimal.valueOf(10_000)) > 0
                || valeur.stripTrailingZeros().scale() > 0) {
            throw erreur(HttpStatus.BAD_REQUEST, "La quantité doit être un nombre entier positif.");
        }
        return valeur.intValueExact();
    }

    private static String texte(String valeur, int maximum) {
        if (valeur == null || valeur.isBlank() || valeur.strip().length() > maximum) {
            throw erreur(HttpStatus.BAD_REQUEST, "Vérifiez les informations saisies.");
        }
        return valeur.strip();
    }

    private static String optionnel(String valeur, int maximum) {
        if (valeur == null || valeur.isBlank()) return null;
        return texte(valeur, maximum);
    }

    private static String nomComplet(Patient patient) {
        return ((patient.getPrenom() == null ? "" : patient.getPrenom()) + " " + (patient.getNom() == null ? "" : patient.getNom())).strip();
    }

    private static ResponseStatusException sejourIntrouvable() {
        return erreur(HttpStatus.NOT_FOUND, "Séjour introuvable.");
    }

    private static ResponseStatusException erreur(HttpStatus code, String message) {
        return new ResponseStatusException(code, message);
    }

    // ---------------------------------------------------------------- Demandes et vues

    public record FicheUnite(String nom, String description, Boolean actif) {}
    public record FicheChambre(Long uniteId, String numero, Chambre.Categorie categorie, BigDecimal tarifNuitee, Integer nombreLits,
                               Boolean actif) {}
    public record FicheLit(Long chambreId, String numero) {}
    public record ChangementEtat(Lit.Etat etat) {}
    public record Admission(Long patientId, Long litId, String motif, String medecinReferent, LocalDate sortiePrevue) {}
    public record Transfert(Long litId, String motif) {}
    public record Sortie(Sejour.ModeSortie mode, String resume) {}
    public record NouvelActe(String libelle, BigDecimal quantite, BigDecimal prixUnitaire) {}

    public record Plan(Compteurs compteurs, List<VueUnite> unites) {}
    public record Compteurs(long total, long libres, long occupes, long nettoyage, long horsService, int tauxOccupation) {}
    public record VueUnite(Long id, String nom, String description, boolean actif, List<VueChambre> chambres) {}
    public record VueChambre(Long id, String numero, Chambre.Categorie categorie, long tarifNuitee, boolean actif, List<VueLit> lits) {
        VueChambre(Chambre c, List<VueLit> lits) {
            this(c.getId(), c.getNumero(), c.getCategorie(), c.getTarifNuitee(), c.isActif(), lits);
        }
    }
    public record VueLit(Long id, String numero, Lit.Etat etat, Occupant occupant) {
        VueLit(Lit lit, Sejour sejour) {
            this(lit.getId(), lit.getNumero(), lit.getEtat(), sejour == null ? null : new Occupant(sejour.getId(),
                    sejour.getPatient().getId(), nomComplet(sejour.getPatient()), sejour.getPatient().getNumeroDossier(),
                    sejour.getEntreeLe(), sejour.getSortiePrevue()));
        }
    }
    public record Occupant(Long sejourId, Long patientId, String patient, String numeroDossier, Instant entreeLe,
                           LocalDate sortiePrevue) {}
    public record ResumeSejour(Long id, Long patientId, String patient, String numeroDossier, String unite, String chambre, String lit,
                               String motif, Instant entreeLe, LocalDate sortiePrevue, Instant sortieLe, Sejour.ModeSortie modeSortie,
                               long jours) {
        ResumeSejour(Sejour s) {
            this(s.getId(), s.getPatient().getId(), nomComplet(s.getPatient()), s.getPatient().getNumeroDossier(),
                    s.getLit().getChambre().getUnite().getNom(), s.getLit().getChambre().getNumero(), s.getLit().getNumero(),
                    s.getMotif(), s.getEntreeLe(), s.getSortiePrevue(), s.getSortieLe(), s.getModeSortie(),
                    Math.max(1, nuits(s.getEntreeLe(), s.getSortieLe() == null ? Instant.now() : s.getSortieLe())));
        }
    }
    public record Dossier(Long id, Long patientId, String patient, String numeroDossier, Long litId, String unite, String chambre,
                          String lit, String motif, String medecinReferent, Instant entreeLe, LocalDate sortiePrevue,
                          Instant sortieLe, Sejour.ModeSortie modeSortie, String resumeSortie, boolean enCours,
                          List<VuePlacement> placements, List<VueActe> actes, Facturation facturation) {}
    private record Periode(Placement placement, long nuits) {}
    public record VuePlacement(Long id, String unite, String chambre, String lit, Instant debut, Instant fin, long tarifNuitee,
                               long nuits, long montant, String motif) {
        VuePlacement(Periode p) {
            this(p.placement().getId(), p.placement().getLit().getChambre().getUnite().getNom(),
                    p.placement().getLit().getChambre().getNumero(), p.placement().getLit().getNumero(), p.placement().getDebut(),
                    p.placement().getFin(), p.placement().getTarifNuitee(), p.nuits(), p.nuits() * p.placement().getTarifNuitee(),
                    p.placement().getMotif());
        }
    }
    public record VueActe(Long id, String libelle, int quantite, long prixUnitaire, long montant, Instant ajouteLe, Long auteur,
                          Instant annuleLe, String motifAnnulation) {
        VueActe(ActeSejour a) {
            this(a.getId(), a.getLibelle(), a.getQuantite(), a.getPrixUnitaire(), a.getQuantite() * a.getPrixUnitaire(), a.getAjouteLe(),
                    a.getAuteur(), a.getAnnuleLe(), a.getMotifAnnulation());
        }
    }
    public record Facturation(long nuitees, long actes, long total, long encaisse, long reste, List<Recu> paiements,
                              long partAssureur, TiersPayant.Vue priseEnCharge) {}
    public record Recu(Long id, long montant, Mode mode, Instant datePaiement, Long caissierId, String referenceExterne,
                       Instant annuleLe, Long annulePar, String motifAnnulation) {
        Recu(ReglementSejour r) {
            this(r.getId(), r.getMontant(), r.getMode(), r.getDatePaiement(), r.getCaissierId(), r.getReferenceExterne(),
                    r.getAnnuleLe(), r.getAnnulePar(), r.getMotifAnnulation());
        }
    }
}
