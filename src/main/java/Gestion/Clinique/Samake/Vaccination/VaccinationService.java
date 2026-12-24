package Gestion.Clinique.Samake.Vaccination;

import Gestion.Clinique.Samake.Journal.JournalService;
import Gestion.Clinique.Samake.Model.Patient;
import Gestion.Clinique.Samake.Model.Utilisateur;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.text.Normalizer;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Vaccination des enfants (PEV) : calendrier de la structure, carnet de chaque enfant (doses faites, à faire, en retard),
 * enregistrement des doses avec lot et site, enfants à relancer, et chiffres du mois pour le rapport du district.
 *
 * Règles appliquées, conformes aux recommandations de l'OMS reprises par le PEV :
 *  - une dose se donne à l'âge prévu, et pas avant la fin du délai minimal après la dose précédente de la même série ;
 *    une tolérance de 4 jours est admise (« règle des 4 jours ») ;
 *  - une série interrompue ne se recommence pas : on reprend à la dose suivante ;
 *  - une dose est « à faire » dès son âge, « en retard » 4 semaines après, « hors délai » quand l'âge limite est dépassé ;
 *  - un enfant est « complètement vacciné » quand il a reçu toutes les doses prévues jusqu'à 9 mois.
 */
@Service
public class VaccinationService {
    static final ZoneId BAMAKO = ZoneId.of("Africa/Bamako");
    static final int TOLERANCE_JOURS = 4;
    static final int RETARD_JOURS = 28;
    static final int PERDU_DE_VUE_JOURS = 90;
    static final int AGE_COMPLET_JOURS = 274;
    static final int AGE_SUIVI_MOIS = 59;

    private final VaccinPlanifieRepository calendrier;
    private final DoseVaccinRepository doses;
    private final RelanceVaccinationRepository relances;
    private final JournalService journal;
    @PersistenceContext
    private EntityManager em;

    public VaccinationService(VaccinPlanifieRepository calendrier, DoseVaccinRepository doses, RelanceVaccinationRepository relances,
                              JournalService journal) {
        this.calendrier = calendrier;
        this.doses = doses;
        this.relances = relances;
        this.journal = journal;
    }

    // ================================================================ Calendrier

    /**
     * Calendrier du PEV du Mali. Sources : Ministère de la Santé (PEV de routine), introduction du vaccin rougeole-rubéole
     * en juillet 2024 (RR1 à 9 mois, RR2 à 15 mois) et du vaccin antipaludique R21 en avril 2025 dans 19 districts
     * prioritaires (5 doses entre 5 et 36 mois : 3 doses mensuelles puis 2 doses avant la saison des pluies).
     */
    static List<VaccinPlanifie> calendrierMali() {
        List<VaccinPlanifie> c = new ArrayList<>();
        int o = 0;
        c.add(new VaccinPlanifie("BCG", "BCG", 1, "BCG", "Tuberculose", 0, 365, 0, "Intradermique", "Avant-bras gauche", true, ++o, null));
        c.add(new VaccinPlanifie("VPO0", "VPO", 0, "VPO 0 (polio oral de naissance)", "Poliomyélite", 0, 14, 0, "Orale", "Bouche", true, ++o,
            "Seulement dans les 14 premiers jours de vie."));
        c.add(new VaccinPlanifie("HEPB0", "HepB0", 1, "Hépatite B de naissance", "Hépatite B", 0, 14, 0, "Intramusculaire", "Cuisse droite", false, ++o,
            "À activer si la dose de naissance est disponible dans votre district (idéalement dans les 24 heures)."));
        for (int d = 1; d <= 3; d++) {
            int age = 42 + (d - 1) * 28;
            c.add(new VaccinPlanifie("PENTA" + d, "Penta", d, "Penta " + d + " (DTC-HepB-Hib)", "Diphtérie, tétanos, coqueluche, hépatite B, Haemophilus",
                age, null, d == 1 ? 0 : 28, "Intramusculaire", "Cuisse gauche", true, ++o, null));
            c.add(new VaccinPlanifie("VPO" + d, "VPO", d, "VPO " + d + " (polio oral)", "Poliomyélite", age, null, d == 1 ? 0 : 28, "Orale", "Bouche", true, ++o, null));
            c.add(new VaccinPlanifie("PCV" + d, "Pneumo", d, "Pneumo " + d + " (PCV13)", "Pneumonies, méningites à pneumocoque", age, null,
                d == 1 ? 0 : 28, "Intramusculaire", "Cuisse droite", true, ++o, null));
            c.add(new VaccinPlanifie("ROTA" + d, "Rota", d, "Rota " + d, "Diarrhées à rotavirus", age, null, d == 1 ? 0 : 28, "Orale", "Bouche", true, ++o, null));
        }
        c.add(new VaccinPlanifie("VPI1", "VPI", 1, "VPI 1 (polio injectable)", "Poliomyélite", 98, null, 0, "Intramusculaire", "Cuisse droite", true, ++o, null));
        c.add(new VaccinPlanifie("PALU1", "Palu", 1, "Paludisme 1 (R21)", "Paludisme", 152, 1095, 0, "Intramusculaire", "Bras", false, ++o,
            "Districts concernés par l'introduction (avril 2025). Activez les 5 doses si votre district en fait partie."));
        c.add(new VaccinPlanifie("PALU2", "Palu", 2, "Paludisme 2 (R21)", "Paludisme", 183, 1095, 28, "Intramusculaire", "Bras", false, ++o, null));
        c.add(new VaccinPlanifie("PALU3", "Palu", 3, "Paludisme 3 (R21)", "Paludisme", 213, 1095, 28, "Intramusculaire", "Bras", false, ++o, null));
        c.add(new VaccinPlanifie("RR1", "RR", 1, "Rougeole-Rubéole 1", "Rougeole, rubéole", 274, null, 0, "Sous-cutanée", "Bras droit", true, ++o, null));
        c.add(new VaccinPlanifie("VAA", "VAA", 1, "Fièvre jaune (VAA)", "Fièvre jaune", 274, null, 0, "Sous-cutanée", "Bras gauche", true, ++o, null));
        c.add(new VaccinPlanifie("MENA", "MenA", 1, "Méningite A (MenAfriVac)", "Méningite à méningocoque A", 274, null, 0, "Intramusculaire", "Cuisse",
            true, ++o, null));
        c.add(new VaccinPlanifie("VPI2", "VPI", 2, "VPI 2 (polio injectable)", "Poliomyélite", 274, null, 120, "Intramusculaire", "Cuisse", true, ++o, null));
        c.add(new VaccinPlanifie("RR2", "RR", 2, "Rougeole-Rubéole 2", "Rougeole, rubéole", 456, null, 28, "Sous-cutanée", "Bras droit", true, ++o, null));
        c.add(new VaccinPlanifie("PALU4", "Palu", 4, "Paludisme 4 (R21)", "Paludisme", 456, 1095, 180, "Intramusculaire", "Bras", false, ++o,
            "Rappel saisonnier : à donner en mai-juin, avant la saison des pluies."));
        c.add(new VaccinPlanifie("PALU5", "Palu", 5, "Paludisme 5 (R21)", "Paludisme", 821, 1095, 300, "Intramusculaire", "Bras", false, ++o,
            "Second rappel saisonnier, en mai-juin de l'année suivante."));
        return c;
    }

    @Transactional
    public List<VaccinPlanifie> calendrier() {
        List<VaccinPlanifie> liste = calendrier.findAllByOrderByOrdreAscIdAsc();
        if (!liste.isEmpty()) return liste;
        return calendrier.saveAll(calendrierMali());
    }

    /** Calendrier pour une lecture seule : celui de la structure, ou celui du PEV par défaut s'il n'est pas encore créé. */
    private List<VaccinPlanifie> planLecture() {
        List<VaccinPlanifie> liste = calendrier.findAllByOrderByOrdreAscIdAsc();
        return liste.isEmpty() ? calendrierMali() : liste;
    }

    public record ReglageVaccin(Boolean actif, Integer ageJours, Integer ageMaxJours, Integer intervalleMinJours, String remarque) {}

    @Transactional
    public VaccinPlanifie regler(Long id, ReglageVaccin r) {
        calendrier();
        VaccinPlanifie v = calendrier.findById(id).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Vaccin introuvable dans le calendrier."));
        if (r.ageJours() != null) {
            if (r.ageJours() < 0 || r.ageJours() > 365 * 15) throw erreur(HttpStatus.BAD_REQUEST, "Âge recommandé invalide.");
            v.setAgeJours(r.ageJours());
        }
        if (r.intervalleMinJours() != null) {
            if (r.intervalleMinJours() < 0 || r.intervalleMinJours() > 3650) throw erreur(HttpStatus.BAD_REQUEST, "Délai minimal invalide.");
            v.setIntervalleMinJours(r.intervalleMinJours());
        }
        if (r.ageMaxJours() != null) v.setAgeMaxJours(r.ageMaxJours() <= 0 ? null : r.ageMaxJours());
        if (v.getAgeMaxJours() != null && v.getAgeMaxJours() < v.getAgeJours())
            throw erreur(HttpStatus.BAD_REQUEST, "L'âge limite doit suivre l'âge recommandé.");
        if (r.actif() != null) v.setActif(r.actif());
        if (r.remarque() != null) v.setRemarque(r.remarque().isBlank() ? null : r.remarque().strip());
        journal.tracer("VACCINATION", v.getId(), "CALENDRIER_MODIFIE", v.getLibelle() + (v.isActif() ? " actif" : " désactivé")
            + ", à " + ageLisible(v.getAgeJours()));
        return v;
    }

    // ================================================================ Carnet

    public enum Statut { FAIT, A_FAIRE, EN_RETARD, A_VENIR, HORS_DELAI }

    public record DoseVue(Long id, LocalDate le, String lot, LocalDate peremption, String site, String strategie, boolean externe,
                          String lieuExterne, String observation, String mapi, String auteur, boolean annulee, String motifAnnulation,
                          boolean salleNaissance) {}
    public record Entree(Long vaccinId, String code, String antigene, int dose, String libelle, String maladies, String voie, String site,
                         String remarque, int ageJours, String ageLibelle, LocalDate prevueLe, LocalDate limiteLe, Statut statut,
                         long retardJours, DoseVue faite) {}
    public record Enfant(Long id, String nom, String dossier, LocalDate naissance, boolean naissanceEstimee, String age, int ageMois,
                         String sexe, String telephone, String contact, String contactTelephone, String adresse) {}
    public record RelanceVue(Long id, Instant le, String moyen, String resultat, LocalDate rendezVous, String note, String auteur) {}
    public record Carnet(Enfant enfant, List<Entree> calendrier, List<DoseVue> annulees, int faites, int aFaire, int enRetard,
                         boolean completementVaccine, LocalDate prochainRendezVous, List<String> aDonnerAujourdhui,
                         List<RelanceVue> relances) {}

    @Transactional
    public Carnet carnet(Long patientId) {
        Patient p = patient(patientId);
        List<VaccinPlanifie> plan = calendrier().stream().filter(VaccinPlanifie::isActif).toList();
        List<DoseVaccin> toutes = doses.findByPatientIdOrderByAdministreLeAscIdAsc(patientId);
        Map<String, DoseVue> naissance = dosesSalleNaissance(List.of(p)).getOrDefault(p.getId(), Map.of());
        LocalDate aujourdhui = LocalDate.now(BAMAKO);
        List<Entree> entrees = p.getDateNaissance() == null ? List.of()
            : calculer(p.getDateNaissance(), plan, toutes.stream().filter(d -> d.getAnnuleLe() == null).toList(), naissance, aujourdhui);
        List<DoseVue> annulees = toutes.stream().filter(d -> d.getAnnuleLe() != null).map(VaccinationService::vue).toList();
        int faites = (int) entrees.stream().filter(e -> e.statut() == Statut.FAIT).count();
        int aFaire = (int) entrees.stream().filter(e -> e.statut() == Statut.A_FAIRE).count();
        int retard = (int) entrees.stream().filter(e -> e.statut() == Statut.EN_RETARD).count();
        LocalDate prochain = entrees.stream().filter(e -> e.statut() == Statut.A_VENIR).map(Entree::prevueLe).min(Comparator.naturalOrder()).orElse(null);
        List<String> aujourd = entrees.stream().filter(e -> e.statut() == Statut.A_FAIRE || e.statut() == Statut.EN_RETARD).map(Entree::code).toList();
        List<RelanceVue> rel = relances.findByPatientIdOrderByFaiteLeDesc(patientId).stream().map(VaccinationService::vue).toList();
        return new Carnet(enfant(p, aujourdhui), entrees, annulees, faites, aFaire, retard, complet(entrees), prochain, aujourd, rel);
    }

    /** Statut de chaque dose du calendrier pour un enfant. */
    static List<Entree> calculer(LocalDate naissance, List<VaccinPlanifie> plan, List<DoseVaccin> valides, Map<String, DoseVue> salleNaissance,
                                 LocalDate aujourdhui) {
        Map<String, DoseVaccin> parCode = new HashMap<>();
        for (DoseVaccin d : valides) parCode.putIfAbsent(d.getVaccinCode(), d);
        Map<String, LocalDate> derniereDate = new HashMap<>();
        Map<String, LocalDate> dernierePrevue = new HashMap<>();
        List<VaccinPlanifie> ordonne = plan.stream().sorted(Comparator.comparing(VaccinPlanifie::getAntigene).thenComparingInt(VaccinPlanifie::getDose)).toList();
        Map<String, Entree> resultat = new HashMap<>();
        for (VaccinPlanifie v : ordonne) {
            LocalDate base = naissance.plusDays(v.getAgeJours());
            LocalDate precedente = derniereDate.getOrDefault(v.getAntigene(), dernierePrevue.get(v.getAntigene()));
            LocalDate prevue = precedente != null && v.getIntervalleMinJours() > 0 && precedente.plusDays(v.getIntervalleMinJours()).isAfter(base)
                ? precedente.plusDays(v.getIntervalleMinJours()) : base;
            LocalDate limite = v.getAgeMaxJours() == null ? null : naissance.plusDays(v.getAgeMaxJours());
            DoseVaccin faite = parCode.get(v.getCode());
            DoseVue vue = faite != null ? vue(faite) : salleNaissance.get(v.getCode());
            Statut statut;
            long retard = 0;
            if (vue != null) {
                statut = Statut.FAIT;
                derniereDate.put(v.getAntigene(), vue.le());
            } else {
                derniereDate.remove(v.getAntigene());
                dernierePrevue.put(v.getAntigene(), prevue);
                if (limite != null && aujourdhui.isAfter(limite)) statut = Statut.HORS_DELAI;
                else if (aujourdhui.isBefore(prevue)) statut = Statut.A_VENIR;
                else {
                    retard = ChronoUnit.DAYS.between(prevue, aujourdhui);
                    statut = retard > RETARD_JOURS ? Statut.EN_RETARD : Statut.A_FAIRE;
                }
            }
            if (vue != null) dernierePrevue.remove(v.getAntigene());
            resultat.put(v.getCode(), new Entree(v.getId(), v.getCode(), v.getAntigene(), v.getDose(), v.getLibelle(), v.getMaladies(), v.getVoie(),
                v.getSite(), v.getRemarque(), v.getAgeJours(), ageLisible(v.getAgeJours()), prevue, limite, statut, retard, vue));
        }
        return plan.stream().map(v -> resultat.get(v.getCode())).toList();
    }

    static boolean complet(List<Entree> entrees) {
        List<Entree> cibles = entrees.stream().filter(e -> e.ageJours() <= AGE_COMPLET_JOURS && e.statut() != Statut.HORS_DELAI).toList();
        return !cibles.isEmpty() && cibles.stream().allMatch(e -> e.statut() == Statut.FAIT);
    }

    // ================================================================ Enregistrer une dose

    public record SaisieDose(String code, LocalDate le, String lot, LocalDate peremption, String site, DoseVaccin.Strategie strategie,
                             Boolean externe, String lieuExterne, String observation, String mapi) {}

    @Transactional
    public Carnet enregistrer(Long patientId, SaisieDose s, Utilisateur auteur) {
        Patient p = verrouiller(patientId);
        if (p.getDateNaissance() == null)
            throw erreur(HttpStatus.BAD_REQUEST, "Renseignez d'abord la date de naissance de l'enfant dans sa fiche patient.");
        if (s == null || s.code() == null) throw erreur(HttpStatus.BAD_REQUEST, "Choisissez le vaccin.");
        VaccinPlanifie v = calendrier().stream().filter(x -> x.getCode().equals(s.code())).findFirst()
            .orElseThrow(() -> erreur(HttpStatus.BAD_REQUEST, "Ce vaccin n'est pas dans le calendrier."));
        boolean externe = Boolean.TRUE.equals(s.externe());
        LocalDate aujourdhui = LocalDate.now(BAMAKO);
        LocalDate le = s.le() == null ? aujourdhui : s.le();
        if (le.isAfter(aujourdhui)) throw erreur(HttpStatus.BAD_REQUEST, "La date ne peut pas être dans le futur.");
        if (le.isBefore(p.getDateNaissance())) throw erreur(HttpStatus.BAD_REQUEST, "La date est avant la naissance de l'enfant.");

        List<DoseVaccin> valides = doses.findByPatientIdOrderByAdministreLeAscIdAsc(patientId).stream().filter(d -> d.getAnnuleLe() == null).toList();
        if (valides.stream().anyMatch(d -> d.getVaccinCode().equals(v.getCode())))
            throw erreur(HttpStatus.CONFLICT, v.getLibelle() + " est déjà enregistré pour cet enfant.");
        Map<String, DoseVue> naissance = dosesSalleNaissance(List.of(p)).getOrDefault(p.getId(), Map.of());
        if (naissance.containsKey(v.getCode()))
            throw erreur(HttpStatus.CONFLICT, v.getLibelle() + " a déjà été noté en salle de naissance.");

        if (!externe) {
            String lot = s.lot() == null ? "" : s.lot().strip();
            if (lot.isEmpty()) throw erreur(HttpStatus.BAD_REQUEST, "Indiquez le numéro de lot du flacon (traçabilité en cas de MAPI).");
            if (s.peremption() != null && s.peremption().isBefore(le))
                throw erreur(HttpStatus.BAD_REQUEST, "Ce lot est périmé à la date de vaccination : ne l'utilisez pas.");
            LocalDate ageMin = p.getDateNaissance().plusDays(v.getAgeJours() - TOLERANCE_JOURS);
            if (le.isBefore(ageMin))
                throw erreur(HttpStatus.BAD_REQUEST, "Trop tôt : " + v.getLibelle() + " se donne à partir de " + ageLisible(v.getAgeJours())
                    + " (au plus tôt le " + jour(ageMin.plusDays(TOLERANCE_JOURS)) + ").");
            if (v.getAgeMaxJours() != null && le.isAfter(p.getDateNaissance().plusDays(v.getAgeMaxJours())))
                throw erreur(HttpStatus.BAD_REQUEST, "Hors délai : " + v.getLibelle() + " ne se donne plus après " + ageLisible(v.getAgeMaxJours()) + ".");
        }
        // Série : la dose précédente doit être connue (faite ici, ailleurs ou en salle de naissance) et le délai respecté.
        if (v.getDose() > 1) {
            List<VaccinPlanifie> serie = calendrier().stream().filter(x -> x.getAntigene().equals(v.getAntigene()) && x.getDose() == v.getDose() - 1).toList();
            for (VaccinPlanifie prec : serie) {
                LocalDate datePrec = valides.stream().filter(d -> d.getVaccinCode().equals(prec.getCode())).map(DoseVaccin::getAdministreLe).findFirst()
                    .orElseGet(() -> Optional.ofNullable(naissance.get(prec.getCode())).map(DoseVue::le).orElse(null));
                if (datePrec == null)
                    throw erreur(HttpStatus.BAD_REQUEST, "Enregistrez d'abord " + prec.getLibelle()
                        + ". S'il a été fait ailleurs, recopiez-le du carnet en cochant « Fait ailleurs ».");
                if (!externe && le.isBefore(datePrec.plusDays(v.getIntervalleMinJours() - TOLERANCE_JOURS)))
                    throw erreur(HttpStatus.BAD_REQUEST, "Trop tôt après " + prec.getLibelle() + " (" + jour(datePrec) + ") : il faut "
                        + v.getIntervalleMinJours() + " jours d'écart, soit à partir du " + jour(datePrec.plusDays(v.getIntervalleMinJours())) + ".");
            }
        }
        DoseVaccin d = new DoseVaccin(patientId, v, le);
        d.setExterne(externe);
        d.setLot(texte(s.lot(), 40));
        d.setPeremption(s.peremption());
        d.setSite(texte(s.site() == null ? v.getSite() : s.site(), 60));
        d.setStrategie(externe ? null : s.strategie() == null ? DoseVaccin.Strategie.FIXE : s.strategie());
        d.setLieuExterne(externe ? texte(s.lieuExterne(), 120) : null);
        d.setObservation(texte(s.observation(), 500));
        d.setMapi(texte(s.mapi(), 500));
        d.setAuteurId(auteur == null ? null : auteur.getId());
        d.setAuteurNom(JournalService.nom(auteur));
        doses.save(d);
        journal.tracer("PATIENT", patientId, externe ? "VACCIN_RECOPIE" : "VACCIN_ADMINISTRE",
            v.getLibelle() + " le " + jour(le) + (externe ? " (fait ailleurs)" : ", lot " + d.getLot()) + (d.getMapi() == null ? "" : " — MAPI : " + d.getMapi()));
        return carnet(patientId);
    }

    @Transactional
    public Carnet annuler(Long doseId, String motif) {
        DoseVaccin d = doses.findById(doseId).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Dose introuvable."));
        verrouiller(d.getPatientId());
        em.refresh(d);
        if (d.getAnnuleLe() != null) return carnet(d.getPatientId());
        String m = motif == null ? "" : motif.strip();
        if (m.length() < 5) throw erreur(HttpStatus.BAD_REQUEST, "Indiquez le motif de l'annulation (5 caractères au moins).");
        boolean suivante = doses.findByPatientIdOrderByAdministreLeAscIdAsc(d.getPatientId()).stream()
            .anyMatch(x -> x.getAnnuleLe() == null && x.getAntigene().equals(d.getAntigene()) && x.getDose() > d.getDose());
        if (suivante) throw erreur(HttpStatus.CONFLICT, "Annulez d'abord la dose suivante de la même série.");
        d.setAnnuleLe(Instant.now());
        d.setAnnulePar(JournalService.nom(JournalService.connecte()));
        d.setMotifAnnulation(texte(m, 300));
        journal.tracer("PATIENT", d.getPatientId(), "VACCIN_ANNULE", d.getVaccinCode() + " du " + jour(d.getAdministreLe()) + " annulé : " + m);
        return carnet(d.getPatientId());
    }

    // ================================================================ Relances

    public record SaisieRelance(RelanceVaccination.Moyen moyen, RelanceVaccination.Resultat resultat, LocalDate rendezVous, String note) {}

    @Transactional
    public Carnet relancer(Long patientId, SaisieRelance s, Utilisateur auteur) {
        patient(patientId);
        if (s == null || s.moyen() == null || s.resultat() == null) throw erreur(HttpStatus.BAD_REQUEST, "Indiquez le moyen et le résultat de la relance.");
        if (s.rendezVous() != null && s.rendezVous().isBefore(LocalDate.now(BAMAKO)))
            throw erreur(HttpStatus.BAD_REQUEST, "Le rendez-vous ne peut pas être dans le passé.");
        if (s.resultat() == RelanceVaccination.Resultat.RDV_PRIS && s.rendezVous() == null)
            throw erreur(HttpStatus.BAD_REQUEST, "Indiquez la date du rendez-vous pris.");
        relances.save(new RelanceVaccination(patientId, s.moyen(), s.resultat(), s.rendezVous(), texte(s.note(), 500), JournalService.nom(auteur)));
        journal.tracer("PATIENT", patientId, "VACCIN_RELANCE", libelle(s.moyen()) + " : " + libelle(s.resultat())
            + (s.rendezVous() == null ? "" : ", rendez-vous le " + jour(s.rendezVous())));
        return carnet(patientId);
    }

    // ================================================================ Enfants suivis et relances

    public enum Filtre { RETARD, A_FAIRE, SEMAINE, PERDUS, TOUS, SORTIS }

    public record LigneSuivi(Enfant enfant, List<String> doses, List<String> codes, long retardJours, LocalDate prevueLe, int faites,
                             boolean completementVaccine, RelanceVue derniereRelance) {}
    public record Suivi(int enfants, int enRetard, int aFaire, int semaine, int perdus, int sortis, int complets, List<LigneSuivi> lignes, int trouves) {}

    @Transactional
    public Suivi suivi(Filtre filtre, String recherche) {
        LocalDate aujourdhui = LocalDate.now(BAMAKO);
        List<Patient> enfants = em.createQuery("select p from Patient p where p.dateNaissance is not null and p.dateNaissance >= :limite", Patient.class)
            .setParameter("limite", aujourdhui.minusMonths(AGE_SUIVI_MOIS + 1L)).getResultList();
        List<VaccinPlanifie> plan = planLecture().stream().filter(VaccinPlanifie::isActif).toList();
        List<Long> ids = enfants.stream().map(Patient::getId).toList();
        Map<Long, List<DoseVaccin>> parEnfant = ids.isEmpty() ? Map.of()
            : doses.validesPour(ids).stream().collect(Collectors.groupingBy(DoseVaccin::getPatientId));
        Map<Long, RelanceVaccination> derniere = new HashMap<>();
        if (!ids.isEmpty()) for (RelanceVaccination r : relances.pour(ids)) derniere.putIfAbsent(r.getPatientId(), r);
        Map<Long, Map<String, DoseVue>> naissances = dosesSalleNaissance(enfants);
        String terme = normaliser(recherche);

        int retard = 0, aFaire = 0, semaine = 0, perdus = 0, sortis = 0, complets = 0;
        List<LigneSuivi> lignes = new ArrayList<>();
        for (Patient p : enfants) {
            List<Entree> e = calculer(p.getDateNaissance(), plan, parEnfant.getOrDefault(p.getId(), List.of()),
                naissances.getOrDefault(p.getId(), Map.of()), aujourdhui);
            RelanceVaccination r = derniere.get(p.getId());
            boolean sorti = r != null && (r.getResultat() == RelanceVaccination.Resultat.DEMENAGE || r.getResultat() == RelanceVaccination.Resultat.DECEDE);
            List<Entree> dues = e.stream().filter(x -> x.statut() == Statut.A_FAIRE || x.statut() == Statut.EN_RETARD).toList();
            long maxRetard = dues.stream().mapToLong(Entree::retardJours).max().orElse(0);
            boolean enRetard = dues.stream().anyMatch(x -> x.statut() == Statut.EN_RETARD);
            List<Entree> prochaines = e.stream().filter(x -> x.statut() == Statut.A_VENIR && !x.prevueLe().isAfter(aujourdhui.plusDays(7))).toList();
            boolean complet = complet(e);
            if (sorti) sortis++;
            else {
                if (enRetard) retard++;
                if (!dues.isEmpty()) aFaire++;
                if (!prochaines.isEmpty()) semaine++;
                if (maxRetard > PERDU_DE_VUE_JOURS) perdus++;
            }
            if (complet) complets++;
            boolean garde = switch (filtre == null ? Filtre.RETARD : filtre) {
                case RETARD -> !sorti && enRetard;
                case A_FAIRE -> !sorti && !dues.isEmpty();
                case SEMAINE -> !sorti && !prochaines.isEmpty();
                case PERDUS -> !sorti && maxRetard > PERDU_DE_VUE_JOURS;
                case SORTIS -> sorti;
                case TOUS -> true;
            };
            if (!garde) continue;
            Enfant enf = enfant(p, aujourdhui);
            if (!terme.isEmpty() && !normaliser(enf.nom() + " " + enf.dossier() + " " + enf.telephone() + " " + enf.contact()).contains(terme)) continue;
            List<Entree> montrees = filtre == Filtre.SEMAINE ? prochaines : dues;
            lignes.add(new LigneSuivi(enf, montrees.stream().map(Entree::libelle).toList(), montrees.stream().map(Entree::code).toList(), maxRetard,
                montrees.stream().map(Entree::prevueLe).min(Comparator.naturalOrder()).orElse(null),
                (int) e.stream().filter(x -> x.statut() == Statut.FAIT).count(), complet, r == null ? null : vue(r)));
        }
        lignes.sort(Comparator.comparingLong(LigneSuivi::retardJours).reversed()
            .thenComparing(l -> l.prevueLe() == null ? LocalDate.MAX : l.prevueLe()).thenComparing(l -> l.enfant().nom()));
        return new Suivi(enfants.size(), retard, aFaire, semaine, perdus, sortis, complets, lignes.size() > 500 ? lignes.subList(0, 500) : lignes, lignes.size());
    }

    // ================================================================ Chiffres du mois (rapport PEV)

    public record LigneAntigene(String code, String libelle, long moins12Mois, long de12a23Mois, long plus24Mois, long total) {}
    public record TableauMois(String mois, List<LigneAntigene> doses, long totalDoses, long enfantsVaccines, long completementVaccines,
                              Double abandonPenta1Penta3, Double abandonPenta1RR1, long mapi, long dosesAvancee, int enRetard, int perdus) {}

    @Transactional
    public TableauMois tableau(YearMonth mois) {
        YearMonth m = mois == null ? YearMonth.now(BAMAKO) : mois;
        LocalDate du = m.atDay(1), au = m.atEndOfMonth();
        List<DoseVaccin> liste = doses.administrees(du, au);
        Set<Long> ids = liste.stream().map(DoseVaccin::getPatientId).collect(Collectors.toSet());
        Map<Long, Patient> patients = ids.isEmpty() ? Map.of()
            : em.createQuery("select p from Patient p where p.id in :ids", Patient.class).setParameter("ids", ids).getResultList()
                .stream().collect(Collectors.toMap(Patient::getId, Function.identity()));
        Map<String, long[]> compte = new LinkedHashMap<>();
        List<VaccinPlanifie> plan = planLecture();
        for (VaccinPlanifie v : plan) compte.put(v.getCode(), new long[3]);
        for (DoseVaccin d : liste) {
            Patient p = patients.get(d.getPatientId());
            long ageMois = p == null || p.getDateNaissance() == null ? 0 : ChronoUnit.MONTHS.between(p.getDateNaissance(), d.getAdministreLe());
            compte.computeIfAbsent(d.getVaccinCode(), k -> new long[3])[ageMois < 12 ? 0 : ageMois < 24 ? 1 : 2]++;
        }
        // Doses de naissance notées en salle d'accouchement ce mois-ci, sans dose saisie dans le carnet.
        Set<String> dejaSaisies = liste.stream().map(d -> d.getPatientId() + ":" + d.getVaccinCode()).collect(Collectors.toSet());
        List<Object[]> naissances = em.createQuery("select n.patient.id, n.bcg, n.polio0, n.hepatiteB0, n.vaccinsNaissance from NouveauNe n "
                + "where n.patient is not null and n.accouchement.survenuLe >= :du and n.accouchement.survenuLe < :au", Object[].class)
            .setParameter("du", du.atStartOfDay(BAMAKO).toInstant()).setParameter("au", au.plusDays(1).atStartOfDay(BAMAKO).toInstant()).getResultList();
        Set<Long> enfantsNaissance = new HashSet<>();
        for (Object[] n : naissances) {
            boolean tous = Boolean.TRUE.equals(n[4]);
            if ((tous || Boolean.TRUE.equals(n[1])) && dejaSaisies.add(n[0] + ":BCG")) { compte.get("BCG")[0]++; enfantsNaissance.add((Long) n[0]); }
            if ((tous || Boolean.TRUE.equals(n[2])) && dejaSaisies.add(n[0] + ":VPO0")) { compte.get("VPO0")[0]++; enfantsNaissance.add((Long) n[0]); }
            if (Boolean.TRUE.equals(n[3]) && compte.containsKey("HEPB0") && dejaSaisies.add(n[0] + ":HEPB0")) compte.get("HEPB0")[0]++;
        }
        Map<String, VaccinPlanifie> parCode = plan.stream().collect(Collectors.toMap(VaccinPlanifie::getCode, Function.identity()));
        List<LigneAntigene> lignes = compte.entrySet().stream()
            .filter(e -> Arrays.stream(e.getValue()).sum() > 0 || Optional.ofNullable(parCode.get(e.getKey())).map(VaccinPlanifie::isActif).orElse(false))
            .map(e -> new LigneAntigene(e.getKey(), Optional.ofNullable(parCode.get(e.getKey())).map(VaccinPlanifie::getLibelle).orElse(e.getKey()),
                e.getValue()[0], e.getValue()[1], e.getValue()[2], Arrays.stream(e.getValue()).sum())).toList();
        long total = lignes.stream().mapToLong(LigneAntigene::total).sum();
        long p1 = moins12(compte, "PENTA1"), p3 = moins12(compte, "PENTA3"), rr1 = moins12(compte, "RR1");

        // Complètement vaccinés : enfants de moins d'un an dont la dernière dose manquante (jusqu'à 9 mois) a été faite ce mois-ci.
        List<VaccinPlanifie> actifs = plan.stream().filter(VaccinPlanifie::isActif).toList();
        Map<Long, List<DoseVaccin>> toutes = ids.isEmpty() ? Map.of()
            : doses.validesPour(ids).stream().collect(Collectors.groupingBy(DoseVaccin::getPatientId));
        long complets = 0;
        for (Long id : ids) {
            Patient p = patients.get(id);
            if (p == null || p.getDateNaissance() == null || ChronoUnit.MONTHS.between(p.getDateNaissance(), au) >= 12) continue;
            List<DoseVaccin> lesSiennes = toutes.getOrDefault(id, List.of()).stream().filter(d -> !d.getAdministreLe().isAfter(au)).toList();
            List<Entree> e = calculer(p.getDateNaissance(), actifs, lesSiennes, dosesSalleNaissance(List.of(p)).getOrDefault(id, Map.of()), au);
            if (!complet(e)) continue;
            LocalDate derniere = e.stream().filter(x -> x.ageJours() <= AGE_COMPLET_JOURS && x.faite() != null).map(x -> x.faite().le())
                .max(Comparator.naturalOrder()).orElse(null);
            if (derniere != null && !derniere.isBefore(du)) complets++;
        }
        Suivi s = suivi(Filtre.RETARD, null);
        return new TableauMois(m.toString(), lignes, total, ids.size() + enfantsNaissance.stream().filter(x -> !ids.contains(x)).count(), complets,
            p1 == 0 ? null : Math.round((p1 - p3) * 1000.0 / p1) / 10.0, p1 == 0 ? null : Math.round((p1 - rr1) * 1000.0 / p1) / 10.0,
            liste.stream().filter(d -> d.getMapi() != null).count(),
            liste.stream().filter(d -> d.getStrategie() == DoseVaccin.Strategie.AVANCEE || d.getStrategie() == DoseVaccin.Strategie.MOBILE).count(),
            s.enRetard(), s.perdus());
    }

    private static long moins12(Map<String, long[]> compte, String code) { return compte.containsKey(code) ? compte.get(code)[0] : 0; }

    // ================================================================ Outils

    /** Le carnet d'un enfant se remplit une saisie à la fois : deux postes ne notent pas la même dose en double. */
    private Patient verrouiller(Long id) {
        return em.createQuery("select p from Patient p where p.id = :id", Patient.class).setParameter("id", id)
            .setLockMode(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE).getResultStream().findFirst()
            .orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Enfant introuvable."));
    }

    private Patient patient(Long id) {
        return em.createQuery("select p from Patient p where p.id = :id", Patient.class).setParameter("id", id).getResultStream().findFirst()
            .orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Enfant introuvable."));
    }

    /** Vaccins de naissance notés lors de l'accouchement (BCG, VPO 0, hépatite B). */
    private Map<Long, Map<String, DoseVue>> dosesSalleNaissance(Collection<Patient> enfants) {
        Map<Long, LocalDate> naissance = new HashMap<>();
        for (Patient p : enfants) if (p.getDateNaissance() != null) naissance.put(p.getId(), p.getDateNaissance());
        if (naissance.isEmpty()) return Map.of();
        Map<Long, Map<String, DoseVue>> r = new HashMap<>();
        try {
            for (Object[] n : em.createQuery("select n.patient.id, n.bcg, n.polio0, n.hepatiteB0, n.vaccinsNaissance from NouveauNe n where n.patient.id in :ids",
                    Object[].class).setParameter("ids", naissance.keySet()).getResultList()) {
                Long id = (Long) n[0];
                LocalDate le = naissance.get(id);
                boolean tous = Boolean.TRUE.equals(n[4]);
                Map<String, DoseVue> m = new HashMap<>();
                if (tous || Boolean.TRUE.equals(n[1])) m.put("BCG", salle(le));
                if (tous || Boolean.TRUE.equals(n[2])) m.put("VPO0", salle(le));
                if (Boolean.TRUE.equals(n[3])) m.put("HEPB0", salle(le));
                if (!m.isEmpty()) r.put(id, m);
            }
        } catch (RuntimeException ignoree) {
            // module maternité absent : pas de doses de naissance à reprendre
        }
        return r;
    }

    private static DoseVue salle(LocalDate le) {
        return new DoseVue(null, le, null, null, null, null, false, "Salle de naissance", null, null, "Maternité", false, null, true);
    }

    private static DoseVue vue(DoseVaccin d) {
        return new DoseVue(d.getId(), d.getAdministreLe(), d.getLot(), d.getPeremption(), d.getSite(), d.getStrategie() == null ? null : d.getStrategie().name(),
            d.isExterne(), d.getLieuExterne(), d.getObservation(), d.getMapi(), d.getAuteurNom(), d.getAnnuleLe() != null, d.getMotifAnnulation(), false);
    }

    private static RelanceVue vue(RelanceVaccination r) {
        return new RelanceVue(r.getId(), r.getFaiteLe(), r.getMoyen().name(), r.getResultat().name(), r.getRendezVous(), r.getNote(), r.getAuteurNom());
    }

    static Enfant enfant(Patient p, LocalDate aujourdhui) {
        String nom = ((p.getPrenom() == null ? "" : p.getPrenom()) + " " + (p.getNom() == null ? "" : p.getNom())).strip();
        int mois = p.getDateNaissance() == null ? p.getAge() * 12 : (int) ChronoUnit.MONTHS.between(p.getDateNaissance(), aujourdhui);
        String age;
        if (p.getDateNaissance() == null) age = p.getAge() + " an(s)";
        else {
            long jours = ChronoUnit.DAYS.between(p.getDateNaissance(), aujourdhui);
            age = jours < 60 ? (jours / 7) + " semaine(s)" : mois < 24 ? mois + " mois" : (mois / 12) + " ans" + (mois % 12 == 0 ? "" : " " + mois % 12 + " mois");
        }
        return new Enfant(p.getId(), nom, p.getNumeroDossier(), p.getDateNaissance(), Boolean.TRUE.equals(p.getDateNaissanceEstimee()), age, mois,
            p.getSexe(), p.getPhone(), p.getContactUrgenceNom(), p.getContactUrgenceTelephone(), p.getAdresse());
    }

    static String ageLisible(int jours) {
        if (jours == 0) return "la naissance";
        if (jours < 120 && jours % 7 == 0) return (jours / 7) + " semaines";
        int mois = (int) Math.round(jours / 30.44);
        return mois < 24 ? mois + " mois" : (mois / 12) + " ans";
    }

    private static String libelle(RelanceVaccination.Moyen m) {
        return switch (m) { case APPEL -> "Appel"; case SMS -> "SMS"; case VISITE -> "Visite à domicile"; case RELAIS -> "Relais communautaire"; };
    }

    private static String libelle(RelanceVaccination.Resultat r) {
        return switch (r) {
            case JOINT -> "famille jointe"; case RDV_PRIS -> "rendez-vous pris"; case INJOIGNABLE -> "injoignable"; case REFUS -> "refus";
            case DEMENAGE -> "a déménagé"; case DECEDE -> "décédé";
        };
    }

    private static String jour(LocalDate d) { return String.format("%02d/%02d/%d", d.getDayOfMonth(), d.getMonthValue(), d.getYear()); }

    private static String texte(String s, int max) {
        if (s == null || s.isBlank()) return null;
        String t = s.strip();
        return t.length() > max ? t.substring(0, max) : t;
    }

    private static String normaliser(String s) {
        if (s == null) return "";
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).strip();
    }

    private static ResponseStatusException erreur(HttpStatus statut, String message) { return new ResponseStatusException(statut, message); }
}
