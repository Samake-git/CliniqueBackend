package Gestion.Clinique.Samake.Maternite;

import Gestion.Clinique.Samake.Journal.JournalService;
import Gestion.Clinique.Samake.Maternite.FicheObstetricale.*;
import Gestion.Clinique.Samake.Model.Patient;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Repository.PatientRepository;
import jakarta.persistence.Column;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.lang.reflect.Field;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Dossier obstétrical complet (fiche papier des CSRéf du Mali) : saisie guidée par étapes, chaque étape validée avant la suivante,
 * avec des contrôles de cohérence (chronologie du travail, mesures du bassin, pertes sanguines…) et des points d'attention
 * expliqués à la sage-femme. Les antécédents obstétricaux appartiennent à la femme et la suivent d'une grossesse à l'autre.
 */
@Service
public class FicheObstetricaleService {
    static final ZoneId ZONE = ZoneId.of("Africa/Bamako");

    /** Les étapes de la fiche, dans l'ordre où elles se remplissent. */
    public enum Etape {
        ADMISSION("Admission et référence"), IDENTITE("La femme"), PROCREATEUR("Le procréateur"), ANTECEDENTS("Antécédents"),
        GROSSESSE("Grossesse actuelle"), ENTREE("Examen à l'entrée"), TRAVAIL("Marche du travail"), DELIVRANCE("Délivrance"),
        INTERVENTION("Intervention");
        public final String libelle;
        Etape(String libelle) { this.libelle = libelle; }
    }

    public record Alerte(String niveau, String titre, String conduite) { }
    public record EtatEtape(Etape code, String libelle, boolean validee, boolean requise) { }
    public record Durees(Long dilatationMinutes, Long expulsionMinutes, Long totalMinutes, Long delivranceMinutes, Long interventionMinutes,
                         Integer intervalleIntergenesiqueMois) { }
    public record VueFiche(Long grossesseId, boolean creee, FicheObstetricale fiche, List<EtatEtape> etapes, Durees durees,
                           List<Alerte> alertes, String patiente, String numeroDossierPatient, Integer age, String adresse, String telephone,
                           boolean cesarienne, Instant naissance) { }
    public record VueAntecedent(Long id, Integer rang, Integer annee, GrossesseAnterieure.Issue issue, String issueLibelle, Integer termeSemaines,
                                GrossesseAnterieure.ModeAccouchement mode, String lieu, String enfantSexe, Integer enfantPoids,
                                GrossesseAnterieure.EtatEnfant enfantEtat, String complications, String observation) { }
    public record Antecedents(List<VueAntecedent> liste, int gestite, int parite, int avortements, int enfantsVivants, int cesariennes,
                              int mortsNes) { }
    public record FicheAntecedent(Integer rang, Integer annee, GrossesseAnterieure.Issue issue, Integer termeSemaines,
                                  GrossesseAnterieure.ModeAccouchement mode, String lieu, String enfantSexe, Integer enfantPoids,
                                  GrossesseAnterieure.EtatEnfant enfantEtat, String complications, String observation) { }
    public record ExamenNaissance(Double perimetreThoracique, Boolean bosseSeroSanguine, String lesionsTraumatiques) { }

    private static final String[] PROTEGES = {"id", "grossesse", "numero", "creePar", "creeLe", "modifieLe", "modifiePar", "etapesValidees",
            "version", "tenantId"};

    @Autowired private FicheObstetricaleRepository fiches;
    @Autowired private GrossesseRepository grossesses;
    @Autowired private AdmissionTravailRepository admissions;
    @Autowired private AccouchementRepository accouchements;
    @Autowired private NouveauNeRepository nouveauNes;
    @Autowired private GrossesseAnterieureRepository anterieures;
    @Autowired private PatientRepository patients;
    @Autowired private JournalService journal;

    // ---------------------------------------------------------------- Lecture

    @Transactional(readOnly = true)
    public VueFiche lire(Long grossesseId) {
        Grossesse g = grossesse(grossesseId);
        Optional<FicheObstetricale> existante = fiches.findByGrossesse_Id(grossesseId);
        FicheObstetricale f = existante.orElseGet(() -> proposition(g));
        return vue(g, f, existante.isPresent());
    }

    /** Fiche pas encore créée : on propose ce que le logiciel sait déjà (patiente, admission, accouchement). Rien n'est enregistré. */
    private FicheObstetricale proposition(Grossesse g) {
        FicheObstetricale f = new FicheObstetricale();
        Patient p = g.getPatient();
        f.setEthnie(vide(p.getEthenie()));
        f.setProfession(vide(p.getProfession()));
        f.setNationalite("Malienne");
        if (p.getGroupeSanguin() != null) {
            String gs = p.getGroupeSanguin().trim().toUpperCase(Locale.ROOT);
            String lettres = gs.replace("+", "").replace("-", "");
            try { f.setGroupeSanguin(GroupeSanguin.valueOf(lettres)); } catch (IllegalArgumentException ignore) { /* Groupe non reconnu. */ }
            if (gs.endsWith("+")) f.setRhesus(Rhesus.POSITIF);
            if (gs.endsWith("-")) f.setRhesus(Rhesus.NEGATIF);
        }
        admissions.findByGrossesse_Id(g.getId()).ifPresent(a -> {
            f.setEntreeLe(a.getAdmiseLe());
            f.setEntreeSalleTravail(a.getAdmiseLe());
            f.setHauteurUterine(a.getHauteurUterine());
            f.setBruitsCoeur(a.getBruitsCoeur());
            f.setColDilatation(a.getDilatation());
            f.setEntreeSystolique(a.getTensionSystolique());
            f.setEntreeDiastolique(a.getTensionDiastolique());
            f.setTemperatureEntree(a.getTemperature());
            f.setDilatationDebut(a.getPhaseActiveLe());
            if (a.getRuptureMembranes() != null) { f.setMembranes(EtatMembranes.ROMPUES); f.setMembranesRompuesLe(a.getRuptureMembranes()); }
            if (a.getAgentAccueil() != null) f.setSurveillancePar(a.getAgentAccueil());
        });
        accouchements.findByGrossesse_Id(g.getId()).ifPresent(a -> {
            f.setExpulsionFin(a.getSurvenuLe());
            f.setPertesSang(a.getPerteSanguine());
            f.setAccouchementPar(a.getAccoucheur());
            if (a.getRuptureMembranes() != null) f.setRuptureLe(a.getRuptureMembranes());
            if (a.getPlacentaComplet() != null) f.setPlacentaIntegre(a.getPlacentaComplet());
            if (a.getUterotonique() != null && a.getUterotonique() != Accouchement.Uterotonique.AUCUN) f.setTypeDelivrance(TypeDelivrance.ACTIVE);
            if (a.getPerinee() == Accouchement.Perinee.EPISIOTOMIE) f.setEpisiotomie(true);
            if (a.getLiquide() != null) f.setLiquide(switch (a.getLiquide()) {
                case CLAIR -> Liquide.CLAIR; case SANGLANT -> Liquide.SANGLANT; case MECONIAL, PURULENT -> Liquide.TEINTE; case ABSENT -> null; });
            if (a.getMode() == Accouchement.Mode.CESARIENNE) {
                f.setInterventionNature("Césarienne");
                f.setInterventionIndications(a.getIndicationCesarienne());
                f.setInterventionLe(LocalDate.ofInstant(a.getSurvenuLe(), ZONE));
                f.setExtractionFoetus(a.getSurvenuLe());
                f.setOperateur(a.getAccoucheur());
            }
        });
        return f;
    }

    private VueFiche vue(Grossesse g, FicheObstetricale f, boolean creee) {
        Patient p = g.getPatient();
        Accouchement a = accouchements.findByGrossesse_Id(g.getId()).orElse(null);
        boolean cesarienne = a != null && a.getMode() == Accouchement.Mode.CESARIENNE || f.getPronostic() == Pronostic.CESARIENNE
                || f.getInterventionNature() != null;
        Set<Etape> validees = validees(f);
        List<EtatEtape> etapes = Arrays.stream(Etape.values())
                .map(e -> new EtatEtape(e, e.libelle, validees.contains(e), e != Etape.INTERVENTION && e != Etape.PROCREATEUR || cesarienne && e == Etape.INTERVENTION))
                .toList();
        Integer intervalle = g.getDernierAccouchement() == null || g.getDdr() == null ? null
                : (int) ChronoUnit.MONTHS.between(g.getDernierAccouchement(), g.getDdr());
        Durees durees = new Durees(minutes(f.getDilatationDebut(), f.getDilatationFin()), minutes(f.getExpulsionDebut(), f.getExpulsionFin()),
                minutes(f.getDilatationDebut() != null ? f.getDilatationDebut() : f.getEntreeSalleTravail(), f.getExpulsionFin()),
                minutes(f.getExpulsionFin(), f.getDelivranceLe()), minutes(f.getDebutIntervention(), f.getFinIntervention()), intervalle);
        return new VueFiche(g.getId(), creee, f, etapes, durees, alertes(f, durees, a), nomPatiente(p), p.getNumeroDossier(), age(p),
                p.getAdresse(), p.getPhone(), cesarienne, a == null ? null : a.getSurvenuLe());
    }

    // ---------------------------------------------------------------- Enregistrement

    /**
     * Enregistre la fiche. Avec une étape, ses champs indispensables sont exigés puis l'étape est marquée validée :
     * c'est ce qui permet de passer à l'étape suivante. Sans étape, c'est un brouillon (seule la cohérence est vérifiée).
     */
    @Transactional
    public VueFiche enregistrer(Long grossesseId, FicheObstetricale saisie, Etape etape, Utilisateur auteur) {
        if (saisie == null) throw erreur("Fiche vide.");
        Grossesse g = grossesses.verrouiller(grossesseId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Grossesse introuvable."));
        Optional<FicheObstetricale> existante = fiches.findByGrossesse_Id(grossesseId);
        boolean nouvelle = existante.isEmpty();
        FicheObstetricale f = existante.orElseGet(() -> new FicheObstetricale(g, prochainNumero(), auteur == null ? null : auteur.getId()));
        BeanUtils.copyProperties(saisie, f, PROTEGES);
        nettoyer(f);
        Accouchement a = accouchements.findByGrossesse_Id(grossesseId).orElse(null);
        verifierCoherence(f, g, a);
        Set<Etape> validees = validees(f);
        if (etape != null) {
            exiger(f, etape, a);
            validees.add(etape);
        }
        f.setEtapesValidees(validees.isEmpty() ? null : String.join(",", validees.stream().sorted().map(Enum::name).toList()));
        f.setModifieLe(Instant.now());
        f.setModifiePar(auteur == null ? null : JournalService.nom(auteur));
        FicheObstetricale sauvee = fiches.saveAndFlush(f);
        journal.tracer("GROSSESSE", grossesseId, nouvelle ? "DOSSIER_OBSTETRICAL_OUVERT" : "DOSSIER_OBSTETRICAL_COMPLETE",
                (nouvelle ? "Dossier " + sauvee.getNumero() + " ouvert" : "Dossier " + sauvee.getNumero())
                        + (etape == null ? " (brouillon)" : " · étape « " + etape.libelle + " » validée"));
        return vue(g, sauvee, true);
    }

    /** OBS-AAAA-NNNNN, séquentiel par structure et par année (la grossesse est verrouillée pendant l'attribution). */
    private String prochainNumero() {
        String prefixe = "OBS-" + Year.now(ZONE).getValue() + "-";
        String dernier = fiches.dernierNumero(prefixe + "%");
        int suivant = 1;
        if (dernier != null) {
            try { suivant = Integer.parseInt(dernier.substring(prefixe.length())) + 1; } catch (NumberFormatException ignore) { suivant = 1; }
        }
        return prefixe + String.format("%05d", suivant);
    }

    private static void nettoyer(FicheObstetricale f) {
        for (Field champ : FicheObstetricale.class.getDeclaredFields()) {
            if (champ.getType() != String.class) continue;
            champ.setAccessible(true);
            try {
                String v = (String) champ.get(f);
                if (v == null) continue;
                v = v.strip();
                if (v.isEmpty()) { champ.set(f, null); continue; }
                Column c = champ.getAnnotation(Column.class);
                if (c != null && v.length() > c.length()) throw erreur("Le champ « " + champ.getName() + " » dépasse " + c.length() + " caractères.");
                champ.set(f, v);
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    private void verifierCoherence(FicheObstetricale f, Grossesse g, Accouchement a) {
        Instant maintenant = Instant.now().plus(Duration.ofMinutes(10));
        for (Instant t : Arrays.asList(f.getEntreeLe(), f.getEntreeSalleTravail(), f.getMembranesRompuesLe(), f.getDilatationDebut(),
                f.getDilatationFin(), f.getRuptureLe(), f.getExpulsionDebut(), f.getExpulsionFin(), f.getDelivranceLe(), f.getEntreeBloc(),
                f.getDebutIntervention(), f.getExtractionFoetus(), f.getFinIntervention(), f.getSortieLe())) {
            if (t != null && t.isAfter(maintenant)) throw erreur("Une date ou une heure est dans le futur : vérifiez la saisie.");
        }
        if (f.getEntreeLe() != null && g.getOuverteLe() != null && LocalDate.ofInstant(f.getEntreeLe(), ZONE).isBefore(g.debut())) {
            throw erreur("La date d'entrée précède le début de la grossesse.");
        }
        avant(f.getEntreeLe(), f.getSortieLe(), "La sortie doit suivre l'entrée.");
        avant(f.getDilatationDebut(), f.getDilatationFin(), "La fin de la dilatation doit suivre son début.");
        avant(f.getDilatationFin(), f.getExpulsionDebut(), "L'expulsion commence après la dilatation complète.");
        avant(f.getExpulsionDebut(), f.getExpulsionFin(), "La fin de l'expulsion doit suivre son début.");
        avant(f.getExpulsionFin(), f.getDelivranceLe(), "La délivrance suit la naissance.");
        avant(f.getEntreeBloc(), f.getDebutIntervention(), "L'intervention commence après l'entrée en salle d'opération.");
        avant(f.getDebutIntervention(), f.getExtractionFoetus(), "L'extraction du fœtus suit le début de l'intervention.");
        avant(f.getExtractionFoetus(), f.getFinIntervention(), "La fin de l'intervention suit l'extraction.");
        avant(f.getDebutIntervention(), f.getFinIntervention(), "La fin de l'intervention doit suivre son début.");
        if (f.getDilatationDebut() != null && f.getDilatationFin() != null
                && Duration.between(f.getDilatationDebut(), f.getDilatationFin()).toHours() > 72) {
            throw erreur("Plus de 72 heures de dilatation : vérifiez les dates.");
        }
        borne(f.getNombreCoepouses(), 0, 10, "Nombre de coépouses : entre 0 et 10.");
        if (f.getEtatMatrimonial() != EtatMatrimonial.MARIEE_POLYGAME) f.setNombreCoepouses(null);
        else if (f.getNombreCoepouses() != null && f.getNombreCoepouses() < 1) throw erreur("Mariée polygame : au moins une coépouse.");
        borne(f.getPereAge(), 14, 100, "Âge du procréateur : entre 14 et 100 ans.");
        borne(f.getPoidsAvantGrossesse(), 30, 200, "Poids avant la grossesse : entre 30 et 200 kg.");
        borne(f.getPoidsEntree(), 30, 220, "Poids à l'entrée : entre 30 et 220 kg.");
        borne(f.getTailleEntree(), 120, 200, "Taille : entre 120 et 200 cm.");
        tension(f.getTensionSystolique(), f.getTensionDiastolique());
        tension(f.getEntreeSystolique(), f.getEntreeDiastolique());
        borne(f.getTemperatureEntree(), 34, 43, "Température : entre 34 et 43 °C.");
        borne(f.getHauteurUterine(), 10, 50, "Hauteur utérine : entre 10 et 50 cm.");
        borne(f.getBruitsCoeur(), 50, 220, "Bruits du cœur fœtal : entre 50 et 220 battements par minute.");
        borne(f.getColDilatation(), 0, 10, "Dilatation du col : entre 0 et 10 cm.");
        borne(f.getBassinBiCrete(), 18, 40, "Diamètre bi-crête : entre 18 et 40 cm.");
        borne(f.getBassinBitrochanterien(), 22, 45, "Diamètre bitrochantérien : entre 22 et 45 cm.");
        borne(f.getBassinConjugueeExterne(), 12, 28, "Conjuguée externe (Baudelocque) : entre 12 et 28 cm.");
        borne(f.getPertesSang(), 0, 6000, "Pertes de sang : entre 0 et 6 000 mL.");
        borne(f.getPlacentaPoids(), 100, 2000, "Poids du placenta : entre 100 et 2 000 g.");
        borne(f.getPointRupture(), 0, 40, "Point de rupture des membranes : entre 0 et 40 cm du bord placentaire.");
        borne(f.getCordonLongueur(), 10, 150, "Longueur du cordon : entre 10 et 150 cm.");
        if (f.getMembranes() == EtatMembranes.INTACTES) f.setMembranesRompuesLe(null);
        if (f.getElectrophorese() != null) f.setElectrophorese(f.getElectrophorese().toUpperCase(Locale.ROOT));
        if (f.getPereElectrophorese() != null) f.setPereElectrophorese(f.getPereElectrophorese().toUpperCase(Locale.ROOT));
        if (a != null && f.getExpulsionFin() != null && a.getMode() != Accouchement.Mode.CESARIENNE
                && Duration.between(f.getExpulsionFin(), a.getSurvenuLe()).abs().toMinutes() > 60) {
            throw erreur("La fin de l'expulsion est éloignée de plus d'une heure de la naissance enregistrée ("
                    + a.getSurvenuLe().atZone(ZONE).toLocalTime().withSecond(0).withNano(0) + ") : corrigez l'une ou l'autre.");
        }
    }

    /** Ce qu'il faut absolument avoir rempli pour valider une étape (et passer à la suivante). */
    private static void exiger(FicheObstetricale f, Etape etape, Accouchement a) {
        List<String> manque = new ArrayList<>();
        switch (etape) {
            case ADMISSION -> { if (f.getEntreeLe() == null) manque.add("date et heure d'entrée"); }
            case IDENTITE -> {
                if (f.getEtatMatrimonial() == null) manque.add("état matrimonial");
                if (f.getNationalite() == null) manque.add("nationalité");
            }
            case PROCREATEUR -> { /* Facultatif : le procréateur n'est pas toujours connu ou présent. */ }
            case ANTECEDENTS -> {
                if (f.getAtcdMedicaux() == null) manque.add("antécédents médicaux (écrire « RAS » s'il n'y en a pas)");
                if (f.getAtcdChirurgicaux() == null) manque.add("antécédents chirurgicaux");
                if (f.getAtcdFamiliaux() == null) manque.add("antécédents familiaux");
                if (f.getAtcdGynecologiques() == null) manque.add("antécédents gynécologiques");
            }
            case GROSSESSE -> {
                if (f.getTensionSystolique() == null || f.getTensionDiastolique() == null) manque.add("tension artérielle");
                if (f.getMuqueuses() == null) manque.add("coloration des muqueuses");
            }
            case ENTREE -> {
                if (f.getEntreeSalleTravail() == null) manque.add("entrée en salle de travail");
                if (f.getHauteurUterine() == null) manque.add("hauteur utérine");
                if (f.getBruitsCoeur() == null) manque.add("bruits du cœur fœtal");
                if (f.getPresentationNature() == null) manque.add("nature de la présentation");
                if (f.getColDilatation() == null) manque.add("dilatation du col");
                if (f.getMembranes() == null) manque.add("état des membranes");
                if (f.getBassin() == null) manque.add("appréciation du bassin");
                if (f.getEntreeSystolique() == null || f.getEntreeDiastolique() == null) manque.add("tension artérielle");
                if (f.getTemperatureEntree() == null) manque.add("température");
                if (f.getPronostic() == null) manque.add("pronostic de l'accouchement");
            }
            case TRAVAIL -> {
                boolean sansTravail = a != null && a.getMode() == Accouchement.Mode.CESARIENNE && f.getDilatationDebut() == null;
                if (!sansTravail) {
                    if (f.getDilatationDebut() == null) manque.add("début de la dilatation");
                    if (f.getRupture() == null) manque.add("rupture des membranes (spontanée ou artificielle)");
                    if (f.getLiquide() == null) manque.add("aspect du liquide amniotique");
                    if (f.getExpulsionDebut() == null || f.getExpulsionFin() == null) manque.add("début et fin de l'expulsion");
                }
            }
            case DELIVRANCE -> {
                if (f.getDelivranceLe() == null) manque.add("heure de la délivrance");
                if (f.getTypeDelivrance() == null) manque.add("type de délivrance");
                if (f.getPertesSang() == null) manque.add("pertes de sang");
                if (f.getPlacentaIntegre() == null) manque.add("intégrité du placenta");
                if (f.getMembranesIntegres() == null) manque.add("intégrité des membranes");
            }
            case INTERVENTION -> {
                if (f.getInterventionLe() == null) manque.add("date de l'intervention");
                if (f.getInterventionNature() == null) manque.add("nature de l'intervention");
                if (f.getInterventionIndications() == null) manque.add("indications");
                if (f.getOperateur() == null) manque.add("opérateur");
                if (f.getAnesthesiste() == null) manque.add("anesthésiste");
            }
        }
        if (!manque.isEmpty()) throw erreur("Pour valider l'étape « " + etape.libelle + " », il manque : " + String.join(", ", manque) + ".");
    }

    // ---------------------------------------------------------------- Points d'attention

    private static List<Alerte> alertes(FicheObstetricale f, Durees d, Accouchement a) {
        List<Alerte> l = new ArrayList<>();
        if (f.getBruitsCoeur() != null && (f.getBruitsCoeur() < 110 || f.getBruitsCoeur() > 160)) {
            l.add(new Alerte("DANGER", "Bruits du cœur fœtal anormaux (" + f.getBruitsCoeur() + "/min)",
                    "Normale : 110 à 160. Mettre la femme en décubitus latéral gauche, recontrôler dans 15 min, prévenir le médecin si cela persiste."));
        }
        if (f.getBassin() == Bassin.RETRECI || f.getBassinConjugueeExterne() != null && f.getBassinConjugueeExterne() < 18) {
            l.add(new Alerte("DANGER", "Bassin rétréci", "Risque de disproportion fœto-pelvienne : avis médical, épreuve du travail sous surveillance stricte ou césarienne."));
        } else if (f.getBassin() == Bassin.LIMITE || f.getBassin() == Bassin.ASYMETRIQUE) {
            l.add(new Alerte("ATTENTION", "Bassin " + (f.getBassin() == Bassin.LIMITE ? "limite" : "asymétrique"),
                    "Surveiller la descente de la présentation au partographe ; une stagnation impose l'avis du médecin."));
        }
        if (f.getEntreeSystolique() != null && (f.getEntreeSystolique() >= 140 || f.getEntreeDiastolique() != null && f.getEntreeDiastolique() >= 90)) {
            l.add(new Alerte("DANGER", "Tension élevée à l'entrée (" + f.getEntreeSystolique() + "/" + f.getEntreeDiastolique() + ")",
                    "Rechercher une pré-éclampsie (protéinurie, céphalées, troubles visuels) ; sulfate de magnésium si signes de gravité."));
        }
        if (f.getTemperatureEntree() != null && f.getTemperatureEntree() >= 38) {
            l.add(new Alerte("ATTENTION", "Fièvre à l'entrée (" + f.getTemperatureEntree() + " °C)", "Rechercher une infection (urinaire, chorioamniotite, paludisme)."));
        }
        if (Boolean.TRUE.equals(f.getAnemie()) || f.getMuqueuses() == Muqueuses.PALES || f.getMuqueuses() == Muqueuses.TRES_PALES) {
            l.add(new Alerte(f.getMuqueuses() == Muqueuses.TRES_PALES ? "DANGER" : "ATTENTION", "Anémie clinique",
                    "Doser l'hémoglobine ; prévoir le groupe sanguin et la possibilité de transfusion avant l'accouchement."));
        }
        if (f.getRhesus() == Rhesus.NEGATIF) {
            l.add(new Alerte(f.getPereRhesus() == Rhesus.POSITIF ? "DANGER" : "ATTENTION", "Femme rhésus négatif",
                    f.getPereRhesus() == Rhesus.POSITIF ? "Procréateur rhésus positif : immunoglobulines anti-D dans les 72 heures après l'accouchement si l'enfant est rhésus positif."
                            : "Vérifier le rhésus du procréateur et de l'enfant ; anti-D dans les 72 heures si l'enfant est rhésus positif."));
        }
        if (f.getTestEmmel() == Resultat.POSITIF || f.getElectrophorese() != null && f.getElectrophorese().contains("S") && !"AA".equals(f.getElectrophorese())) {
            boolean ss = f.getElectrophorese() != null && (f.getElectrophorese().equals("SS") || f.getElectrophorese().equals("SC"));
            l.add(new Alerte(ss ? "DANGER" : "ATTENTION", ss ? "Drépanocytose majeure (" + f.getElectrophorese() + ")" : "Trait drépanocytaire ou test d'Emmel positif",
                    ss ? "Grossesse à haut risque : suivi médical, hydratation, prévention des crises, transfusion à discuter."
                            : "Confirmer par électrophorèse ; si le procréateur est aussi porteur, informer le couple du risque pour l'enfant."));
        }
        if (f.getSerologieVih() == Vih.POSITIF) {
            l.add(new Alerte("DANGER", "Sérologie VIH positive", "Appliquer le protocole PTME : traitement de la mère, prophylaxie de l'enfant, onglet PTME."));
        }
        if (d.dilatationMinutes() != null && d.dilatationMinutes() > 12 * 60) {
            l.add(new Alerte("ATTENTION", "Dilatation prolongée (" + heures(d.dilatationMinutes()) + ")", "Plus de 12 heures : vérifier le partographe (ligne d'action)."));
        }
        if (d.expulsionMinutes() != null && d.expulsionMinutes() > 60) {
            l.add(new Alerte("ATTENTION", "Expulsion longue (" + d.expulsionMinutes() + " min)", "Au-delà de 60 minutes : risque de souffrance fœtale et de lésions périnéales."));
        }
        if (d.delivranceMinutes() != null && d.delivranceMinutes() > 30) {
            l.add(new Alerte("DANGER", "Délivrance tardive (" + d.delivranceMinutes() + " min)", "Rétention placentaire au-delà de 30 minutes : délivrance artificielle."));
        }
        if (f.getPertesSang() != null && f.getPertesSang() >= 500) {
            boolean ces = a != null && a.getMode() == Accouchement.Mode.CESARIENNE;
            boolean hpp = f.getPertesSang() >= (ces ? 1000 : 500);
            if (hpp) l.add(new Alerte("DANGER", "Hémorragie du post-partum (" + f.getPertesSang() + " mL)",
                    "Massage utérin, ocytocine, révision utérine, voie veineuse, surveillance rapprochée et transfusion si besoin."));
        }
        if (Boolean.FALSE.equals(f.getPlacentaIntegre()) || Boolean.FALSE.equals(f.getMembranesIntegres())) {
            l.add(new Alerte("DANGER", "Délivre incomplet", "Révision utérine pour éviter l'hémorragie et l'infection."));
        }
        if (f.getCordonInsertion() == InsertionCordon.VELAMENTEUSE) {
            l.add(new Alerte("ATTENTION", "Insertion vélamenteuse du cordon", "À noter pour l'enfant (risque d'anémie) et pour les grossesses futures."));
        }
        if (f.getCordonLongueur() != null && (f.getCordonLongueur() < 35 || f.getCordonLongueur() > 100)) {
            l.add(new Alerte("INFO", "Cordon " + (f.getCordonLongueur() < 35 ? "court" : "long") + " (" + f.getCordonLongueur() + " cm)",
                    "Normale : 50 à 60 cm. Noter les circulaires et les nœuds éventuels."));
        }
        if (d.intervalleIntergenesiqueMois() != null && d.intervalleIntergenesiqueMois() < 18) {
            l.add(new Alerte("ATTENTION", "Intervalle intergénésique court (" + d.intervalleIntergenesiqueMois() + " mois)",
                    "Moins de 18 mois : risque accru d'anémie et de prématurité. Proposer la planification familiale après l'accouchement."));
        }
        l.sort(Comparator.comparingInt(x -> switch (x.niveau()) { case "DANGER" -> 0; case "ATTENTION" -> 1; default -> 2; }));
        return l;
    }

    // ---------------------------------------------------------------- Antécédents obstétricaux (de la femme)

    @Transactional(readOnly = true)
    public Antecedents antecedents(Long patientId) {
        patiente(patientId);
        return resumer(anterieures.findByPatient_IdOrderByAnneeAscRangAscIdAsc(patientId));
    }

    @Transactional
    public Antecedents ajouterAntecedent(Long patientId, FicheAntecedent saisie, Utilisateur auteur) {
        Patient p = patiente(patientId);
        if (anterieures.countByPatient_Id(patientId) >= 30) throw erreur("Trente antécédents au plus par femme.");
        GrossesseAnterieure a = new GrossesseAnterieure(p, auteur == null ? null : auteur.getId());
        appliquer(a, saisie);
        anterieures.save(a);
        journal.tracer(JournalService.PATIENT, patientId, "ANTECEDENT_OBSTETRICAL_AJOUTE", a.getIssue().libelle + (a.getAnnee() == null ? "" : " en " + a.getAnnee()));
        return resumer(anterieures.findByPatient_IdOrderByAnneeAscRangAscIdAsc(patientId));
    }

    @Transactional
    public Antecedents modifierAntecedent(Long id, FicheAntecedent saisie) {
        GrossesseAnterieure a = anterieures.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Antécédent introuvable."));
        appliquer(a, saisie);
        return resumer(anterieures.findByPatient_IdOrderByAnneeAscRangAscIdAsc(a.getPatient().getId()));
    }

    @Transactional
    public Antecedents supprimerAntecedent(Long id) {
        GrossesseAnterieure a = anterieures.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Antécédent introuvable."));
        Long patientId = a.getPatient().getId();
        anterieures.delete(a);
        anterieures.flush();
        journal.tracer(JournalService.PATIENT, patientId, "ANTECEDENT_OBSTETRICAL_RETIRE", a.getIssue().libelle + (a.getAnnee() == null ? "" : " de " + a.getAnnee()));
        return resumer(anterieures.findByPatient_IdOrderByAnneeAscRangAscIdAsc(patientId));
    }

    private static void appliquer(GrossesseAnterieure a, FicheAntecedent s) {
        if (s == null || s.issue() == null) throw erreur("Choisissez l'issue de la grossesse.");
        int annee = Year.now(ZONE).getValue();
        borne(s.annee(), 1960, annee, "Année : entre 1960 et " + annee + ".");
        borne(s.rang(), 1, 30, "Numéro de la grossesse : entre 1 et 30.");
        borne(s.termeSemaines(), 4, 45, "Terme : entre 4 et 45 semaines.");
        borne(s.enfantPoids(), 300, 6500, "Poids de l'enfant : entre 300 et 6 500 g.");
        boolean accouchement = s.issue() == GrossesseAnterieure.Issue.ACCOUCHEMENT;
        if (accouchement && s.mode() == null) throw erreur("Précisez le mode d'accouchement.");
        if (accouchement && s.enfantEtat() == null) throw erreur("Précisez l'état de l'enfant.");
        if (s.enfantSexe() != null && !s.enfantSexe().isBlank() && !Set.of("M", "F").contains(s.enfantSexe())) throw erreur("Sexe de l'enfant : M ou F.");
        a.setRang(s.rang());
        a.setAnnee(s.annee());
        a.setIssue(s.issue());
        a.setTermeSemaines(s.termeSemaines());
        a.setMode(accouchement ? s.mode() : null);
        a.setLieu(court(s.lieu(), 120));
        a.setEnfantSexe(accouchement ? vide(s.enfantSexe()) : null);
        a.setEnfantPoids(accouchement ? s.enfantPoids() : null);
        a.setEnfantEtat(accouchement ? s.enfantEtat() : null);
        a.setComplications(court(s.complications(), 300));
        a.setObservation(court(s.observation(), 300));
    }

    private static Antecedents resumer(List<GrossesseAnterieure> liste) {
        List<VueAntecedent> vues = liste.stream().map(a -> new VueAntecedent(a.getId(), a.getRang(), a.getAnnee(), a.getIssue(), a.getIssue().libelle,
                a.getTermeSemaines(), a.getMode(), a.getLieu(), a.getEnfantSexe(), a.getEnfantPoids(), a.getEnfantEtat(), a.getComplications(),
                a.getObservation())).toList();
        int parite = (int) liste.stream().filter(a -> a.getIssue() == GrossesseAnterieure.Issue.ACCOUCHEMENT).count();
        int avortements = (int) liste.stream().filter(a -> a.getIssue() == GrossesseAnterieure.Issue.AVORTEMENT_SPONTANE
                || a.getIssue() == GrossesseAnterieure.Issue.AVORTEMENT_PROVOQUE).count();
        int vivants = (int) liste.stream().filter(a -> a.getEnfantEtat() == GrossesseAnterieure.EtatEnfant.VIVANT).count();
        int cesariennes = (int) liste.stream().filter(a -> a.getMode() == GrossesseAnterieure.ModeAccouchement.CESARIENNE).count();
        int mortsNes = (int) liste.stream().filter(a -> a.getEnfantEtat() == GrossesseAnterieure.EtatEnfant.MORT_NE).count();
        return new Antecedents(vues, liste.size(), parite, avortements, vivants, cesariennes, mortsNes);
    }

    // ---------------------------------------------------------------- Nouveau-né : examen de la fiche d'accouchement

    @Transactional
    public void examenNaissance(Long nouveauNeId, ExamenNaissance e) {
        NouveauNe n = nouveauNes.findById(nouveauNeId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Nouveau-né introuvable."));
        borne(e.perimetreThoracique(), 15, 50, "Périmètre thoracique : entre 15 et 50 cm.");
        n.examenNaissance(e.perimetreThoracique(), e.bosseSeroSanguine(), court(e.lesionsTraumatiques(), 300));
        journal.tracer("GROSSESSE", n.getAccouchement().getGrossesse().getId(), "NOUVEAU_NE_EXAMINE", "Examen à la naissance de l'enfant n° " + n.getRang());
    }

    // ---------------------------------------------------------------- Outils

    private Grossesse grossesse(Long id) {
        return grossesses.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Grossesse introuvable."));
    }

    private Patient patiente(Long id) {
        return patients.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Patiente introuvable."));
    }

    static Set<Etape> validees(FicheObstetricale f) {
        Set<Etape> s = EnumSet.noneOf(Etape.class);
        if (f.getEtapesValidees() == null) return s;
        for (String code : f.getEtapesValidees().split(",")) {
            try { s.add(Etape.valueOf(code.trim())); } catch (IllegalArgumentException ignore) { /* Étape retirée. */ }
        }
        return s;
    }

    static String nomPatiente(Patient p) {
        return ((p.getPrenom() == null ? "" : p.getPrenom() + " ") + (p.getNom() == null ? "" : p.getNom())).trim();
    }

    static Integer age(Patient p) {
        if (p.getDateNaissance() != null) return Period.between(p.getDateNaissance(), LocalDate.now(ZONE)).getYears();
        return p.getAge() > 0 ? p.getAge() : null;
    }

    private static Long minutes(Instant debut, Instant fin) {
        return debut == null || fin == null || fin.isBefore(debut) ? null : Duration.between(debut, fin).toMinutes();
    }

    private static String heures(long minutes) { return minutes / 60 + " h " + String.format("%02d", minutes % 60); }

    private static void avant(Instant a, Instant b, String message) { if (a != null && b != null && b.isBefore(a)) throw erreur(message); }

    private static void borne(Number v, double min, double max, String message) {
        if (v != null && (v.doubleValue() < min || v.doubleValue() > max)) throw erreur(message);
    }

    private static void tension(Integer sys, Integer dia) {
        borne(sys, 60, 260, "Tension systolique : entre 60 et 260 mmHg.");
        borne(dia, 30, 160, "Tension diastolique : entre 30 et 160 mmHg.");
        if (sys != null && dia != null && dia >= sys) throw erreur("La diastolique doit être inférieure à la systolique.");
    }

    private static String vide(String v) { return v == null || v.isBlank() ? null : v.strip(); }

    private static String court(String v, int max) {
        String s = vide(v);
        if (s != null && s.length() > max) throw erreur("Texte trop long (" + max + " caractères au plus).");
        return s;
    }

    static ResponseStatusException erreur(String message) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, message); }
}
