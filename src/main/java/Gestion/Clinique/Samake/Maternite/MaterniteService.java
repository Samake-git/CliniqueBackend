package Gestion.Clinique.Samake.Maternite;

import Gestion.Clinique.Samake.Caisse.ActeTarife;

import Gestion.Clinique.Samake.Dossier.DossierPatientService;
import Gestion.Clinique.Samake.Hospitalisation.Sejour;
import Gestion.Clinique.Samake.Hospitalisation.SejourRepository;
import Gestion.Clinique.Samake.Maternite.Accouchement.*;
import Gestion.Clinique.Samake.Maternite.ConsultationPostnatale.Allaitement;
import Gestion.Clinique.Samake.Maternite.ConsultationPostnatale.Cicatrice;
import Gestion.Clinique.Samake.Maternite.ConsultationPostnatale.Cordon;
import Gestion.Clinique.Samake.Maternite.ConsultationPostnatale.Lochies;
import Gestion.Clinique.Samake.Maternite.ConsultationPostnatale.Seins;
import Gestion.Clinique.Samake.Maternite.ConsultationPrenatale.Presentation;
import Gestion.Clinique.Samake.Maternite.ConsultationPrenatale.Proteinurie;
import Gestion.Clinique.Samake.Maternite.ExamenPrenatal.Interpretation;
import Gestion.Clinique.Samake.Maternite.Grossesse.Risque;
import Gestion.Clinique.Samake.Maternite.Grossesse.Statut;
import Gestion.Clinique.Samake.Maternite.NouveauNe.Issue;
import Gestion.Clinique.Samake.Maternite.NouveauNe.Sexe;
import Gestion.Clinique.Samake.Maternite.Obstetrique.Antecedent;
import Gestion.Clinique.Samake.Maternite.Obstetrique.Complication;
import Gestion.Clinique.Samake.Maternite.Obstetrique.Conseil;
import Gestion.Clinique.Samake.Maternite.Obstetrique.Plainte;
import Gestion.Clinique.Samake.Maternite.SurveillancePostPartum.Globe;
import Gestion.Clinique.Samake.Maternite.SurveillancePostPartum.Saignement;
import Gestion.Clinique.Samake.Model.Patient;
import Gestion.Clinique.Samake.Model.RoleType;
import Gestion.Clinique.Samake.Model.StatusCompte;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Repository.PatientRepository;
import Gestion.Clinique.Samake.Repository.RoleRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

import static Gestion.Clinique.Samake.Maternite.AlertesMaternite.SEMAINE;
import static Gestion.Clinique.Samake.Maternite.Saisie.*;

/**
 * Maternité : suivi des grossesses (CPN, bilans prénatals, PTME), accouchement et nouveau-nés, suites de couches des six
 * premières heures, consultations postnatales (CPoN) et planification familiale. Tout ce qui est saisi reste modifiable.
 * Les alertes sont calculées à chaque lecture à partir des dernières données.
 */
@Service
@Transactional(readOnly = true)
public class MaterniteService {
    static final ZoneId ZONE = ZoneId.of("Africa/Bamako");
    private static final SecureRandom HASARD = new SecureRandom();

    private final GrossesseRepository grossesses;
    private final ConsultationPrenataleRepository prenatales;
    private final AccouchementRepository accouchements;
    private final NouveauNeRepository nouveauNes;
    private final ConsultationPostnataleRepository postnatales;
    private final ExamenPrenatalRepository examens;
    private final SuiviPtmeRepository ptmes;
    private final SurveillancePostPartumRepository surveillances;
    private final AdmissionTravailRepository admissions;
    private final SuiviTravailRepository partographe;
    private final ConsultationPfRepository pfs;
    private final PatientRepository patients;
    private final SejourRepository sejours;
    private final RoleRepository roles;
    private final PasswordEncoder encodeur;
    private final DossierPatientService dossiers;
    private final Gestion.Clinique.Samake.Caisse.PrestationsCaisse caisse;

    public MaterniteService(GrossesseRepository grossesses, ConsultationPrenataleRepository prenatales, AccouchementRepository accouchements,
                            NouveauNeRepository nouveauNes, ConsultationPostnataleRepository postnatales, ExamenPrenatalRepository examens,
                            SuiviPtmeRepository ptmes, SurveillancePostPartumRepository surveillances, ConsultationPfRepository pfs,
                            PatientRepository patients, SejourRepository sejours, RoleRepository roles, PasswordEncoder encodeur,
                            DossierPatientService dossiers, AdmissionTravailRepository admissions, SuiviTravailRepository partographe,
                            Gestion.Clinique.Samake.Caisse.PrestationsCaisse caisse) {
        this.caisse = caisse;
        this.grossesses = grossesses;
        this.prenatales = prenatales;
        this.accouchements = accouchements;
        this.nouveauNes = nouveauNes;
        this.postnatales = postnatales;
        this.examens = examens;
        this.ptmes = ptmes;
        this.surveillances = surveillances;
        this.pfs = pfs;
        this.patients = patients;
        this.sejours = sejours;
        this.roles = roles;
        this.encodeur = encodeur;
        this.dossiers = dossiers;
        this.admissions = admissions;
        this.partographe = partographe;
    }

    // ---------------------------------------------------------------- Lecture

    /** Listes de choix de la maternité, avec leurs libellés. */
    public Referentiels referentiels() {
        return new Referentiels(
                Arrays.stream(Risque.values()).map(r -> new Choix(r.name(), r.libelle, null)).toList(),
                Arrays.stream(Antecedent.values()).map(a -> new Choix(a.name(), a.libelle, a.famille.libelle)).toList(),
                Arrays.stream(Plainte.values()).map(p -> new Choix(p.name(), p.libelle, p.danger ? "DANGER" : null)).toList(),
                Arrays.stream(Conseil.values()).map(c -> new Choix(c.name(), c.libelle, null)).toList(),
                Arrays.stream(Presentation.values()).map(p -> new Choix(p.name(), p.libelle,
                        p.siege() ? "Siège" : p.name().startsWith("CEPHALIQUE") ? "Céphalique" : "Autre")).toList(),
                Arrays.stream(Complication.values()).map(c -> new Choix(c.name(), c.libelle, null)).toList(),
                Arrays.stream(ExamenPrenatal.Code.values()).map(c -> new ChoixBilan(c.name(), c.libelle, c.moment, c.essentiel)).toList(),
                Arrays.stream(ConsultationPf.Methode.values()).map(m -> new ChoixMethode(m.name(), m.libelle, m.jours, m.annees, m.parUnite)).toList(),
                Arrays.stream(ConsultationPf.Type.values()).map(t -> new Choix(t.name(), t.libelle, null)).toList(),
                Arrays.stream(SuiviPtme.StatutVih.values()).map(s -> new Choix(s.name(), s.libelle, null)).toList(),
                Arrays.stream(AlertesMaternite.CALENDRIER_OMS).boxed().toList());
    }

    public enum VueListe { EN_COURS, RECENTES }
    public enum FiltreListe { TOUTES, RISQUE, TERME, MANQUE }
    public record PageGrossesses(List<Resume> lignes, long total, int page, int taille, int pages) { }

    /** Taille des lots chargés en mémoire pour calculer alertes et rendez-vous (filtres « à risque » et « rendez-vous manqués »). */
    private static final int LOT = 400;

    /**
     * Liste paginée de la maternité. La recherche, le terme et la pagination se font en base ; les filtres qui dépendent des alertes
     * (risque, rendez-vous manqué) sont calculés lot par lot, sans jamais charger toute la base en une fois.
     */
    @Transactional(readOnly = true)
    public PageGrossesses liste(VueListe vue, FiltreListe filtre, String recherche, int page, int taille) {
        LocalDate aujourdHui = LocalDate.now(ZONE);
        int t = Math.max(5, Math.min(taille, 100));
        int numero = Math.max(0, page);
        String q = recherche == null || recherche.isBlank() ? null : "%" + recherche.strip().toLowerCase(Locale.ROOT).replace("%", "").replace("_", "") + "%";
        FiltreListe f = vue == VueListe.RECENTES || filtre == null ? FiltreListe.TOUTES : filtre;
        if (f == FiltreListe.TOUTES || f == FiltreListe.TERME) {
            org.springframework.data.domain.Page<Grossesse> res = vue == VueListe.RECENTES
                    ? grossesses.pageTerminees(aujourdHui.minusDays(60), q, PageRequest.of(numero, t))
                    : grossesses.pageEnCours(f == FiltreListe.TERME ? aujourdHui.plusDays(14) : null, q, PageRequest.of(numero, t));
            return new PageGrossesses(resumes(res.getContent(), aujourdHui), res.getTotalElements(), numero, t, res.getTotalPages());
        }
        List<Resume> retenus = new ArrayList<>();
        int lot = 0;
        while (true) {
            org.springframework.data.domain.Page<Grossesse> res = grossesses.pageEnCours(null, q, PageRequest.of(lot++, LOT));
            for (Resume r : resumes(res.getContent(), aujourdHui)) {
                boolean garde = f == FiltreListe.RISQUE ? r.alertes().stream().anyMatch(a -> a.niveau() == Niveau.DANGER)
                        : r.prochainRendezVous() != null && r.prochainRendezVous().isBefore(aujourdHui);
                if (garde) retenus.add(r);
            }
            if (!res.hasNext()) break;
        }
        int de = Math.min(numero * t, retenus.size());
        return new PageGrossesses(retenus.subList(de, Math.min(de + t, retenus.size())), retenus.size(), numero, t,
                (retenus.size() + t - 1) / t);
    }

    /** Résumés d'un lot de grossesses, avec toutes les données liées chargées en quelques requêtes groupées. */
    private List<Resume> resumes(List<Grossesse> lot, LocalDate aujourdHui) {
        if (lot.isEmpty()) return List.of();
        List<Long> ids = lot.stream().map(Grossesse::getId).toList();
        Map<Long, List<ConsultationPrenatale>> cpn = prenatales.desGrossesses(ids).stream().collect(Collectors.groupingBy(c -> c.getGrossesse().getId()));
        Map<Long, List<ExamenPrenatal>> bilans = examens.findByGrossesse_IdIn(ids).stream()
                .sorted(Comparator.comparing(ExamenPrenatal::getFaitLe).thenComparing(ExamenPrenatal::getId))
                .collect(Collectors.groupingBy(e -> e.getGrossesse().getId()));
        Map<Long, SuiviPtme> suivis = ptmes.findByGrossesse_IdIn(ids).stream().collect(Collectors.toMap(s -> s.getGrossesse().getId(), Function.identity()));
        Map<Long, Accouchement> parGrossesse = accouchements.findByGrossesse_IdIn(ids).stream()
                .collect(Collectors.toMap(a -> a.getGrossesse().getId(), Function.identity()));
        Map<Long, List<NouveauNe>> enfants = parGrossesse.isEmpty() ? Map.of() : nouveauNes.findByAccouchement_IdIn(
                parGrossesse.values().stream().map(Accouchement::getId).toList()).stream().collect(Collectors.groupingBy(n -> n.getAccouchement().getId()));
        return lot.stream().map(g -> {
            Accouchement a = parGrossesse.get(g.getId());
            return resume(g, cpn.getOrDefault(g.getId(), List.of()), bilans.getOrDefault(g.getId(), List.of()), suivis.get(g.getId()), a,
                    a == null ? List.of() : enfants.getOrDefault(a.getId(), List.of()), aujourdHui);
        }).toList();
    }

    /** Tableau de la maternité : grossesses en cours, issues récentes, rendez-vous PF et chiffres du mois. */
    public Tableau tableau() {
        LocalDate aujourdHui = LocalDate.now(ZONE);
        List<Grossesse> enCours = grossesses.enCours(PageRequest.of(0, 1000));
        List<Grossesse> terminees = grossesses.termineesDepuis(aujourdHui.minusDays(60), PageRequest.of(0, 200));
        List<Long> ids = new ArrayList<>();
        enCours.forEach(g -> ids.add(g.getId()));
        terminees.forEach(g -> ids.add(g.getId()));
        Map<Long, List<ConsultationPrenatale>> cpn = ids.isEmpty() ? Map.of() : prenatales.desGrossesses(ids).stream()
                .collect(Collectors.groupingBy(c -> c.getGrossesse().getId()));
        Map<Long, List<ExamenPrenatal>> bilans = ids.isEmpty() ? Map.of() : examens.findByGrossesse_IdIn(ids).stream()
                .sorted(Comparator.comparing(ExamenPrenatal::getFaitLe).thenComparing(ExamenPrenatal::getId))
                .collect(Collectors.groupingBy(e -> e.getGrossesse().getId()));
        Map<Long, SuiviPtme> suivis = ids.isEmpty() ? Map.of() : ptmes.findByGrossesse_IdIn(ids).stream()
                .collect(Collectors.toMap(s -> s.getGrossesse().getId(), Function.identity()));
        Map<Long, Accouchement> parGrossesse = ids.isEmpty() ? Map.of() : accouchements.findByGrossesse_IdIn(ids).stream()
                .collect(Collectors.toMap(a -> a.getGrossesse().getId(), Function.identity()));
        Map<Long, List<NouveauNe>> enfants = parGrossesse.isEmpty() ? Map.of() : nouveauNes.findByAccouchement_IdIn(
                        parGrossesse.values().stream().map(Accouchement::getId).toList()).stream()
                .collect(Collectors.groupingBy(n -> n.getAccouchement().getId()));

        List<Resume> resumesEnCours = enCours.stream().map(g -> resume(g, cpn.getOrDefault(g.getId(), List.of()),
                bilans.getOrDefault(g.getId(), List.of()), suivis.get(g.getId()), null, List.of(), aujourdHui)).toList();
        List<Resume> resumesTerminees = terminees.stream().map(g -> {
            Accouchement a = parGrossesse.get(g.getId());
            return resume(g, cpn.getOrDefault(g.getId(), List.of()), bilans.getOrDefault(g.getId(), List.of()), suivis.get(g.getId()), a,
                    a == null ? List.of() : enfants.getOrDefault(a.getId(), List.of()), aujourdHui);
        }).toList();

        LocalDate debutMois = aujourdHui.withDayOfMonth(1);
        List<Accouchement> duMois = accouchements.entre(debutMois.atStartOfDay(ZONE).toInstant(), aujourdHui.plusDays(1).atStartOfDay(ZONE).toInstant());
        List<NouveauNe> naissances = duMois.isEmpty() ? List.of()
                : nouveauNes.findByAccouchement_IdIn(duMois.stream().map(Accouchement::getId).toList());
        List<RendezVousPf> pf = rendezVousPf(aujourdHui);
        long totalEnCours = grossesses.countByStatut(Statut.EN_COURS);
        int aRisque = (int) resumesEnCours.stream().filter(r -> r.alertes().stream().anyMatch(a -> a.niveau() == Niveau.DANGER)).count();
        int rdvDuJour = (int) resumesEnCours.stream().filter(r -> aujourdHui.equals(r.prochainRendezVous())).count();
        if (totalEnCours > enCours.size()) {
            // Au-delà du premier millier, les alertes sont calculées lot par lot pour que les chiffres restent exacts.
            for (int lot = 2; ; lot++) { // lots de 500 à partir du 1 001e dossier (les 1 000 premiers sont déjà comptés)
                org.springframework.data.domain.Page<Grossesse> res = grossesses.pageEnCours(null, null, PageRequest.of(lot, 500));
                for (Resume r : resumes(res.getContent(), aujourdHui)) {
                    if (r.alertes().stream().anyMatch(x -> x.niveau() == Niveau.DANGER)) aRisque++;
                    if (aujourdHui.equals(r.prochainRendezVous())) rdvDuJour++;
                }
                if (!res.hasNext()) break;
            }
        }
        Indicateurs indicateurs = new Indicateurs((int) totalEnCours, (int) grossesses.termeAvant(aujourdHui.plusDays(14)), aRisque, rdvDuJour,
                duMois.size(), (int) naissances.stream().filter(NouveauNe::vivant).count(),
                (int) duMois.stream().filter(a -> a.getMode() == Mode.CESARIENNE).count(),
                (int) pfs.depuis(debutMois), (int) pf.stream().filter(r -> r.prochainRendezVous().isBefore(aujourdHui)).count());
        return new Tableau(aujourdHui, indicateurs, resumesEnCours, resumesTerminees, pf);
    }

    /** Dernière consultation PF de chaque cliente, quand son rendez-vous est dépassé ou dans les sept jours. */
    private List<RendezVousPf> rendezVousPf(LocalDate aujourdHui) {
        List<ConsultationPf> proches = pfs.rendezVousJusqua(aujourdHui.plusDays(7), PageRequest.of(0, 500));
        if (proches.isEmpty()) return List.of();
        Map<Long, ConsultationPf> dernieres = new HashMap<>();
        for (ConsultationPf c : pfs.desPatientes(proches.stream().map(c -> c.getPatient().getId()).collect(Collectors.toSet()))) {
            dernieres.put(c.getPatient().getId(), c);
        }
        return dernieres.values().stream()
                .filter(c -> c.getProchainRendezVous() != null && !c.getProchainRendezVous().isAfter(aujourdHui.plusDays(7))
                        && c.getType() != ConsultationPf.Type.ARRET && c.getProchainRendezVous().isAfter(aujourdHui.minusDays(180)))
                .sorted(Comparator.comparing(ConsultationPf::getProchainRendezVous))
                .map(c -> new RendezVousPf(c.getPatient().getId(), nom(c.getPatient()), c.getPatient().getNumeroDossier(),
                        c.getPatient().getPhone(), c.getMethode(), c.getMethode().libelle, c.getFaiteLe(), c.getProchainRendezVous(),
                        (int) ChronoUnit.DAYS.between(c.getProchainRendezVous(), aujourdHui)))
                .toList();
    }

    public Dossier dossier(Long id) {
        return vue(grossesses.findById(id).orElseThrow(MaterniteService::introuvable));
    }

    public List<Resume> dePatiente(Long patientId) {
        LocalDate aujourdHui = LocalDate.now(ZONE);
        return grossesses.dePatiente(patientId).stream().map(g -> {
            Accouchement a = accouchements.findByGrossesse_Id(g.getId()).orElse(null);
            return resume(g, actives(prenatales.findByGrossesse_IdOrderByFaiteLeAscIdAsc(g.getId())),
                    examens.findByGrossesse_IdOrderByFaitLeAscIdAsc(g.getId()), ptmes.findByGrossesse_Id(g.getId()).orElse(null), a,
                    a == null ? List.of() : nouveauNes.findByAccouchement_IdOrderByRangAsc(a.getId()), aujourdHui);
        }).toList();
    }

    // ---------------------------------------------------------------- Grossesse

    @Transactional
    public Dossier ouvrir(FicheGrossesse fiche, Utilisateur auteur) {
        if (fiche.patientId() == null) throw erreur(HttpStatus.BAD_REQUEST, "Choisissez la patiente.");
        Patient patient = patiente(fiche.patientId());
        if (grossesses.existsByPatient_IdAndStatut(patient.getId(), Statut.EN_COURS)) {
            throw erreur(HttpStatus.CONFLICT, "Cette patiente a déjà une grossesse en cours : ouvrez-la depuis la liste.");
        }
        Grossesse grossesse = new Grossesse(patient, auteur.getId());
        renseigner(grossesse, fiche);
        return vue(grossesses.saveAndFlush(grossesse));
    }

    /** Toutes les informations de la grossesse restent modifiables, y compris après l'accouchement. */
    @Transactional
    public Dossier modifier(Long id, FicheGrossesse fiche) {
        Grossesse grossesse = grossesses.verrouiller(id).orElseThrow(MaterniteService::introuvable);
        renseigner(grossesse, fiche);
        List<ConsultationPrenatale> cpn = prenatales.findByGrossesse_IdOrderByFaiteLeAscIdAsc(id);
        for (ConsultationPrenatale c : cpn) {
            if (c.getFaiteLe().isBefore(grossesse.debut())) {
                throw erreur(HttpStatus.BAD_REQUEST, "Avec cette datation, la CPN du " + c.getFaiteLe() + " précéderait le début de la grossesse.");
            }
            c.redater();
        }
        accouchements.findByGrossesse_Id(id).ifPresent(a -> {
            int age = grossesse.ageGestationnel(LocalDate.ofInstant(a.getSurvenuLe(), ZONE));
            if (age < 22 * SEMAINE || age > 45 * SEMAINE) throw erreur(HttpStatus.BAD_REQUEST, "Cette datation donnerait un accouchement à " + AlertesMaternite.sa(age) + ".");
            a.dater(a.getSurvenuLe(), age, a.getMode(), a.getEtatMere());
        });
        grossesses.flush();
        return vue(grossesse);
    }

    @Transactional
    public Dossier interrompre(Long id, Interruption demande) {
        Grossesse grossesse = enCours(id);
        LocalDate jour = demande.date() == null ? LocalDate.now(ZONE) : demande.date();
        if (jour.isAfter(LocalDate.now(ZONE)) || jour.isBefore(grossesse.debut())) throw erreur(HttpStatus.BAD_REQUEST, "Vérifiez la date.");
        grossesse.interrompre(jour, texte(demande.motif(), 300,
                "Indiquez le motif : fausse couche, grossesse extra-utérine, interruption thérapeutique, transfert…"));
        grossesses.flush();
        return vue(grossesse);
    }

    private static void renseigner(Grossesse grossesse, FicheGrossesse fiche) {
        LocalDate reference = grossesse.enCours() || grossesse.getFinLe() == null ? LocalDate.now(ZONE) : grossesse.getFinLe();
        LocalDate ddr = fiche.ddr();
        if (ddr != null && (ddr.isAfter(reference) || ddr.isBefore(reference.minusWeeks(45)))) {
            throw erreur(HttpStatus.BAD_REQUEST, grossesse.enCours() ? "La date des dernières règles doit dater de moins de 45 semaines."
                    : "La date des dernières règles doit précéder la fin de la grossesse de moins de 45 semaines.");
        }
        LocalDate terme = fiche.termePrevu() != null ? fiche.termePrevu() : ddr == null ? null : ddr.plusDays(Grossesse.DUREE_JOURS);
        if (terme == null) throw erreur(HttpStatus.BAD_REQUEST, "Indiquez la date des dernières règles ou le terme prévu à l’échographie.");
        if (terme.isBefore(reference.minusWeeks(5)) || terme.isAfter(reference.plusWeeks(42))) {
            throw erreur(HttpStatus.BAD_REQUEST, "Le terme prévu doit se situer entre 5 semaines passées et 42 semaines à venir.");
        }
        int gestite = entierRequis(fiche.gestite(), 1, 25, "La gestité (nombre de grossesses, celle-ci comprise) va de 1 à 25.");
        int parite = valeur(entier(fiche.parite(), 0, 24, "La parité va de 0 à 24."));
        int vivants = valeur(entier(fiche.enfantsVivants(), 0, 30, "Le nombre d’enfants vivants va de 0 à 30."));
        int avortements = valeur(entier(fiche.avortements(), 0, 24, "Le nombre d’avortements va de 0 à 24."));
        int cesariennes = valeur(entier(fiche.cesariennes(), 0, 10, "Le nombre de césariennes va de 0 à 10."));
        if (parite + avortements > gestite - 1) {
            throw erreur(HttpStatus.BAD_REQUEST, "Parité et avortements dépassent les grossesses antérieures (gestité − 1).");
        }
        if (cesariennes > parite) throw erreur(HttpStatus.BAD_REQUEST, "Il ne peut y avoir plus de césariennes que d’accouchements.");
        LocalDate debut = ddr != null ? ddr : terme.minusDays(Grossesse.DUREE_JOURS);
        LocalDate dernier = fiche.dernierAccouchement();
        if (dernier != null) {
            if (parite == 0) throw erreur(HttpStatus.BAD_REQUEST, "Un dernier accouchement est indiqué : la parité doit être d’au moins 1.");
            if (!dernier.isBefore(debut) || dernier.isBefore(debut.minusYears(40))) {
                throw erreur(HttpStatus.BAD_REQUEST, "Le dernier accouchement doit précéder le début de cette grossesse.");
            }
        }
        Integer vat = entier(fiche.vatAnterieures(), 0, 5, "Les doses de VAT reçues avant la grossesse vont de 0 à 5.");
        Integer taille = entier(fiche.tailleMere(), 120, 200, "La taille de la mère va de 120 à 200 cm.");
        Set<Antecedent> coches = EnumSet.noneOf(Antecedent.class);
        if (fiche.antecedentsCoches() != null) fiche.antecedentsCoches().stream().filter(Objects::nonNull).forEach(coches::add);
        if (cesariennes > 0) coches.add(Antecedent.CESARIENNE);
        if (avortements > 0) coches.add(Antecedent.AVORTEMENT);
        Set<Risque> risques = EnumSet.noneOf(Risque.class);
        if (fiche.risques() != null) fiche.risques().stream().filter(Objects::nonNull).forEach(risques::add);
        risques.addAll(risquesDe(coches));
        if (parite >= 5) risques.add(Risque.GRANDE_MULTIPARE);
        if (taille != null && taille < 150) risques.add(Risque.PETITE_TAILLE);
        if (dernier != null && ChronoUnit.MONTHS.between(dernier, debut) < 24) risques.add(Risque.IIG_COURT);
        grossesse.renseigner(ddr, terme, gestite, parite, vivants, avortements, cesariennes, risques, optionnel(fiche.antecedents(), 1000));
        grossesse.completer(coches, dernier, vat, taille);
    }

    /** Facteurs de risque qui découlent des antécédents cochés. */
    static Set<Risque> risquesDe(Set<Antecedent> coches) {
        Set<Risque> risques = EnumSet.noneOf(Risque.class);
        for (Antecedent a : coches) {
            switch (a) {
                case HTA, PRE_ECLAMPSIE -> risques.add(Risque.HTA);
                case DIABETE -> risques.add(Risque.DIABETE);
                case DREPANOCYTOSE -> risques.add(Risque.DREPANOCYTOSE);
                case ASTHME -> risques.add(Risque.ASTHME);
                case CARDIOPATHIE -> risques.add(Risque.CARDIOPATHIE);
                case VIH -> risques.add(Risque.VIH);
                case CESARIENNE, MYOMECTOMIE -> risques.add(Risque.UTERUS_CICATRICIEL);
                case MORT_NE, DECES_NEONATAL -> risques.add(Risque.ANTECEDENT_MORT_NE);
                case HEMORRAGIE -> risques.add(Risque.ANTECEDENT_HEMORRAGIE);
                default -> { }
            }
        }
        return risques;
    }

    // ---------------------------------------------------------------- Consultations prénatales

    @Transactional
    public Dossier consultationPrenatale(Long id, FicheCpn fiche, Utilisateur auteur) {
        Grossesse grossesse = enCours(id);
        LocalDate jour = fiche.faiteLe() == null ? LocalDate.now(ZONE) : fiche.faiteLe();
        List<ConsultationPrenatale> autres = actives(prenatales.findByGrossesse_IdOrderByFaiteLeAscIdAsc(id));
        ConsultationPrenatale cpn = new ConsultationPrenatale(grossesse, autres.size() + 1, jour, auteur.getId(), nom(auteur));
        appliquer(cpn, grossesse, fiche, jour, autres);
        prenatales.saveAndFlush(cpn);
        numeroter(id);
        // Ce qui est dû part à la caisse : la sage-femme n'encaisse pas.
        caisse.facturer(grossesse.getPatient(), ActeTarife.CPN, "cpn-" + cpn.getId(), "CPN du " + jour, auteur.getId());
        return vue(grossesse);
    }

    /** Modifie une CPN : date, plaintes, examen, préventions, conseils. Les règles TPI et VAT sont revérifiées. */
    @Transactional
    public Dossier modifierConsultation(Long cpnId, FicheCpn fiche) {
        ConsultationPrenatale cpn = prenatales.findById(cpnId).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Consultation introuvable."));
        if (cpn.annulee()) throw erreur(HttpStatus.CONFLICT, "Cette consultation est annulée.");
        Grossesse grossesse = grossesses.verrouiller(cpn.getGrossesse().getId()).orElseThrow(MaterniteService::introuvable);
        LocalDate jour = fiche.faiteLe() == null ? cpn.getFaiteLe() : fiche.faiteLe();
        List<ConsultationPrenatale> autres = actives(prenatales.findByGrossesse_IdOrderByFaiteLeAscIdAsc(grossesse.getId())).stream()
                .filter(c -> !c.getId().equals(cpnId)).toList();
        cpn.dater(jour);
        appliquer(cpn, grossesse, fiche, jour, autres);
        prenatales.flush();
        numeroter(grossesse.getId());
        return vue(grossesse);
    }

    private void appliquer(ConsultationPrenatale cpn, Grossesse grossesse, FicheCpn fiche, LocalDate jour, List<ConsultationPrenatale> autres) {
        LocalDate aujourdHui = LocalDate.now(ZONE);
        if (jour.isAfter(aujourdHui)) throw erreur(HttpStatus.BAD_REQUEST, "La consultation ne peut pas être datée dans le futur.");
        if (jour.isBefore(grossesse.debut())) throw erreur(HttpStatus.BAD_REQUEST, "La consultation précède le début de la grossesse.");
        if (grossesse.getFinLe() != null && jour.isAfter(grossesse.getFinLe())) {
            throw erreur(HttpStatus.BAD_REQUEST, "La consultation suit la fin de la grossesse.");
        }
        int age = grossesse.ageGestationnel(jour);
        Integer systolique = entier(fiche.tensionSystolique(), 60, 260, "La tension systolique va de 60 à 260 mmHg.");
        Integer diastolique = entier(fiche.tensionDiastolique(), 30, 180, "La tension diastolique va de 30 à 180 mmHg.");
        verifierTension(systolique, diastolique);
        LocalDate rendezVous = fiche.prochainRendezVous();
        if (rendezVous != null && (!rendezVous.isAfter(jour) || rendezVous.isAfter(jour.plusDays(120)))) {
            throw erreur(HttpStatus.BAD_REQUEST, "Le prochain rendez-vous doit suivre la consultation, dans les quatre mois.");
        }
        Set<Plainte> plaintes = EnumSet.noneOf(Plainte.class);
        if (fiche.plaintes() != null) fiche.plaintes().stream().filter(Objects::nonNull).forEach(plaintes::add);
        if (plaintes.size() > 1) plaintes.remove(Plainte.AUCUNE);
        cpn.plaintes(plaintes, optionnel(fiche.plaintesDetail(), 500));
        cpn.examen(decimal(fiche.poids(), 30, 200, "Le poids va de 30 à 200 kg."), systolique, diastolique,
                entier(fiche.pouls(), 40, 180, "Le pouls va de 40 à 180 par minute."),
                decimal(fiche.temperature(), 34, 43, "La température va de 34 à 43 °C."),
                entier(fiche.hauteurUterine(), 4, 50, "La hauteur utérine va de 4 à 50 cm."),
                entier(fiche.bruitsCoeur(), 60, 220, "Les bruits du cœur fœtal vont de 60 à 220 battements par minute."),
                fiche.mouvementsActifs(), fiche.presentation(), fiche.oedemes(), fiche.proteinurie(), fiche.glycosurie(),
                decimal(fiche.hemoglobine(), 2, 20, "L’hémoglobine va de 2 à 20 g/dL."));
        Integer tpi = entier(fiche.dosePaludisme(), 1, 6, "La dose de TPI (SP) va de 1 à 6.");
        if (tpi != null) verifierTpi(tpi, age, jour, autres);
        Integer vat = entier(fiche.doseTetanos(), 1, 5, "La dose de VAT va de 1 à 5.");
        if (vat != null) verifierVat(vat, grossesse, jour, autres);
        cpn.prevention(tpi, vat, Boolean.TRUE.equals(fiche.ferAcideFolique()), Boolean.TRUE.equals(fiche.moustiquaire()),
                Boolean.TRUE.equals(fiche.deparasitage()));
        Set<Conseil> conseils = EnumSet.noneOf(Conseil.class);
        if (fiche.conseils() != null) fiche.conseils().stream().filter(Objects::nonNull).forEach(conseils::add);
        cpn.conclure(conseils, optionnel(fiche.conseilsTexte(), 1500), optionnel(fiche.examens(), 500), optionnel(fiche.observations(), 1000), rendezVous);
        if (fiche.antecedents() != null) {
            Set<Antecedent> coches = EnumSet.noneOf(Antecedent.class);
            fiche.antecedents().stream().filter(Objects::nonNull).forEach(coches::add);
            grossesse.cocher(coches);
            grossesse.ajouterRisques(risquesDe(coches));
        }
    }

    /** TPI (sulfadoxine-pyriméthamine) : jamais avant 13 SA, au moins 4 semaines entre deux doses, chaque dose une seule fois. */
    private static void verifierTpi(int dose, int age, LocalDate jour, List<ConsultationPrenatale> autres) {
        if (age < AlertesMaternite.TPI_DEBUT_SA * SEMAINE) {
            throw erreur(HttpStatus.BAD_REQUEST, "La SP (TPI) ne se donne pas avant " + AlertesMaternite.TPI_DEBUT_SA
                    + " SA : la grossesse est à " + AlertesMaternite.sa(age) + ".");
        }
        for (ConsultationPrenatale c : autres) {
            if (c.getDosePaludisme() == null) continue;
            if (c.getDosePaludisme() == dose) throw erreur(HttpStatus.BAD_REQUEST, "La dose " + dose + " de TPI est déjà notée le " + c.getFaiteLe() + ".");
            if (Math.abs(ChronoUnit.DAYS.between(c.getFaiteLe(), jour)) < 28) {
                throw erreur(HttpStatus.BAD_REQUEST, "Une dose de TPI a été donnée le " + c.getFaiteLe() + " : espacez les doses d’au moins 4 semaines.");
            }
            if (c.getFaiteLe().isBefore(jour) && c.getDosePaludisme() > dose || c.getFaiteLe().isAfter(jour) && c.getDosePaludisme() < dose) {
                throw erreur(HttpStatus.BAD_REQUEST, "Les doses de TPI doivent se suivre dans l’ordre des dates.");
            }
        }
    }

    /** VAT 1 à 5 : chaque dose une fois, après les doses reçues avant la grossesse, avec l'intervalle minimal du calendrier. */
    private static void verifierVat(int dose, Grossesse grossesse, LocalDate jour, List<ConsultationPrenatale> autres) {
        if (dose <= grossesse.vat()) {
            throw erreur(HttpStatus.BAD_REQUEST, "Elle a reçu " + grossesse.vat() + " dose(s) de VAT avant la grossesse : la prochaine est VAT "
                    + (grossesse.vat() + 1) + ".");
        }
        for (ConsultationPrenatale c : autres) {
            if (c.getDoseTetanos() == null) continue;
            if (c.getDoseTetanos() == dose) throw erreur(HttpStatus.BAD_REQUEST, "La VAT " + dose + " est déjà notée le " + c.getFaiteLe() + ".");
            if (c.getDoseTetanos() == dose - 1) {
                long ecart = ChronoUnit.DAYS.between(c.getFaiteLe(), jour);
                int minimum = AlertesMaternite.VAT_ECART_JOURS[dose];
                if (ecart < minimum) {
                    throw erreur(HttpStatus.BAD_REQUEST, "La VAT " + dose + " se donne au moins " + (minimum >= 365 ? "1 an" : minimum >= 182 ? "6 mois" : "4 semaines")
                            + " après la VAT " + (dose - 1) + " (donnée le " + c.getFaiteLe() + ").");
                }
            }
        }
    }

    /** Numérote les CPN actives dans l'ordre des dates : une CPN saisie en retard prend sa place. */
    private void numeroter(Long grossesse) {
        int numero = 0;
        for (ConsultationPrenatale c : actives(prenatales.findByGrossesse_IdOrderByFaiteLeAscIdAsc(grossesse))) c.numeroter(++numero);
        prenatales.flush();
    }

    @Transactional
    public Dossier annulerConsultation(Long cpnId, String motif) {
        ConsultationPrenatale cpn = prenatales.findById(cpnId).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Consultation introuvable."));
        Grossesse grossesse = grossesses.verrouiller(cpn.getGrossesse().getId()).orElseThrow(MaterniteService::introuvable);
        if (!cpn.annulee()) cpn.annuler(texte(motif, 300, "Indiquez le motif de l’annulation."));
        caisse.annuler("cpn-" + cpn.getId(), "CPN annulée.");
        prenatales.flush();
        numeroter(grossesse.getId());
        return vue(grossesse);
    }

    // ---------------------------------------------------------------- Bilan prénatal

    @Transactional
    public Dossier ajouterExamen(Long id, FicheExamen fiche, Utilisateur auteur) {
        Grossesse grossesse = grossesses.verrouiller(id).orElseThrow(MaterniteService::introuvable);
        ExamenPrenatal examen = new ExamenPrenatal(grossesse, auteur.getId(), nom(auteur));
        appliquer(examen, grossesse, fiche);
        examens.saveAndFlush(examen);
        return vue(grossesse);
    }

    @Transactional
    public Dossier modifierExamen(Long examenId, FicheExamen fiche) {
        ExamenPrenatal examen = examens.findById(examenId).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Examen introuvable."));
        Grossesse grossesse = grossesses.verrouiller(examen.getGrossesse().getId()).orElseThrow(MaterniteService::introuvable);
        appliquer(examen, grossesse, fiche);
        examens.flush();
        return vue(grossesse);
    }

    @Transactional
    public Dossier supprimerExamen(Long examenId) {
        ExamenPrenatal examen = examens.findById(examenId).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Examen introuvable."));
        Grossesse grossesse = examen.getGrossesse();
        examens.delete(examen);
        examens.flush();
        return vue(grossesse);
    }

    private void appliquer(ExamenPrenatal examen, Grossesse grossesse, FicheExamen fiche) {
        ExamenPrenatal.Code code = requis(fiche.code(), "Choisissez l’examen.");
        LocalDate jour = fiche.faitLe() == null ? LocalDate.now(ZONE) : fiche.faitLe();
        if (jour.isAfter(LocalDate.now(ZONE)) || jour.isBefore(grossesse.debut().minusWeeks(4))) {
            throw erreur(HttpStatus.BAD_REQUEST, "La date de l’examen doit se situer pendant la grossesse.");
        }
        String resultat = optionnel(fiche.resultat(), 200);
        Interpretation interpretation = fiche.interpretation() == null ? (resultat == null ? Interpretation.EN_ATTENTE : Interpretation.NORMAL)
                : fiche.interpretation();
        examen.renseigner(code, jour, resultat, interpretation, optionnel(fiche.commentaire(), 500));
        Patient p = grossesse.getPatient();
        if (code == ExamenPrenatal.Code.GROUPE_RHESUS && resultat != null && resultat.length() <= 5
                && (p.getGroupeSanguin() == null || p.getGroupeSanguin().isBlank())) {
            p.setGroupeSanguin(resultat.toUpperCase(Locale.ROOT).replace(" ", ""));
        }
        if (code == ExamenPrenatal.Code.VIH && (interpretation == Interpretation.POSITIF || interpretation == Interpretation.NEGATIF)) {
            SuiviPtme ptme = ptmes.findByGrossesse_Id(grossesse.getId()).orElseGet(() -> ptmes.save(new SuiviPtme(grossesse)));
            if (!ptme.getStatut().positive() || interpretation == Interpretation.POSITIF) {
                SuiviPtme.StatutVih statut = interpretation == Interpretation.NEGATIF ? SuiviPtme.StatutVih.NEGATIVE
                        : ptme.getStatut() == SuiviPtme.StatutVih.POSITIVE_CONNUE ? SuiviPtme.StatutVih.POSITIVE_CONNUE : SuiviPtme.StatutVih.POSITIVE_DEPISTEE;
                ptme.depistage(true, statut, jour, ptme.isResultatAnnonce(), ptme.getPartenaire());
            }
        }
    }

    // ---------------------------------------------------------------- PTME

    @Transactional
    public Dossier ptme(Long id, FichePtme fiche, Utilisateur auteur) {
        Grossesse grossesse = grossesses.verrouiller(id).orElseThrow(MaterniteService::introuvable);
        SuiviPtme suivi = ptmes.findByGrossesse_Id(id).orElseGet(() -> new SuiviPtme(grossesse));
        SuiviPtme.StatutVih statut = fiche.statut() == null ? SuiviPtme.StatutVih.NON_TESTEE : fiche.statut();
        LocalDate aujourdHui = LocalDate.now(ZONE);
        for (LocalDate d : Arrays.asList(fiche.dateDepistage(), fiche.debutArv(), fiche.dateChargeVirale(), fiche.debutProphylaxie(), fiche.datePcr())) {
            if (d != null && d.isAfter(aujourdHui)) throw erreur(HttpStatus.BAD_REQUEST, "Les dates du suivi PTME ne peuvent pas être dans le futur.");
        }
        boolean positive = statut.positive();
        if (!positive && Boolean.TRUE.equals(fiche.sousArv())) {
            throw erreur(HttpStatus.BAD_REQUEST, "Le traitement ARV ne concerne que les femmes vivant avec le VIH.");
        }
        suivi.depistage(Boolean.TRUE.equals(fiche.conseilPreTest()), statut, fiche.dateDepistage(), Boolean.TRUE.equals(fiche.resultatAnnonce()),
                fiche.partenaire());
        suivi.traitement(positive && Boolean.TRUE.equals(fiche.sousArv()), positive ? fiche.debutArv() : null,
                positive ? optionnel(fiche.schemaArv(), 120) : null, positive ? fiche.observance() : null,
                positive ? entier(fiche.chargeVirale(), 0, 10_000_000, "La charge virale va de 0 à 10 000 000 copies/mL.") : null,
                positive ? fiche.dateChargeVirale() : null);
        suivi.enfant(positive ? optionnel(fiche.prophylaxieEnfant(), 120) : null, positive ? fiche.debutProphylaxie() : null,
                positive ? fiche.cotrimoxazoleEnfant() : null, fiche.alimentation(), positive ? fiche.pcrEnfant() : null,
                positive ? fiche.datePcr() : null, positive ? fiche.serologie18Mois() : null, optionnel(fiche.observations(), 1000), nom(auteur));
        if (positive) grossesse.ajouterRisques(EnumSet.of(Risque.VIH));
        ptmes.saveAndFlush(suivi);
        return vue(grossesse);
    }

    // ---------------------------------------------------------------- Accouchement

    @Transactional
    public Dossier accoucher(Long id, FicheAccouchement fiche, Utilisateur auteur) {
        Grossesse grossesse = enCours(id);
        if (accouchements.findByGrossesse_Id(id).isPresent()) throw erreur(HttpStatus.CONFLICT, "L’accouchement est déjà enregistré.");
        List<FicheNouveauNe> enfants = fiche.enfants() == null ? List.of() : fiche.enfants();
        if (enfants.isEmpty() || enfants.size() > 4) throw erreur(HttpStatus.BAD_REQUEST, "Indiquez de un à quatre enfants.");
        for (FicheNouveauNe e : enfants) requis(e.sexe(), "Indiquez le sexe de chaque enfant.");
        Instant survenu = fiche.survenuLe() == null ? Instant.now() : fiche.survenuLe();
        int age = ageAccouchement(grossesse, survenu);
        Mode mode = requis(fiche.mode(), "Indiquez le mode d’accouchement.");
        Accouchement accouchement = new Accouchement(grossesse, survenu, age, mode, fiche.etatMere() == null ? EtatMere.BON : fiche.etatMere(), auteur.getId());
        appliquer(accouchement, grossesse, fiche);
        accouchements.save(accouchement);
        LocalDate jour = LocalDate.ofInstant(survenu, ZONE);
        int rang = 0;
        for (FicheNouveauNe e : enfants) {
            NouveauNe enfant = new NouveauNe(accouchement, ++rang, e.sexe(), e.issue() == null ? Issue.VIVANT : e.issue());
            appliquer(enfant, e, grossesse, jour, auteur);
            nouveauNes.save(enfant);
        }
        grossesse.accoucher(jour);
        accouchements.flush();
        caisse.facturer(grossesse.getPatient(), acteAccouchement(mode), "accouchement-" + accouchement.getId(), "le " + jour, auteur.getId());
        return vue(grossesse);
    }

    /** Modifie l'accouchement (date, mode, travail, délivrance, complications) ; les enfants se modifient un par un. */
    @Transactional
    public Dossier modifierAccouchement(Long accouchementId, FicheAccouchement fiche) {
        Accouchement accouchement = accouchements.findById(accouchementId).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Accouchement introuvable."));
        Grossesse grossesse = grossesses.verrouiller(accouchement.getGrossesse().getId()).orElseThrow(MaterniteService::introuvable);
        Instant survenu = fiche.survenuLe() == null ? accouchement.getSurvenuLe() : fiche.survenuLe();
        int age = ageAccouchement(grossesse, survenu);
        Mode mode = requis(fiche.mode(), "Indiquez le mode d’accouchement.");
        accouchement.dater(survenu, age, mode, fiche.etatMere() == null ? accouchement.getEtatMere() : fiche.etatMere());
        appliquer(accouchement, grossesse, fiche);
        LocalDate jour = LocalDate.ofInstant(survenu, ZONE);
        for (ConsultationPostnatale c : postnatales.findByGrossesse_IdOrderByFaiteLeAscIdAsc(grossesse.getId())) {
            if (c.getFaiteLe().isBefore(jour)) throw erreur(HttpStatus.BAD_REQUEST, "Une CPoN du " + c.getFaiteLe() + " précéderait l’accouchement.");
            c.dater(c.getFaiteLe(), (int) ChronoUnit.DAYS.between(jour, c.getFaiteLe()));
        }
        for (SurveillancePostPartum s : surveillances.findByGrossesse_IdOrderByFaiteLeAscIdAsc(grossesse.getId())) {
            int minutes = (int) ChronoUnit.MINUTES.between(survenu, s.getFaiteLe());
            if (minutes < 0 || minutes > SurveillancePostPartum.DUREE_MINUTES) {
                throw erreur(HttpStatus.BAD_REQUEST, "Une surveillance des suites de couches sortirait des 6 heures après l’accouchement.");
            }
            s.renseigner(s.getFaiteLe(), minutes, s.getTensionSystolique(), s.getTensionDiastolique(), s.getPouls(), s.getTemperature(),
                    s.getGlobe(), s.getSaignement(), s.getMiction(), s.getTeteeEnfant(), s.getEtatEnfant(), s.getObservations());
        }
        if (grossesse.getStatut() == Statut.ACCOUCHEE) grossesse.dater(jour);
        accouchements.flush();
        // Mode changé (voie basse → césarienne…) : le tarif suit tant que rien n'est payé.
        caisse.facturer(grossesse.getPatient(), acteAccouchement(mode), "accouchement-" + accouchement.getId(), "le " + jour, null);
        return vue(grossesse);
    }

    @Transactional
    public Dossier modifierEnfant(Long enfantId, FicheNouveauNe fiche, Utilisateur auteur) {
        NouveauNe enfant = nouveauNes.findById(enfantId).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Nouveau-né introuvable."));
        Grossesse grossesse = grossesses.verrouiller(enfant.getAccouchement().getGrossesse().getId()).orElseThrow(MaterniteService::introuvable);
        enfant.etat(requis(fiche.sexe(), "Indiquez le sexe de l’enfant."), fiche.issue() == null ? enfant.getIssue() : fiche.issue());
        appliquer(enfant, fiche, grossesse, LocalDate.ofInstant(enfant.getAccouchement().getSurvenuLe(), ZONE), auteur);
        nouveauNes.flush();
        return vue(grossesse);
    }

    private static int ageAccouchement(Grossesse grossesse, Instant survenu) {
        if (survenu.isAfter(Instant.now().plus(Duration.ofMinutes(5)))) throw erreur(HttpStatus.BAD_REQUEST, "L’heure de l’accouchement est dans le futur.");
        int age = grossesse.ageGestationnel(LocalDate.ofInstant(survenu, ZONE));
        if (age < 22 * SEMAINE) throw erreur(HttpStatus.BAD_REQUEST, "Avant 22 semaines d’aménorrhée, enregistrez une interruption de grossesse.");
        if (age > 45 * SEMAINE) throw erreur(HttpStatus.BAD_REQUEST, "Vérifiez la date : la grossesse dépasserait 45 semaines.");
        return age;
    }

    private void appliquer(Accouchement a, Grossesse grossesse, FicheAccouchement fiche) {
        Mode mode = a.getMode();
        boolean cesarienne = mode == Mode.CESARIENNE;
        Sejour sejour = null;
        if (fiche.sejourId() != null) {
            sejour = sejours.findById(fiche.sejourId()).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Séjour introuvable."));
            if (!sejour.getPatient().getId().equals(grossesse.getPatient().getId())) {
                throw erreur(HttpStatus.BAD_REQUEST, "Ce séjour n’est pas celui de la patiente.");
            }
        }
        Instant survenu = a.getSurvenuLe();
        if (fiche.debutTravail() != null && (fiche.debutTravail().isAfter(survenu) || fiche.debutTravail().isBefore(survenu.minus(Duration.ofDays(4))))) {
            throw erreur(HttpStatus.BAD_REQUEST, "Le début du travail doit précéder l’accouchement, dans les 4 jours.");
        }
        if (fiche.ruptureMembranes() != null && (fiche.ruptureMembranes().isAfter(survenu) || fiche.ruptureMembranes().isBefore(survenu.minus(Duration.ofDays(30))))) {
            throw erreur(HttpStatus.BAD_REQUEST, "La rupture des membranes doit précéder l’accouchement.");
        }
        Integer duree = entier(fiche.dureeTravail(), 0, 4320, "La durée du travail va de 0 à 4 320 minutes (72 h).");
        if (duree == null && fiche.debutTravail() != null) duree = (int) Duration.between(fiche.debutTravail(), survenu).toMinutes();
        a.deroulement(fiche.presentation(), duree, cesarienne ? Delivrance.CESARIENNE : fiche.delivrance(),
                entier(fiche.perteSanguine(), 0, 6000, "La perte sanguine va de 0 à 6 000 mL."), cesarienne ? null : fiche.perinee(),
                optionnel(fiche.complications(), 1000), optionnel(fiche.accoucheur(), 120), sejour);
        a.travail(fiche.debutTravail(), fiche.ruptureMembranes(), fiche.liquide(),
                entier(fiche.dilatationAdmission(), 0, 10, "La dilatation à l’admission va de 0 à 10 cm."), fiche.partogramme(),
                cesarienne ? null : entier(fiche.dureeExpulsion(), 0, 600, "La durée de l’expulsion va de 0 à 600 minutes."), fiche.qualification());
        Integer degre = cesarienne ? null : entier(fiche.dechirureDegre(), 1, 4, "Le degré de déchirure va de 1 à 4.");
        if (degre != null && fiche.perinee() != Perinee.DECHIRURE_SIMPLE && fiche.perinee() != Perinee.DECHIRURE_COMPLETE) degre = null;
        a.troisiemePeriode(fiche.uterotonique(), cesarienne ? null : fiche.tractionCordon(), fiche.massageUterin(), fiche.clampageTardif(),
                fiche.placentaComplet(), cesarienne ? null : fiche.revisionUterine(), degre, cesarienne ? null : fiche.suture());
        Set<Complication> complications = EnumSet.noneOf(Complication.class);
        if (fiche.complicationsCochees() != null) fiche.complicationsCochees().stream().filter(Objects::nonNull).forEach(complications::add);
        if (a.hemorragie()) complications.add(Complication.HPP);
        a.traitements(cesarienne || mode == Mode.FORCEPS || mode == Mode.VENTOUSE ? optionnel(fiche.indicationCesarienne(), 300) : null,
                fiche.anesthesie(), complications, fiche.sulfateMagnesium(), fiche.antibiotiques(), fiche.transfusion());
    }

    private void appliquer(NouveauNe enfant, FicheNouveauNe e, Grossesse grossesse, LocalDate jour, Utilisateur auteur) {
        boolean vivant = enfant.vivant();
        enfant.mesures(entier(e.poids(), 300, 7000, "Le poids de naissance va de 300 à 7 000 g."),
                decimal(e.taille(), 20, 65, "La taille de naissance va de 20 à 65 cm."),
                decimal(e.perimetreCranien(), 18, 45, "Le périmètre crânien va de 18 à 45 cm."),
                vivant ? entier(e.apgar1(), 0, 10, "L’Apgar se cote de 0 à 10.") : null,
                vivant ? entier(e.apgar5(), 0, 10, "L’Apgar se cote de 0 à 10.") : null,
                vivant ? entier(e.apgar10(), 0, 10, "L’Apgar se cote de 0 à 10.") : null);
        enfant.soins(vivant && Boolean.TRUE.equals(e.reanimation()), vivant && Boolean.TRUE.equals(e.allaitementPrecoce()),
                vivant && Boolean.TRUE.equals(e.vitamineK()), vivant && Boolean.TRUE.equals(e.vaccinsNaissance()), optionnel(e.observations(), 500));
        enfant.soinsEssentiels(vivant ? decimal(e.temperature(), 30, 42, "La température du nouveau-né va de 30 à 42 °C.") : null,
                vivant ? e.sechage() : null, vivant ? e.peauAPeau() : null, vivant ? e.soinsCordon() : null, vivant ? e.soinsYeux() : null,
                vivant ? e.bcg() : null, vivant ? e.polio0() : null, vivant ? e.hepatiteB0() : null, vivant ? e.prophylaxieArv() : null,
                vivant ? e.refere() : null, optionnel(e.malformation(), 300));
        if (vivant && Boolean.TRUE.equals(e.creerDossier()) && enfant.getPatient() == null) {
            enfant.rattacher(creerDossierEnfant(grossesse.getPatient(), e, jour, auteur));
        }
    }

    /** Ouvre le dossier patient du nouveau-né dans la structure, sans compte de connexion utilisable. */
    private Patient creerDossierEnfant(Patient mere, FicheNouveauNe fiche, LocalDate naissance, Utilisateur auteur) {
        Patient enfant = new Patient();
        enfant.setNom(mere.getNom());
        String prenom = optionnel(fiche.prenom(), 100);
        enfant.setPrenom(prenom != null ? prenom : "Bébé de " + Objects.requireNonNullElse(mere.getPrenom(), "la patiente"));
        enfant.setSexe(switch (fiche.sexe()) {
            case M -> "Homme";
            case F -> "Femme";
            case INDETERMINE -> "AUCUN";
        });
        enfant.setPhone(mere.getPhone());
        enfant.setAdresse(mere.getAdresse());
        enfant.setDateNaissance(naissance);
        enfant.setDateNaissanceEstimee(false);
        enfant.setAge(0);
        enfant.setContactUrgenceNom(nom(mere));
        enfant.setContactUrgenceTelephone(mere.getPhone());
        enfant.setContactUrgenceLien("Mère");
        String identifiant = "nouveau-ne-" + UUID.randomUUID() + "@keneyaso.invalid";
        enfant.setEmail(identifiant);
        enfant.setUsername(identifiant);
        byte[] secret = new byte[32];
        HASARD.nextBytes(secret);
        enfant.setPassword(encodeur.encode(Base64.getEncoder().encodeToString(secret)));
        enfant.setStatus(StatusCompte.ACTIVE);
        enfant.setRoleType(roles.findByNom("PATIENT").orElseGet(() -> roles.save(new RoleType("PATIENT"))));
        enfant.setCreateur(auteur);
        dossiers.attribuerNumero(enfant);
        return patients.save(enfant);
    }

    // ---------------------------------------------------------------- Salle de naissance : admission et partographe GGTA

    /** Crée ou modifie l'admission en salle de naissance (une par grossesse). */
    @Transactional
    public Dossier admettre(Long id, FicheAdmission fiche, Utilisateur auteur) {
        Grossesse grossesse = grossesses.verrouiller(id).orElseThrow(MaterniteService::introuvable);
        AdmissionTravail admission = admissions.findByGrossesse_Id(id).orElse(null);
        if (admission == null) {
            if (!grossesse.enCours()) throw erreur(HttpStatus.CONFLICT, "Cette grossesse est close.");
            admission = new AdmissionTravail(grossesse, auteur.getId(), nom(auteur));
        }
        Instant maintenant = Instant.now().plus(Duration.ofMinutes(5));
        Instant admise = fiche.admiseLe() == null ? Instant.now() : fiche.admiseLe();
        if (admise.isAfter(maintenant)) throw erreur(HttpStatus.BAD_REQUEST, "L’heure d’entrée est dans le futur.");
        int age = grossesse.ageGestationnel(LocalDate.ofInstant(admise, ZONE));
        if (age < 22 * SEMAINE) throw erreur(HttpStatus.BAD_REQUEST, "Avant 22 semaines d’aménorrhée, il ne s’agit pas d’un accouchement.");
        for (Instant t : Arrays.asList(fiche.debutTravail(), fiche.ruptureMembranes(), fiche.phaseActiveLe())) {
            if (t != null && t.isAfter(maintenant)) throw erreur(HttpStatus.BAD_REQUEST, "Une heure saisie est dans le futur.");
            if (t != null && t.isBefore(admise.minus(Duration.ofDays(30)))) throw erreur(HttpStatus.BAD_REQUEST, "Vérifiez les dates du travail.");
        }
        if (fiche.phaseActiveLe() != null && fiche.debutTravail() != null && fiche.phaseActiveLe().isBefore(fiche.debutTravail())) {
            throw erreur(HttpStatus.BAD_REQUEST, "La phase active ne peut précéder le début du travail.");
        }
        Integer systolique = entier(fiche.tensionSystolique(), 50, 260, "La tension systolique va de 50 à 260 mmHg.");
        Integer diastolique = entier(fiche.tensionDiastolique(), 30, 180, "La tension diastolique va de 30 à 180 mmHg.");
        verifierTension(systolique, diastolique);
        admission.entree(admise, optionnel(fiche.motif(), 300), fiche.debutTravail(), fiche.travailInduit(), fiche.ruptureMembranes(),
                fiche.phaseActiveLe(), fiche.hemorragie(), grossesse.getParite() == 0 ? null : fiche.dernierEnfantMortNe());
        admission.premierExamen(fiche.presentation(), systolique, diastolique, entier(fiche.pouls(), 30, 220, "Le pouls va de 30 à 220 par minute."),
                decimal(fiche.temperature(), 34, 43, "La température va de 34 à 43 °C."),
                decimal(fiche.hauteurUterine(), 10, 60, "La hauteur utérine va de 10 à 60 cm."),
                entier(fiche.bruitsCoeur(), 40, 240, "Les BCF vont de 40 à 240 par minute."),
                entier(fiche.contractions(), 0, 10, "Les contractions vont de 0 à 10 en 10 minutes."), fiche.liquide(),
                entier(fiche.dilatation(), 0, 10, "La dilatation va de 0 à 10 cm."), optionnel(fiche.observations(), 500));
        admissions.saveAndFlush(admission);
        return vue(grossesse);
    }

    @Transactional
    public Dossier suivreTravail(Long id, FicheSuiviTravail fiche, Utilisateur auteur) {
        Grossesse grossesse = grossesses.verrouiller(id).orElseThrow(MaterniteService::introuvable);
        SuiviTravail s = new SuiviTravail(grossesse, auteur.getId(), nom(auteur));
        appliquer(s, grossesse, fiche);
        partographe.saveAndFlush(s);
        return vue(grossesse);
    }

    @Transactional
    public Dossier modifierSuiviTravail(Long suiviId, FicheSuiviTravail fiche) {
        SuiviTravail s = partographe.findById(suiviId).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Contrôle introuvable."));
        Grossesse grossesse = grossesses.verrouiller(s.getGrossesse().getId()).orElseThrow(MaterniteService::introuvable);
        appliquer(s, grossesse, fiche);
        partographe.flush();
        return vue(grossesse);
    }

    @Transactional
    public Dossier supprimerSuiviTravail(Long suiviId) {
        SuiviTravail s = partographe.findById(suiviId).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Contrôle introuvable."));
        Grossesse grossesse = s.getGrossesse();
        partographe.delete(s);
        partographe.flush();
        return vue(grossesse);
    }

    private void appliquer(SuiviTravail s, Grossesse grossesse, FicheSuiviTravail fiche) {
        AdmissionTravail admission = admissions.findByGrossesse_Id(grossesse.getId())
                .orElseThrow(() -> erreur(HttpStatus.CONFLICT, "Enregistrez d’abord l’admission en salle de naissance."));
        Instant quand = fiche.faiteLe() == null ? Instant.now() : fiche.faiteLe();
        if (quand.isAfter(Instant.now().plus(Duration.ofMinutes(5)))) throw erreur(HttpStatus.BAD_REQUEST, "L’heure du contrôle est dans le futur.");
        if (quand.isBefore(admission.getAdmiseLe().minus(Duration.ofMinutes(5)))) throw erreur(HttpStatus.BAD_REQUEST, "Le contrôle précède l’admission.");
        accouchements.findByGrossesse_Id(grossesse.getId()).ifPresent(a -> {
            if (quand.isAfter(a.getSurvenuLe())) throw erreur(HttpStatus.BAD_REQUEST, "Après la naissance, utilisez les suites de couches.");
        });
        Integer systolique = entier(fiche.tensionSystolique(), 50, 260, "La tension systolique va de 50 à 260 mmHg.");
        Integer diastolique = entier(fiche.tensionDiastolique(), 30, 180, "La tension diastolique va de 30 à 180 mmHg.");
        verifierTension(systolique, diastolique);
        s.soutien(quand, Boolean.TRUE.equals(fiche.deuxiemeStade()), fiche.accompagnant(), fiche.antiDouleur(), fiche.liquidesOraux(), fiche.posture());
        s.bebe(entier(fiche.rcfBase(), 40, 240, "Le RCF va de 40 à 240 par minute."), fiche.ralentissement(), fiche.liquide(), fiche.position(),
                entier(fiche.bosse(), 0, 3, "La bosse se cote de 0 à +++."), entier(fiche.modelage(), 0, 3, "Le modelage se cote de 0 à +++."));
        s.femme(entier(fiche.pouls(), 30, 220, "Le pouls va de 30 à 220 par minute."), systolique, diastolique,
                decimal(fiche.temperature(), 34, 43, "La température va de 34 à 43 °C."),
                entier(fiche.proteinurie(), 0, 3, "La protéinurie se cote de 0 à +++."), entier(fiche.acetonurie(), 0, 3, "L’acétonurie se cote de 0 à +++."));
        s.progression(entier(fiche.contractions(), 0, 10, "Les contractions vont de 0 à 10 en 10 minutes."),
                entier(fiche.dureeContractions(), 0, 180, "La durée des contractions va de 0 à 180 secondes."),
                entier(fiche.dilatation(), 0, 10, "La dilatation va de 0 à 10 cm."), entier(fiche.descente(), 0, 5, "La descente se note de 0 à 5 cinquièmes."));
        s.traitements(optionnel(fiche.ocytocine(), 60), optionnel(fiche.medicaments(), 300), optionnel(fiche.liquidesIv(), 300),
                optionnel(fiche.evaluation(), 600), optionnel(fiche.planSoins(), 600));
    }

    // ---------------------------------------------------------------- Suites de couches (6 heures)

    @Transactional
    public Dossier surveiller(Long id, FicheSurveillance fiche, Utilisateur auteur) {
        Grossesse grossesse = grossesses.verrouiller(id).orElseThrow(MaterniteService::introuvable);
        SurveillancePostPartum s = new SurveillancePostPartum(grossesse, auteur.getId(), nom(auteur));
        appliquer(s, grossesse, fiche);
        surveillances.saveAndFlush(s);
        return vue(grossesse);
    }

    @Transactional
    public Dossier modifierSurveillance(Long surveillanceId, FicheSurveillance fiche) {
        SurveillancePostPartum s = surveillances.findById(surveillanceId).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Surveillance introuvable."));
        Grossesse grossesse = grossesses.verrouiller(s.getGrossesse().getId()).orElseThrow(MaterniteService::introuvable);
        appliquer(s, grossesse, fiche);
        surveillances.flush();
        return vue(grossesse);
    }

    @Transactional
    public Dossier supprimerSurveillance(Long surveillanceId) {
        SurveillancePostPartum s = surveillances.findById(surveillanceId).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Surveillance introuvable."));
        Grossesse grossesse = s.getGrossesse();
        surveillances.delete(s);
        surveillances.flush();
        return vue(grossesse);
    }

    private void appliquer(SurveillancePostPartum s, Grossesse grossesse, FicheSurveillance fiche) {
        Accouchement a = accouchements.findByGrossesse_Id(grossesse.getId())
                .orElseThrow(() -> erreur(HttpStatus.CONFLICT, "Enregistrez d’abord l’accouchement."));
        Instant quand = fiche.faiteLe() == null ? Instant.now() : fiche.faiteLe();
        if (quand.isAfter(Instant.now().plus(Duration.ofMinutes(5)))) throw erreur(HttpStatus.BAD_REQUEST, "L’heure de la surveillance est dans le futur.");
        long minutes = ChronoUnit.MINUTES.between(a.getSurvenuLe(), quand);
        if (minutes < 0 || minutes > SurveillancePostPartum.DUREE_MINUTES) {
            throw erreur(HttpStatus.BAD_REQUEST, "Les suites de couches couvrent les 6 heures qui suivent l’accouchement : "
                    + "au-delà, enregistrez une consultation postnatale (CPoN).");
        }
        Integer systolique = entier(fiche.tensionSystolique(), 50, 260, "La tension systolique va de 50 à 260 mmHg.");
        Integer diastolique = entier(fiche.tensionDiastolique(), 30, 180, "La tension diastolique va de 30 à 180 mmHg.");
        verifierTension(systolique, diastolique);
        s.renseigner(quand, (int) minutes, systolique, diastolique, entier(fiche.pouls(), 30, 200, "Le pouls va de 30 à 200 par minute."),
                decimal(fiche.temperature(), 34, 43, "La température va de 34 à 43 °C."), fiche.globe(), fiche.saignement(), fiche.miction(),
                fiche.teteeEnfant(), optionnel(fiche.etatEnfant(), 300), optionnel(fiche.observations(), 500));
    }

    private static ActeTarife acteAccouchement(Mode mode) {
        return switch (mode) {
            case CESARIENNE -> ActeTarife.CESARIENNE;
            case VENTOUSE, FORCEPS -> ActeTarife.ACCOUCHEMENT_INSTRUMENTAL;
            default -> ActeTarife.ACCOUCHEMENT;
        };
    }

    // ---------------------------------------------------------------- Consultations postnatales (CPoN)

    @Transactional
    public Dossier consultationPostnatale(Long id, FicheCpon fiche, Utilisateur auteur) {
        Grossesse grossesse = grossesses.verrouiller(id).orElseThrow(MaterniteService::introuvable);
        if (grossesse.getStatut() != Statut.ACCOUCHEE) throw erreur(HttpStatus.CONFLICT, "Enregistrez d’abord l’accouchement.");
        LocalDate jour = fiche.faiteLe() == null ? LocalDate.now(ZONE) : fiche.faiteLe();
        ConsultationPostnatale cpon = new ConsultationPostnatale(grossesse, jour, joursApres(grossesse, jour), auteur.getId(), nom(auteur));
        appliquer(cpon, fiche, jour);
        postnatales.saveAndFlush(cpon);
        caisse.facturer(grossesse.getPatient(), ActeTarife.CPON, "cpon-" + cpon.getId(), "le " + jour, auteur.getId());
        return vue(grossesse);
    }

    @Transactional
    public Dossier modifierCpon(Long cponId, FicheCpon fiche) {
        ConsultationPostnatale cpon = postnatales.findById(cponId).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Consultation introuvable."));
        Grossesse grossesse = grossesses.verrouiller(cpon.getGrossesse().getId()).orElseThrow(MaterniteService::introuvable);
        LocalDate jour = fiche.faiteLe() == null ? cpon.getFaiteLe() : fiche.faiteLe();
        cpon.dater(jour, joursApres(grossesse, jour));
        appliquer(cpon, fiche, jour);
        postnatales.flush();
        return vue(grossesse);
    }

    private static int joursApres(Grossesse grossesse, LocalDate jour) {
        if (jour.isAfter(LocalDate.now(ZONE)) || jour.isBefore(grossesse.getFinLe())) {
            throw erreur(HttpStatus.BAD_REQUEST, "La consultation doit être datée entre l’accouchement et aujourd’hui.");
        }
        long jours = ChronoUnit.DAYS.between(grossesse.getFinLe(), jour);
        if (jours > 365) throw erreur(HttpStatus.BAD_REQUEST, "Les consultations postnatales se suivent dans l’année qui suit l’accouchement.");
        return (int) jours;
    }

    private static void appliquer(ConsultationPostnatale cpon, FicheCpon fiche, LocalDate jour) {
        Integer systolique = entier(fiche.tensionSystolique(), 60, 260, "La tension systolique va de 60 à 260 mmHg.");
        Integer diastolique = entier(fiche.tensionDiastolique(), 30, 180, "La tension diastolique va de 30 à 180 mmHg.");
        verifierTension(systolique, diastolique);
        LocalDate rendezVous = fiche.prochainRendezVous();
        if (rendezVous != null && (!rendezVous.isAfter(jour) || rendezVous.isAfter(jour.plusDays(180)))) {
            throw erreur(HttpStatus.BAD_REQUEST, "Le prochain rendez-vous doit suivre la consultation, dans les six mois.");
        }
        cpon.examen(systolique, diastolique, decimal(fiche.temperature(), 34, 43, "La température va de 34 à 43 °C."),
                fiche.involutionNormale(), fiche.lochies(), fiche.allaitement(), optionnel(fiche.planification(), 120),
                optionnel(fiche.etatEnfant(), 500), optionnel(fiche.observations(), 1000));
        cpon.complements(entier(fiche.pouls(), 40, 180, "Le pouls va de 40 à 180 par minute."),
                decimal(fiche.hemoglobine(), 2, 20, "L’hémoglobine va de 2 à 20 g/dL."), fiche.seins(), fiche.cicatrice(), fiche.signesDepression(),
                fiche.ferDonne(), fiche.vitamineA(), fiche.methodePf(), entier(fiche.poidsEnfant(), 500, 15000, "Le poids de l’enfant va de 500 à 15 000 g."),
                decimal(fiche.temperatureEnfant(), 30, 43, "La température de l’enfant va de 30 à 43 °C."), fiche.cordon(), fiche.ictere(),
                fiche.vaccinsEnfantAJour(), rendezVous);
    }

    // ---------------------------------------------------------------- Planification familiale

    public List<VuePf> planificationDe(Long patientId) {
        patiente(patientId);
        return pfs.findByPatient_IdOrderByFaiteLeAscIdAsc(patientId).stream().map(MaterniteService::vuePf).toList();
    }

    @Transactional
    public List<VuePf> consultationPf(Long patientId, FichePf fiche, Utilisateur auteur) {
        Patient patient = patiente(patientId);
        ConsultationPf pf = new ConsultationPf(patient, auteur.getId(), nom(auteur));
        appliquer(pf, patient, fiche);
        pfs.saveAndFlush(pf);
        caisse.facturer(patient, ActeTarife.PF, "pf-" + pf.getId(), pf.getType() == null ? null : pf.getType().libelle, auteur.getId());
        return planificationDe(patientId);
    }

    @Transactional
    public List<VuePf> modifierPf(Long pfId, FichePf fiche) {
        ConsultationPf pf = pfs.findById(pfId).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Consultation PF introuvable."));
        if (pf.annulee()) throw erreur(HttpStatus.CONFLICT, "Cette consultation est annulée.");
        appliquer(pf, pf.getPatient(), fiche);
        pfs.flush();
        return planificationDe(pf.getPatient().getId());
    }

    @Transactional
    public List<VuePf> annulerPf(Long pfId, String motif) {
        ConsultationPf pf = pfs.findById(pfId).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Consultation PF introuvable."));
        if (!pf.annulee()) pf.annuler(texte(motif, 300, "Indiquez le motif de l’annulation."));
        caisse.annuler("pf-" + pf.getId(), "Consultation PF annulée.");
        pfs.flush();
        return planificationDe(pf.getPatient().getId());
    }

    private void appliquer(ConsultationPf pf, Patient patient, FichePf fiche) {
        LocalDate aujourdHui = LocalDate.now(ZONE);
        LocalDate jour = fiche.faiteLe() == null ? aujourdHui : fiche.faiteLe();
        if (jour.isAfter(aujourdHui) || jour.isBefore(aujourdHui.minusYears(5))) throw erreur(HttpStatus.BAD_REQUEST, "Vérifiez la date de la consultation.");
        ConsultationPf.Type type = requis(fiche.type(), "Indiquez le type de consultation.");
        ConsultationPf.Methode methode = fiche.methode() == null ? ConsultationPf.Methode.AUCUNE : fiche.methode();
        if (methode == ConsultationPf.Methode.AUCUNE && type != ConsultationPf.Type.CONSEIL && type != ConsultationPf.Type.ARRET) {
            throw erreur(HttpStatus.BAD_REQUEST, "Choisissez la méthode contraceptive.");
        }
        Grossesse grossesse = null;
        if (fiche.grossesseId() != null) {
            grossesse = grossesses.findById(fiche.grossesseId()).orElseThrow(MaterniteService::introuvable);
            if (!grossesse.getPatient().getId().equals(patient.getId())) throw erreur(HttpStatus.BAD_REQUEST, "Cette grossesse n’est pas celle de la patiente.");
        }
        Integer quantite = entier(fiche.quantite(), 0, 24, "La quantité remise va de 0 à 24.");
        Integer systolique = entier(fiche.tensionSystolique(), 60, 260, "La tension systolique va de 60 à 260 mmHg.");
        Integer diastolique = entier(fiche.tensionDiastolique(), 30, 180, "La tension diastolique va de 30 à 180 mmHg.");
        verifierTension(systolique, diastolique);
        LocalDate rendezVous = fiche.prochainRendezVous();
        if (rendezVous == null && methode.jours > 0 && type != ConsultationPf.Type.ARRET && type != ConsultationPf.Type.CONSEIL) {
            rendezVous = jour.plusDays((long) methode.jours * (methode.parUnite ? Math.max(1, quantite == null ? 1 : quantite) : 1));
        }
        if (rendezVous != null && !rendezVous.isAfter(jour)) throw erreur(HttpStatus.BAD_REQUEST, "Le prochain rendez-vous doit suivre la consultation.");
        LocalDate retrait = fiche.retraitPrevu();
        if (retrait == null && methode.annees > 0 && type != ConsultationPf.Type.ARRET) {
            retrait = pfs.findByPatient_IdOrderByFaiteLeAscIdAsc(patient.getId()).stream()
                    .filter(c -> !c.annulee() && c.getMethode() == methode && c.getRetraitPrevu() != null && c != pf)
                    .map(ConsultationPf::getRetraitPrevu).reduce((x, y) -> y)
                    .orElse(type == ConsultationPf.Type.PREMIERE || type == ConsultationPf.Type.CHANGEMENT ? jour.plusYears(methode.annees) : null);
        }
        pf.renseigner(grossesse, jour, type, methode, quantite, decimal(fiche.poids(), 30, 200, "Le poids va de 30 à 200 kg."), systolique,
                diastolique, rendezVous, retrait, optionnel(fiche.effetsSecondaires(), 300), optionnel(fiche.observations(), 1000));
    }

    // ---------------------------------------------------------------- Vues

    private Dossier vue(Grossesse g) {
        LocalDate aujourdHui = LocalDate.now(ZONE);
        List<ConsultationPrenatale> toutes = prenatales.findByGrossesse_IdOrderByFaiteLeAscIdAsc(g.getId());
        List<ConsultationPrenatale> actives = actives(toutes);
        List<ExamenPrenatal> bilans = examens.findByGrossesse_IdOrderByFaitLeAscIdAsc(g.getId());
        SuiviPtme ptme = ptmes.findByGrossesse_Id(g.getId()).orElse(null);
        Accouchement accouchement = accouchements.findByGrossesse_Id(g.getId()).orElse(null);
        List<NouveauNe> enfants = accouchement == null ? List.of() : nouveauNes.findByAccouchement_IdOrderByRangAsc(accouchement.getId());
        List<SurveillancePostPartum> suivis = surveillances.findByGrossesse_IdOrderByFaiteLeAscIdAsc(g.getId());
        List<ConsultationPostnatale> suites = postnatales.findByGrossesse_IdOrderByFaiteLeAscIdAsc(g.getId());
        int age = g.ageGestationnel(g.getFinLe() == null ? aujourdHui : g.getFinLe());
        List<Alerte> alertes = g.enCours() ? AlertesMaternite.grossesse(g, g.getPatient(), actives, bilans, ptme, age, aujourdHui)
                : AlertesMaternite.issue(g, accouchement, enfants, suivis, suites, ptme, aujourdHui);
        AdmissionTravail admission = admissions.findByGrossesse_Id(g.getId()).orElse(null);
        List<SuiviTravail> travail = partographe.findByGrossesse_IdOrderByFaiteLeAscIdAsc(g.getId());
        VueAdmission vueAdmission = null;
        if (admission != null) {
            int ageAdmission = g.ageGestationnel(LocalDate.ofInstant(admission.getAdmiseLe(), ZONE));
            List<Controle> controles = AlertesTravail.admission(admission, g, actives.size(), ageAdmission);
            boolean enTravail = g.enCours() && accouchement == null;
            vueAdmission = vueAdmission(admission, ageAdmission, controles, enTravail ? AlertesTravail.prochainControle(admission, travail) : null);
            if (enTravail) {
                List<Alerte> fusion = new ArrayList<>(AlertesTravail.enCours(g, admission, controles, travail,
                        ptme != null && ptme.getStatut().positive(), Instant.now()));
                fusion.addAll(alertes);
                alertes = AlertesMaternite.trier(fusion);
            }
        }
        List<Resume> autres = grossesses.dePatiente(g.getPatient().getId()).stream().filter(x -> !x.getId().equals(g.getId()))
                .map(x -> new Resume(x.getId(), x.getPatient().getId(), null, null, null, null, x.getStatut(), x.getTermePrevu(),
                        x.ageGestationnel(x.getFinLe() == null ? aujourdHui : x.getFinLe()), x.getGestite(), x.getParite(), 0, null, null,
                        List.of(), List.of(), x.getFinLe(), null, 0)).toList();
        Patient p = g.getPatient();
        VueAccouchement vueAccouchement = accouchement == null ? null : vueAccouchement(accouchement, enfants);
        int tpi = actives.stream().map(ConsultationPrenatale::getDosePaludisme).filter(Objects::nonNull).max(Integer::compare).orElse(0);
        int vat = Math.max(g.vat(), actives.stream().map(ConsultationPrenatale::getDoseTetanos).filter(Objects::nonNull).max(Integer::compare).orElse(0));
        Set<ExamenPrenatal.Code> faits = bilans.stream().map(ExamenPrenatal::getCode).collect(Collectors.toCollection(() -> EnumSet.noneOf(ExamenPrenatal.Code.class)));
        Calendrier calendrier = new Calendrier(actives.size(), AlertesMaternite.cpnAttendues(age), g.enCours() ? AlertesMaternite.prochainContact(age) : null,
                tpi, vat, g.vat(), Arrays.stream(ExamenPrenatal.Code.values()).filter(c -> c.essentiel && !faits.contains(c)).map(Enum::name).toList());
        String contact = p.getContactUrgenceNom() == null ? null : p.getContactUrgenceNom()
                + (p.getContactUrgenceLien() == null ? "" : " (" + p.getContactUrgenceLien() + ")")
                + (p.getContactUrgenceTelephone() == null ? "" : " · " + p.getContactUrgenceTelephone());
        int[] numeroCpon = {0};
        return new Dossier(g.getId(), p.getId(), nom(p), p.getNumeroDossier(), p.getAgeActuel(), p.getDateNaissance(), p.getPhone(), p.getAdresse(),
                contact, p.getGroupeSanguin(), g.getStatut(), g.getDdr(), g.getTermePrevu(), g.debut(), age, g.getGestite(), g.getParite(),
                g.getEnfantsVivants(), g.getAvortements(), g.getCesariennes(), g.risques().stream().map(Enum::name).toList(),
                g.coches().stream().map(Enum::name).toList(), g.getAntecedents(), g.getDernierAccouchement(), g.intervalleMois(),
                g.getVatAnterieures(), g.getTailleMere(), g.getFinLe(), g.getMotifInterruption(), alertes, calendrier,
                toutes.stream().map(MaterniteService::vueCpn).toList(), bilans.stream().map(MaterniteService::vueExamen).toList(),
                ptme == null ? null : vuePtme(ptme), vueAccouchement, suivis.stream().map(MaterniteService::vueSurveillance).toList(),
                suites.stream().map(c -> vueCpon(c, ++numeroCpon[0])).toList(),
                pfs.findByPatient_IdOrderByFaiteLeAscIdAsc(p.getId()).stream().map(MaterniteService::vuePf).toList(), autres, g.getOuverteLe(),
                vueAdmission, travail.stream().map(s -> vueSuivi(s, travail, g.getParite())).toList());
    }

    private Resume resume(Grossesse g, List<ConsultationPrenatale> cpn, List<ExamenPrenatal> bilans, SuiviPtme ptme, Accouchement accouchement,
                          List<NouveauNe> enfants, LocalDate aujourdHui) {
        Patient p = g.getPatient();
        int age = g.ageGestationnel(g.getFinLe() == null ? aujourdHui : g.getFinLe());
        ConsultationPrenatale derniere = cpn.isEmpty() ? null : cpn.get(cpn.size() - 1);
        List<Alerte> alertes = g.enCours() ? AlertesMaternite.grossesse(g, p, cpn, bilans, ptme, age, aujourdHui)
                : AlertesMaternite.issue(g, accouchement, enfants, null, null, ptme, aujourdHui);
        return new Resume(g.getId(), p.getId(), nom(p), p.getNumeroDossier(), p.getAgeActuel(), p.getPhone(), g.getStatut(), g.getTermePrevu(),
                age, g.getGestite(), g.getParite(), cpn.size(), derniere == null ? null : derniere.getFaiteLe(),
                derniere == null ? null : derniere.getProchainRendezVous(), g.risques().stream().map(Enum::name).toList(), alertes, g.getFinLe(),
                accouchement == null ? null : accouchement.getMode(), (int) enfants.stream().filter(NouveauNe::vivant).count());
    }

    private static VueCpn vueCpn(ConsultationPrenatale c) {
        return new VueCpn(c.getId(), c.getNumero(), c.getFaiteLe(), c.getAgeGestationnel(), c.listePlaintes().stream().map(Enum::name).toList(),
                c.getPlaintesDetail(), c.getPoids(), c.getTensionSystolique(), c.getTensionDiastolique(), c.getPouls(), c.getTemperature(),
                c.getHauteurUterine(), c.getBruitsCoeur(), c.getMouvementsActifs(), c.getPresentation(), c.getOedemes(), c.getProteinurie(),
                c.getGlycosurie(), c.getHemoglobine(), c.getDosePaludisme(), c.getDoseTetanos(), c.isFerAcideFolique(), c.isMoustiquaire(),
                c.isDeparasitage(), c.listeConseils().stream().map(Enum::name).toList(), c.getConseilsTexte(), c.getExamens(), c.getObservations(),
                c.getProchainRendezVous(), c.getAuteurNom(), c.getModifieLe(), c.getAnnuleLe(), c.getMotifAnnulation());
    }

    private static VueExamen vueExamen(ExamenPrenatal e) {
        return new VueExamen(e.getId(), e.getCode(), e.getCode().libelle, e.getFaitLe(), e.getResultat(), e.getInterpretation(), e.getCommentaire(),
                e.getAuteurNom());
    }

    private static VuePtme vuePtme(SuiviPtme s) {
        return new VuePtme(s.isConseilPreTest(), s.getStatut(), s.getDateDepistage(), s.isResultatAnnonce(), s.getPartenaire(), s.isSousArv(),
                s.getDebutArv(), s.getSchemaArv(), s.getObservance(), s.getChargeVirale(), s.getDateChargeVirale(), s.getProphylaxieEnfant(),
                s.getDebutProphylaxie(), s.getCotrimoxazoleEnfant(), s.getAlimentation(), s.getPcrEnfant(), s.getDatePcr(), s.getSerologie18Mois(),
                s.getObservations(), s.getModifieLe(), s.getModifiePar());
    }

    private static VueAccouchement vueAccouchement(Accouchement a, List<NouveauNe> enfants) {
        return new VueAccouchement(a.getId(), a.getSurvenuLe(), a.getAgeGestationnel(), a.getMode(), a.getPresentation(), a.getDebutTravail(),
                a.getRuptureMembranes(), a.getLiquide(), a.getDilatationAdmission(), a.getPartogramme(), a.getDureeTravail(), a.getDureeExpulsion(),
                a.getDelivrance(), a.getUterotonique(), a.getTractionCordon(), a.getMassageUterin(), a.getClampageTardif(), a.getPlacentaComplet(),
                a.getRevisionUterine(), a.gatpa(), a.getPerteSanguine(), a.getPerinee(), a.getDechirureDegre(), a.getSuture(),
                a.getIndicationCesarienne(), a.getAnesthesie(), a.listeComplications().stream().map(Enum::name).toList(), a.getSulfateMagnesium(),
                a.getAntibiotiques(), a.getTransfusion(), a.getEtatMere(), a.getComplications(), a.getAccoucheur(), a.getQualification(),
                a.getSejour() == null ? null : a.getSejour().getId(), enfants.stream().map(MaterniteService::vueEnfant).toList());
    }

    private static VueEnfant vueEnfant(NouveauNe n) {
        Patient p = n.getPatient();
        return new VueEnfant(n.getId(), n.getRang(), n.getSexe(), n.getIssue(), n.getPoids(), n.getTaille(), n.getPerimetreCranien(),
                n.getTemperature(), n.getApgar1(), n.getApgar5(), n.getApgar10(), n.isReanimation(), n.isAllaitementPrecoce(), n.isVitamineK(),
                n.isVaccinsNaissance(), n.getSechage(), n.getPeauAPeau(), n.getSoinsCordon(), n.getSoinsYeux(), n.getBcg(), n.getPolio0(),
                n.getHepatiteB0(), n.getProphylaxieArv(), n.getRefere(), n.getMalformation(), n.getObservations(),
                p == null ? null : p.getId(), p == null ? null : nom(p), p == null ? null : p.getNumeroDossier());
    }

    private static VueAdmission vueAdmission(AdmissionTravail a, int age, List<Controle> controles, Instant prochainControle) {
        return new VueAdmission(a.getId(), a.getAdmiseLe(), age, a.getMotif(), a.getDebutTravail(), a.getTravailInduit(), a.getRuptureMembranes(),
                a.getPhaseActiveLe(), a.getHemorragie(), a.getDernierEnfantMortNe(), a.getPresentation(), a.getTensionSystolique(),
                a.getTensionDiastolique(), a.getPouls(), a.getTemperature(), a.getHauteurUterine(), a.getBruitsCoeur(), a.getContractions(),
                a.getLiquide(), a.getDilatation(), a.getObservations(), a.getAgentAccueil(), controles, prochainControle);
    }

    private static VueSuiviTravail vueSuivi(SuiviTravail s, List<SuiviTravail> tous, int parite) {
        return new VueSuiviTravail(s.getId(), s.getFaiteLe(), s.isDeuxiemeStade(), s.getAccompagnant(), s.getAntiDouleur(), s.getLiquidesOraux(),
                s.getPosture(), s.getRcfBase(), s.getRalentissement(), s.getLiquide(), s.getPosition(), s.getBosse(), s.getModelage(), s.getPouls(),
                s.getTensionSystolique(), s.getTensionDiastolique(), s.getTemperature(), s.getProteinurie(), s.getAcetonurie(), s.getContractions(),
                s.getDureeContractions(), s.getDilatation(), s.getDescente(), s.getOcytocine(), s.getMedicaments(), s.getLiquidesIv(),
                s.getEvaluation(), s.getPlanSoins(), s.getAuteurNom(), AlertesTravail.colonne(s, tous, parite));
    }

    private static VueSurveillance vueSurveillance(SurveillancePostPartum s) {
        return new VueSurveillance(s.getId(), s.getFaiteLe(), s.getMinutesApres(), s.getTensionSystolique(), s.getTensionDiastolique(), s.getPouls(),
                s.getTemperature(), s.getGlobe(), s.getSaignement(), s.getMiction(), s.getTeteeEnfant(), s.getEtatEnfant(), s.getObservations(),
                s.danger(), s.getAuteurNom());
    }

    private static VueCpon vueCpon(ConsultationPostnatale c, int numero) {
        return new VueCpon(c.getId(), numero, c.getFaiteLe(), c.getJoursApres(), c.getTensionSystolique(), c.getTensionDiastolique(), c.getPouls(),
                c.getTemperature(), c.getHemoglobine(), c.getInvolutionNormale(), c.getLochies(), c.getSeins(), c.getCicatrice(),
                c.getSignesDepression(), c.getAllaitement(), c.getFerDonne(), c.getVitamineA(), c.getPlanification(), c.getMethodePf(),
                c.getPoidsEnfant(), c.getTemperatureEnfant(), c.getCordon(), c.getIctere(), c.getVaccinsEnfantAJour(), c.getEtatEnfant(),
                c.getObservations(), c.getProchainRendezVous(), c.getAuteurNom());
    }

    private static VuePf vuePf(ConsultationPf c) {
        return new VuePf(c.getId(), c.getGrossesse() == null ? null : c.getGrossesse().getId(), c.getFaiteLe(), c.getType(), c.getMethode(),
                c.getQuantite(), c.getPoids(), c.getTensionSystolique(), c.getTensionDiastolique(), c.getProchainRendezVous(), c.getRetraitPrevu(),
                c.getEffetsSecondaires(), c.getObservations(), c.getAuteurNom(), c.getAnnuleLe(), c.getMotifAnnulation());
    }

    // ---------------------------------------------------------------- Outils

    private Patient patiente(Long id) {
        Patient patient = patients.findById(id).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Patiente introuvable."));
        if (patient.getSexe() != null && Set.of("HOMME", "M", "MASCULIN").contains(patient.getSexe().trim().toUpperCase(Locale.ROOT))) {
            throw erreur(HttpStatus.BAD_REQUEST, "Ce dossier est celui d’un homme.");
        }
        return patient;
    }

    private Grossesse enCours(Long id) {
        Grossesse grossesse = grossesses.verrouiller(id).orElseThrow(MaterniteService::introuvable);
        if (!grossesse.enCours()) throw erreur(HttpStatus.CONFLICT, "Cette grossesse est close.");
        return grossesse;
    }

    private static void verifierTension(Integer systolique, Integer diastolique) {
        if ((systolique == null) != (diastolique == null)) throw erreur(HttpStatus.BAD_REQUEST, "Saisissez les deux chiffres de la tension.");
        if (systolique != null && diastolique >= systolique) {
            throw erreur(HttpStatus.BAD_REQUEST, "La diastolique doit être inférieure à la systolique.");
        }
    }

    private static List<ConsultationPrenatale> actives(List<ConsultationPrenatale> liste) {
        return liste.stream().filter(c -> !c.annulee()).toList();
    }

    private static int valeur(Integer nombre) { return nombre == null ? 0 : nombre; }

    private static ResponseStatusException introuvable() { return erreur(HttpStatus.NOT_FOUND, "Grossesse introuvable."); }

    // ---------------------------------------------------------------- Échanges

    public enum Niveau { DANGER, ATTENTION, INFO }

    public record Alerte(Niveau niveau, String texte) { }

    /** Classement du guide de gestion du travail : normal, alerte, référence ou évacuation. */
    public enum Classe { NORMAL, ALERTE, REFERENCE, NON_RENSEIGNE }

    /** Une ligne du tableau « risque / 1er examen » de l'admission. */
    public record Controle(String groupe, String parametre, String valeur, Classe classe, String conduite) { }

    public record VueAdmission(Long id, Instant admiseLe, int ageGestationnel, String motif, Instant debutTravail, Boolean travailInduit,
                               Instant ruptureMembranes, Instant phaseActiveLe, Boolean hemorragie, Boolean dernierEnfantMortNe,
                               Presentation presentation, Integer tensionSystolique, Integer tensionDiastolique, Integer pouls, Double temperature,
                               Double hauteurUterine, Integer bruitsCoeur, Integer contractions, Liquide liquide, Integer dilatation,
                               String observations, String agentAccueil, List<Controle> controles, Instant prochainControle) { }

    public record VueSuiviTravail(Long id, Instant faiteLe, boolean deuxiemeStade, Boolean accompagnant, Boolean antiDouleur, Boolean liquidesOraux,
                                  SuiviTravail.Posture posture, Integer rcfBase, SuiviTravail.Ralentissement ralentissement,
                                  SuiviTravail.LiquideTravail liquide, SuiviTravail.Position position, Integer bosse, Integer modelage,
                                  Integer pouls, Integer tensionSystolique, Integer tensionDiastolique, Double temperature, Integer proteinurie,
                                  Integer acetonurie, Integer contractions, Integer dureeContractions, Integer dilatation, Integer descente,
                                  String ocytocine, String medicaments, String liquidesIv, String evaluation, String planSoins, String auteur,
                                  List<String> alertes) { }

    public record FicheAdmission(Instant admiseLe, String motif, Instant debutTravail, Boolean travailInduit, Instant ruptureMembranes,
                                 Instant phaseActiveLe, Boolean hemorragie, Boolean dernierEnfantMortNe, Presentation presentation,
                                 BigDecimal tensionSystolique, BigDecimal tensionDiastolique, BigDecimal pouls, BigDecimal temperature,
                                 BigDecimal hauteurUterine, BigDecimal bruitsCoeur, BigDecimal contractions, Liquide liquide, BigDecimal dilatation,
                                 String observations) { }

    public record FicheSuiviTravail(Instant faiteLe, Boolean deuxiemeStade, Boolean accompagnant, Boolean antiDouleur, Boolean liquidesOraux,
                                    SuiviTravail.Posture posture, BigDecimal rcfBase, SuiviTravail.Ralentissement ralentissement,
                                    SuiviTravail.LiquideTravail liquide, SuiviTravail.Position position, BigDecimal bosse, BigDecimal modelage,
                                    BigDecimal pouls, BigDecimal tensionSystolique, BigDecimal tensionDiastolique, BigDecimal temperature,
                                    BigDecimal proteinurie, BigDecimal acetonurie, BigDecimal contractions, BigDecimal dureeContractions,
                                    BigDecimal dilatation, BigDecimal descente, String ocytocine, String medicaments, String liquidesIv,
                                    String evaluation, String planSoins) { }

    public record Choix(String code, String libelle, String groupe) { }

    public record ChoixBilan(String code, String libelle, String moment, boolean essentiel) { }

    public record ChoixMethode(String code, String libelle, int jours, int annees, boolean parUnite) { }

    public record Referentiels(List<Choix> risques, List<Choix> antecedents, List<Choix> plaintes, List<Choix> conseils, List<Choix> presentations,
                               List<Choix> complications, List<ChoixBilan> bilans, List<ChoixMethode> methodesPf, List<Choix> typesPf,
                               List<Choix> statutsVih, List<Integer> calendrierCpn) { }

    public record Indicateurs(int enCours, int termeProche, int aRisque, int rendezVousDuJour, int accouchementsDuMois,
                              int naissancesVivantes, int cesariennesDuMois, int pfDuMois, int pfEnRetard) { }

    public record Resume(Long id, Long patientId, String patiente, String numeroDossier, Integer age, String telephone, Statut statut,
                         LocalDate termePrevu, int ageGestationnel, int gestite, int parite, int consultations,
                         LocalDate derniereConsultation, LocalDate prochainRendezVous, List<String> risques, List<Alerte> alertes,
                         LocalDate finLe, Mode modeAccouchement, int enfantsVivants) { }

    public record RendezVousPf(Long patientId, String patiente, String numeroDossier, String telephone, ConsultationPf.Methode methode,
                               String methodeLibelle, LocalDate derniereVisite, LocalDate prochainRendezVous, int joursDeRetard) { }

    public record Tableau(LocalDate jour, Indicateurs indicateurs, List<Resume> enCours, List<Resume> recentes, List<RendezVousPf> pf) { }

    public record Calendrier(int cpnFaites, int cpnAttendues, Integer prochainContactSa, int tpiDonnees, int vatRecues, int vatAvantGrossesse,
                             List<String> bilansManquants) { }

    public record VueCpn(Long id, int numero, LocalDate faiteLe, int ageGestationnel, List<String> plaintes, String plaintesDetail, Double poids,
                         Integer tensionSystolique, Integer tensionDiastolique, Integer pouls, Double temperature, Integer hauteurUterine,
                         Integer bruitsCoeur, Boolean mouvementsActifs, Presentation presentation, Boolean oedemes, Proteinurie proteinurie,
                         Boolean glycosurie, Double hemoglobine, Integer dosePaludisme, Integer doseTetanos, boolean ferAcideFolique,
                         boolean moustiquaire, boolean deparasitage, List<String> conseils, String conseilsTexte, String examens, String observations,
                         LocalDate prochainRendezVous, String auteur, Instant modifieLe, Instant annuleLe, String motifAnnulation) { }

    public record VueExamen(Long id, ExamenPrenatal.Code code, String libelle, LocalDate faitLe, String resultat, Interpretation interpretation,
                            String commentaire, String auteur) { }

    public record VuePtme(boolean conseilPreTest, SuiviPtme.StatutVih statut, LocalDate dateDepistage, boolean resultatAnnonce,
                          SuiviPtme.Resultat partenaire, boolean sousArv, LocalDate debutArv, String schemaArv, SuiviPtme.Observance observance,
                          Integer chargeVirale, LocalDate dateChargeVirale, String prophylaxieEnfant, LocalDate debutProphylaxie,
                          Boolean cotrimoxazoleEnfant, SuiviPtme.AlimentationEnfant alimentation, SuiviPtme.Resultat pcrEnfant, LocalDate datePcr,
                          SuiviPtme.Resultat serologie18Mois, String observations, Instant modifieLe, String modifiePar) { }

    public record VueEnfant(Long id, int rang, Sexe sexe, Issue issue, Integer poids, Double taille, Double perimetreCranien, Double temperature,
                            Integer apgar1, Integer apgar5, Integer apgar10, boolean reanimation, boolean allaitementPrecoce,
                            boolean vitamineK, boolean vaccinsNaissance, Boolean sechage, Boolean peauAPeau, Boolean soinsCordon, Boolean soinsYeux,
                            Boolean bcg, Boolean polio0, Boolean hepatiteB0, Boolean prophylaxieArv, Boolean refere, String malformation,
                            String observations, Long patientId, String patient, String numeroDossier) { }

    public record VueAccouchement(Long id, Instant survenuLe, int ageGestationnel, Mode mode, Presentation presentation, Instant debutTravail,
                                  Instant ruptureMembranes, Liquide liquide, Integer dilatationAdmission, Boolean partogramme, Integer dureeTravail,
                                  Integer dureeExpulsion, Delivrance delivrance, Uterotonique uterotonique, Boolean tractionCordon,
                                  Boolean massageUterin, Boolean clampageTardif, Boolean placentaComplet, Boolean revisionUterine, boolean gatpa,
                                  Integer perteSanguine, Perinee perinee, Integer dechirureDegre, Boolean suture, String indicationCesarienne,
                                  Anesthesie anesthesie, List<String> complicationsCochees, Boolean sulfateMagnesium, Boolean antibiotiques,
                                  Boolean transfusion, EtatMere etatMere, String complications, String accoucheur, Qualification qualification,
                                  Long sejourId, List<VueEnfant> enfants) { }

    public record VueSurveillance(Long id, Instant faiteLe, int minutesApres, Integer tensionSystolique, Integer tensionDiastolique, Integer pouls,
                                  Double temperature, Globe globe, Saignement saignement, Boolean miction, Boolean teteeEnfant, String etatEnfant,
                                  String observations, boolean danger, String auteur) { }

    public record VueCpon(Long id, int numero, LocalDate faiteLe, int joursApres, Integer tensionSystolique, Integer tensionDiastolique,
                          Integer pouls, Double temperature, Double hemoglobine, Boolean involutionNormale, Lochies lochies, Seins seins,
                          Cicatrice cicatrice, Boolean signesDepression, Allaitement allaitement, Boolean ferDonne, Boolean vitamineA,
                          String planification, ConsultationPf.Methode methodePf, Integer poidsEnfant, Double temperatureEnfant, Cordon cordon,
                          Boolean ictere, Boolean vaccinsEnfantAJour, String etatEnfant, String observations, LocalDate prochainRendezVous,
                          String auteur) { }

    public record VuePf(Long id, Long grossesseId, LocalDate faiteLe, ConsultationPf.Type type, ConsultationPf.Methode methode, Integer quantite,
                        Double poids, Integer tensionSystolique, Integer tensionDiastolique, LocalDate prochainRendezVous, LocalDate retraitPrevu,
                        String effetsSecondaires, String observations, String auteur, Instant annuleLe, String motifAnnulation) { }

    public record Dossier(Long id, Long patientId, String patiente, String numeroDossier, Integer age, LocalDate dateNaissance, String telephone,
                          String adresse, String contactUrgence, String groupeSanguin, Statut statut, LocalDate ddr, LocalDate termePrevu,
                          LocalDate debut, int ageGestationnel, int gestite, int parite, int enfantsVivants, int avortements, int cesariennes,
                          List<String> risques, List<String> antecedentsCoches, String antecedents, LocalDate dernierAccouchement,
                          Integer intervalleMois, Integer vatAnterieures, Integer tailleMere, LocalDate finLe, String motifInterruption,
                          List<Alerte> alertes, Calendrier calendrier, List<VueCpn> consultations, List<VueExamen> examens, VuePtme ptme,
                          VueAccouchement accouchement, List<VueSurveillance> surveillances, List<VueCpon> suites, List<VuePf> planification,
                          List<Resume> autresGrossesses, Instant ouverteLe, VueAdmission admission, List<VueSuiviTravail> partographe) { }

    public record FicheGrossesse(Long patientId, LocalDate ddr, LocalDate termePrevu, BigDecimal gestite, BigDecimal parite,
                                 BigDecimal enfantsVivants, BigDecimal avortements, BigDecimal cesariennes, List<Risque> risques,
                                 String antecedents, List<Antecedent> antecedentsCoches, LocalDate dernierAccouchement,
                                 BigDecimal vatAnterieures, BigDecimal tailleMere) { }

    public record Interruption(LocalDate date, String motif) { }

    public record Motif(String motif) { }

    public record FicheCpn(LocalDate faiteLe, List<Plainte> plaintes, String plaintesDetail, BigDecimal poids, BigDecimal tensionSystolique,
                           BigDecimal tensionDiastolique, BigDecimal pouls, BigDecimal temperature, BigDecimal hauteurUterine,
                           BigDecimal bruitsCoeur, Boolean mouvementsActifs, Presentation presentation, Boolean oedemes, Proteinurie proteinurie,
                           Boolean glycosurie, BigDecimal hemoglobine, BigDecimal dosePaludisme, BigDecimal doseTetanos, Boolean ferAcideFolique,
                           Boolean moustiquaire, Boolean deparasitage, List<Conseil> conseils, String conseilsTexte, String examens, String observations,
                           LocalDate prochainRendezVous, List<Antecedent> antecedents) { }

    public record FicheExamen(ExamenPrenatal.Code code, LocalDate faitLe, String resultat, Interpretation interpretation, String commentaire) { }

    public record FichePtme(Boolean conseilPreTest, SuiviPtme.StatutVih statut, LocalDate dateDepistage, Boolean resultatAnnonce,
                            SuiviPtme.Resultat partenaire, Boolean sousArv, LocalDate debutArv, String schemaArv, SuiviPtme.Observance observance,
                            BigDecimal chargeVirale, LocalDate dateChargeVirale, String prophylaxieEnfant, LocalDate debutProphylaxie,
                            Boolean cotrimoxazoleEnfant, SuiviPtme.AlimentationEnfant alimentation, SuiviPtme.Resultat pcrEnfant, LocalDate datePcr,
                            SuiviPtme.Resultat serologie18Mois, String observations) { }

    public record FicheNouveauNe(Sexe sexe, Issue issue, BigDecimal poids, BigDecimal taille, BigDecimal perimetreCranien, BigDecimal temperature,
                                 BigDecimal apgar1, BigDecimal apgar5, BigDecimal apgar10, Boolean reanimation, Boolean allaitementPrecoce,
                                 Boolean vitamineK, Boolean vaccinsNaissance, Boolean sechage, Boolean peauAPeau, Boolean soinsCordon,
                                 Boolean soinsYeux, Boolean bcg, Boolean polio0, Boolean hepatiteB0, Boolean prophylaxieArv, Boolean refere,
                                 String malformation, String observations, Boolean creerDossier, String prenom) { }

    public record FicheAccouchement(Instant survenuLe, Mode mode, Presentation presentation, Instant debutTravail, Instant ruptureMembranes,
                                    Liquide liquide, BigDecimal dilatationAdmission, Boolean partogramme, BigDecimal dureeTravail,
                                    BigDecimal dureeExpulsion, Delivrance delivrance, Uterotonique uterotonique, Boolean tractionCordon,
                                    Boolean massageUterin, Boolean clampageTardif, Boolean placentaComplet, Boolean revisionUterine,
                                    BigDecimal perteSanguine, Perinee perinee, BigDecimal dechirureDegre, Boolean suture, String indicationCesarienne,
                                    Anesthesie anesthesie, List<Complication> complicationsCochees, Boolean sulfateMagnesium, Boolean antibiotiques,
                                    Boolean transfusion, EtatMere etatMere, String complications, String accoucheur, Qualification qualification,
                                    Long sejourId, List<FicheNouveauNe> enfants) { }

    public record FicheSurveillance(Instant faiteLe, BigDecimal tensionSystolique, BigDecimal tensionDiastolique, BigDecimal pouls,
                                    BigDecimal temperature, Globe globe, Saignement saignement, Boolean miction, Boolean teteeEnfant,
                                    String etatEnfant, String observations) { }

    public record FicheCpon(LocalDate faiteLe, BigDecimal tensionSystolique, BigDecimal tensionDiastolique, BigDecimal pouls, BigDecimal temperature,
                            BigDecimal hemoglobine, Boolean involutionNormale, Lochies lochies, Seins seins, Cicatrice cicatrice,
                            Boolean signesDepression, Allaitement allaitement, Boolean ferDonne, Boolean vitamineA, String planification,
                            ConsultationPf.Methode methodePf, BigDecimal poidsEnfant, BigDecimal temperatureEnfant, Cordon cordon, Boolean ictere,
                            Boolean vaccinsEnfantAJour, String etatEnfant, String observations, LocalDate prochainRendezVous) { }

    public record FichePf(Long grossesseId, LocalDate faiteLe, ConsultationPf.Type type, ConsultationPf.Methode methode, BigDecimal quantite,
                          BigDecimal poids, BigDecimal tensionSystolique, BigDecimal tensionDiastolique, LocalDate prochainRendezVous,
                          LocalDate retraitPrevu, String effetsSecondaires, String observations) { }
}
