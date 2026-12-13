package Gestion.Clinique.Samake.Reeducation;

import Gestion.Clinique.Samake.Dossier.Cim10Repository;
import Gestion.Clinique.Samake.Model.Consultation;
import Gestion.Clinique.Samake.Model.Patient;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Reeducation.ProgrammeReeducation.EtatSortie;
import Gestion.Clinique.Samake.Reeducation.ProgrammeReeducation.MotifSortie;
import Gestion.Clinique.Samake.Reeducation.ProgrammeReeducation.Specialite;
import Gestion.Clinique.Samake.Reeducation.ReeducationService.Dossier;
import Gestion.Clinique.Samake.Reeducation.ReeducationService.FicheProgramme;
import Gestion.Clinique.Samake.Reeducation.ReeducationService.VuePatient;
import Gestion.Clinique.Samake.Reeducation.SeanceReeducation.Technique;
import Gestion.Clinique.Samake.Repository.ConsultationRepository;
import Gestion.Clinique.Samake.Repository.PatientRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

import static Gestion.Clinique.Samake.Reeducation.ReeducationService.*;

/**
 * Le parcours du patient autour du programme de rééducation :
 * <ol>
 *   <li>le médecin prescrit depuis sa consultation (prescription interne, file « à accueillir ») ;</li>
 *   <li>le centre accueille la prescription : le programme s'ouvre pré-rempli ;</li>
 *   <li>bilan initial (mesures + CIF), objectifs mesurables évalués sur l'échelle GAS ;</li>
 *   <li>sortie : motif, état du patient, consignes et exercices à domicile, après bilan final et évaluation des objectifs ;</li>
 *   <li>pilotage du centre : résultats cliniques (gains, objectifs atteints), délais et activité.</li>
 * </ol>
 */
@Service
@Transactional(readOnly = true)
public class ParcoursReeducationService {
    private static final int MAX_OBJECTIFS = 10;

    private final ReeducationService reeducation;
    private final PrescriptionReeducationRepository prescriptions;
    private final ObjectifReeducationRepository objectifs;
    private final ProgrammeReeducationRepository programmes;
    private final SeanceReeducationRepository seances;
    private final BilanReeducationRepository bilans;
    private final PatientRepository patients;
    private final ConsultationRepository consultations;
    private final Cim10Repository cim10;

    public ParcoursReeducationService(ReeducationService reeducation, PrescriptionReeducationRepository prescriptions,
                                      ObjectifReeducationRepository objectifs, ProgrammeReeducationRepository programmes,
                                      SeanceReeducationRepository seances, BilanReeducationRepository bilans, PatientRepository patients,
                                      ConsultationRepository consultations, Cim10Repository cim10) {
        this.reeducation = reeducation;
        this.prescriptions = prescriptions;
        this.objectifs = objectifs;
        this.programmes = programmes;
        this.seances = seances;
        this.bilans = bilans;
        this.patients = patients;
        this.consultations = consultations;
        this.cim10 = cim10;
    }

    // ---------------------------------------------------------------- Prescriptions

    @Transactional
    public VuePrescription prescrire(FichePrescription fiche, Utilisateur auteur) {
        if (fiche == null || fiche.patientId() == null) throw erreur(HttpStatus.BAD_REQUEST, "Choisissez le patient.");
        Patient patient = patients.findById(fiche.patientId()).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Patient introuvable."));
        Long consultationId = fiche.consultationId();
        if (consultationId != null) {
            Consultation consultation = consultations.findById(consultationId.intValue())
                    .orElseThrow(() -> erreur(HttpStatus.BAD_REQUEST, "Consultation introuvable."));
            if (consultation.getPatient() == null || !patient.getId().equals(consultation.getPatient().getId())) {
                throw erreur(HttpStatus.BAD_REQUEST, "Cette consultation ne concerne pas ce patient.");
            }
        }
        PrescriptionReeducation prescription = new PrescriptionReeducation(patient, consultationId, auteur == null ? null : auteur.getId(),
                nom(auteur));
        renseigner(prescription, fiche);
        return vue(prescriptions.saveAndFlush(prescription));
    }

    private void renseigner(PrescriptionReeducation prescription, FichePrescription fiche) {
        String indication = texte(fiche.indication(), 300, "Indiquez l’indication de la rééducation (ce qu’il faut traiter).");
        String code = optionnel(fiche.diagnosticCode(), 10);
        String libelle = null;
        if (code != null) {
            var diagnostic = cim10.findById(code.toUpperCase(Locale.ROOT))
                    .orElseThrow(() -> erreur(HttpStatus.BAD_REQUEST, "Code CIM-10 inconnu : " + fiche.diagnosticCode() + "."));
            code = diagnostic.getCode();
            libelle = diagnostic.getLibelle();
        }
        Integer nombre = entier(fiche.seances(), 1, 200, "Le nombre de séances prescrites va de 1 à 200.");
        Integer rythme = entier(fiche.seancesParSemaine(), 1, 7, "De 1 à 7 séances par semaine.");
        String techniques = fiche.techniques() == null ? null : fiche.techniques().stream().filter(Objects::nonNull).distinct()
                .map(Enum::name).collect(Collectors.joining(","));
        prescription.renseigner(fiche.specialite() == null ? Specialite.AUTRE : fiche.specialite(), code, libelle, indication,
                optionnel(fiche.zone(), 80), fiche.cote(), nombre, rythme, techniques == null || techniques.isEmpty() ? null : techniques,
                optionnel(fiche.objectifs(), 1000), optionnel(fiche.precautions(), 500),
                fiche.priorite() == null ? PrescriptionReeducation.Priorite.ROUTINE : fiche.priorite());
    }

    /** File du centre : prescriptions en attente (prioritaires d'abord, puis les plus anciennes) et dernières traitées. */
    public FilePrescriptions file() {
        List<VuePrescription> attente = prescriptions.parStatut(PrescriptionReeducation.Statut.EN_ATTENTE).stream()
                .sorted(Comparator.comparing((PrescriptionReeducation p) -> p.getPriorite() != PrescriptionReeducation.Priorite.PRIORITAIRE)
                        .thenComparing(PrescriptionReeducation::getCreeLe))
                .map(this::vue).toList();
        List<VuePrescription> traitees = prescriptions.traitees(PrescriptionReeducation.Statut.EN_ATTENTE, PageRequest.of(0, 15)).stream()
                .map(this::vue).toList();
        return new FilePrescriptions(attente, traitees);
    }

    public List<VuePrescription> duPatient(Long patientId) {
        return prescriptions.findByPatient_IdOrderByIdDesc(patientId).stream().map(this::vue).toList();
    }

    public VuePrescription prescription(Long id) {
        return vue(prescriptions.findById(id).orElseThrow(ParcoursReeducationService::prescriptionIntrouvable));
    }

    /**
     * Accueille la prescription : ouvre le programme avec ce que le médecin a prescrit, complété par le centre
     * (kinésithérapeute référent, tarif, date de début). Les champs laissés vides reprennent la prescription.
     */
    @Transactional
    public Dossier accueillir(Long id, FicheProgramme fiche, Utilisateur auteur) {
        PrescriptionReeducation p = prescriptions.verrouiller(id).orElseThrow(ParcoursReeducationService::prescriptionIntrouvable);
        if (p.getStatut() != PrescriptionReeducation.Statut.EN_ATTENTE) {
            throw erreur(HttpStatus.CONFLICT, p.getStatut() == PrescriptionReeducation.Statut.ACCUEILLIE
                    ? "Cette prescription est déjà accueillie : le programme est ouvert." : "Cette prescription n’est plus en attente.");
        }
        FicheProgramme f = fiche == null ? new FicheProgramme(null, null, null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null) : fiche;
        FicheProgramme complete = new FicheProgramme(p.getPatient().getId(),
                f.specialite() != null ? f.specialite() : p.getSpecialite(),
                vide(f.indication()) ? p.getIndication() : f.indication(),
                vide(f.zone()) ? p.getZone() : f.zone(),
                vide(f.prescripteur()) ? p.getPrescripteurNom() : f.prescripteur(),
                true, p.getCreeLe().atZone(ZONE).toLocalDate(), f.therapeuteId(),
                vide(f.objectifs()) ? p.getObjectifs() : f.objectifs(),
                f.seancesPrevues() != null ? f.seancesPrevues() : p.getSeances() == null ? null : BigDecimal.valueOf(p.getSeances()),
                f.seancesParSemaine() != null ? f.seancesParSemaine() : p.getSeancesParSemaine() == null ? null : BigDecimal.valueOf(p.getSeancesParSemaine()),
                f.dureeSeanceMinutes(), f.tarifSeance(), f.facturation(), f.montantForfait(), f.dateDebut(),
                vide(f.diagnosticCode()) ? p.getDiagnosticCode() : f.diagnosticCode(),
                f.cote() != null ? f.cote() : p.getCote(),
                vide(f.precautions()) ? p.getPrecautions() : f.precautions());
        Dossier dossier = reeducation.ouvrir(complete, auteur);
        ProgrammeReeducation programme = reeducation.programmeVerrouille(dossier.id());
        programme.lier(p.getId());
        p.accueillir(programme.getId(), auteur == null ? null : auteur.getId());
        return reeducation.vuePour(programme);
    }

    /** Le centre refuse (motif obligatoire, visible du médecin) ou le prescripteur annule sa prescription. */
    @Transactional
    public VuePrescription refuser(Long id, Motif demande, boolean annulation, Utilisateur auteur) {
        PrescriptionReeducation p = prescriptions.verrouiller(id).orElseThrow(ParcoursReeducationService::prescriptionIntrouvable);
        if (p.getStatut() != PrescriptionReeducation.Statut.EN_ATTENTE) throw erreur(HttpStatus.CONFLICT, "Cette prescription n’est plus en attente.");
        String motif = demande == null ? null : optionnel(demande.motif(), 300);
        if (!annulation && motif == null) throw erreur(HttpStatus.BAD_REQUEST, "Indiquez pourquoi la prescription est refusée : le médecin le verra.");
        p.refuser(annulation ? PrescriptionReeducation.Statut.ANNULEE : PrescriptionReeducation.Statut.REFUSEE,
                motif == null ? "Annulée par le prescripteur" : motif, auteur == null ? null : auteur.getId());
        return vue(p);
    }

    private VuePrescription vue(PrescriptionReeducation p) {
        Patient patient = p.getPatient();
        List<Technique> techniques = new ArrayList<>();
        if (p.getTechniques() != null) {
            for (String code : p.getTechniques().split(",")) {
                try { techniques.add(Technique.valueOf(code.strip())); } catch (IllegalArgumentException ignore) { /* retirée */ }
            }
        }
        long attente = Duration.between(p.getCreeLe(), p.getTraiteeLe() == null ? java.time.Instant.now() : p.getTraiteeLe()).toHours();
        return new VuePrescription(p.getId(), new VuePatient(patient.getId(), nomPatient(patient), patient.getNumeroDossier(), patient.getAgeActuel(),
                patient.getSexe(), patient.getPhone()), p.getConsultationId(), p.getPrescripteurNom(), p.getSpecialite(), p.getSpecialite().libelle,
                p.getDiagnosticCode(), p.getDiagnosticLibelle(), p.getIndication(), p.getZone(), p.getCote(), p.getSeances(), p.getSeancesParSemaine(),
                techniques, p.getObjectifs(), p.getPrecautions(), p.getPriorite(), p.getStatut(), p.getProgrammeId(), p.getMotifRefus(),
                p.getCreeLe(), p.getTraiteeLe(), attente);
    }

    // ---------------------------------------------------------------- Objectifs

    @Transactional
    public Dossier ajouterObjectif(Long programmeId, FicheObjectif fiche, Utilisateur auteur) {
        ProgrammeReeducation programme = ouvert(programmeId);
        List<ObjectifReeducation> existants = objectifs.findByProgramme_IdOrderByIdAsc(programmeId);
        if (existants.stream().filter(o -> o.getStatut() == ObjectifReeducation.Statut.EN_COURS).count() >= MAX_OBJECTIFS) {
            throw erreur(HttpStatus.CONFLICT, "Déjà " + MAX_OBJECTIFS + " objectifs en cours : évaluez-en avant d’en ajouter (2 à 5 objectifs suffisent).");
        }
        ObjectifReeducation objectif = new ObjectifReeducation(programme, auteur == null ? null : auteur.getId());
        renseigner(objectif, fiche);
        objectifs.saveAndFlush(objectif);
        return reeducation.vuePour(programme);
    }

    @Transactional
    public Dossier modifierObjectif(Long id, FicheObjectif fiche) {
        ObjectifReeducation objectif = objectif(id);
        ProgrammeReeducation programme = ouvert(objectif.getProgramme().getId());
        if (objectif.getStatut() != ObjectifReeducation.Statut.EN_COURS) {
            throw erreur(HttpStatus.CONFLICT, "Cet objectif est déjà évalué : rouvrez-le pour le modifier.");
        }
        renseigner(objectif, fiche);
        objectifs.flush();
        return reeducation.vuePour(programme);
    }

    private void renseigner(ObjectifReeducation objectif, FicheObjectif fiche) {
        if (fiche == null) throw erreur(HttpStatus.BAD_REQUEST, "Vérifiez les valeurs saisies.");
        String libelle = texte(fiche.libelle(), 300, "Formulez l’objectif : ce que le patient pourra faire, et dans quelles conditions.");
        String code = null;
        ReferentielReeducation.CategorieCif categorie = null;
        if (!vide(fiche.codeCif())) {
            categorie = ReferentielReeducation.cif(fiche.codeCif())
                    .orElseThrow(() -> erreur(HttpStatus.BAD_REQUEST, "Catégorie CIF inconnue : " + fiche.codeCif() + "."));
            code = categorie.code();
        }
        Integer initial = entier(fiche.qualificatifInitial(), 0, 4, "Le niveau de départ se cote de 0 (aucun problème) à 4 (problème total).");
        Integer cible = entier(fiche.qualificatifCible(), 0, 4, "Le niveau visé se cote de 0 (aucun problème) à 4 (problème total).");
        if (categorie != null && categorie.composante() != ReferentielReeducation.Composante.e && initial != null && cible != null && cible > initial) {
            throw erreur(HttpStatus.BAD_REQUEST, "Le niveau visé doit être meilleur ou égal au niveau de départ (un chiffre plus petit).");
        }
        if (fiche.echeance() != null && fiche.echeance().isBefore(LocalDate.now(ZONE).minusDays(1))) {
            throw erreur(HttpStatus.BAD_REQUEST, "L’échéance de l’objectif ne peut pas être dans le passé.");
        }
        objectif.renseigner(libelle, code, initial, cible, fiche.horizon(), fiche.echeance());
    }

    /** Évalue l'objectif sur l'échelle GAS (-2 à +2), l'abandonne (motif) ou le rouvre. */
    @Transactional
    public Dossier evaluerObjectif(Long id, FicheEvaluation fiche) {
        ObjectifReeducation objectif = objectif(id);
        ProgrammeReeducation programme = ouvert(objectif.getProgramme().getId());
        if (fiche == null) throw erreur(HttpStatus.BAD_REQUEST, "Choisissez le résultat de l’objectif.");
        LocalDate jour = LocalDate.now(ZONE);
        if (Boolean.TRUE.equals(fiche.rouvrir())) {
            objectif.rouvrir();
        } else if (Boolean.TRUE.equals(fiche.abandon())) {
            objectif.abandonner(texte(fiche.commentaire(), 500, "Indiquez pourquoi l’objectif est abandonné."), jour);
        } else {
            Integer gas = entier(fiche.gas(), -2, 2, "Le résultat se note de -2 (bien en dessous de l’attendu) à +2 (bien au-dessus).");
            if (gas == null) throw erreur(HttpStatus.BAD_REQUEST, "Choisissez le résultat de l’objectif (échelle de -2 à +2).");
            Integer atteint = entier(fiche.qualificatifAtteint(), 0, 4, "Le niveau atteint se cote de 0 à 4.");
            objectif.evaluer(gas, atteint, optionnel(fiche.commentaire(), 500), jour);
        }
        objectifs.flush();
        return reeducation.vuePour(programme);
    }

    // ---------------------------------------------------------------- Sortie

    /**
     * Fin de prise en charge. Pour une sortie « normale » (objectifs atteints, guérison, plateau), le bilan final doit être fait,
     * tous les objectifs évalués et toutes les séances passées renseignées : c'est ce qui rend le compte rendu fiable.
     */
    @Transactional
    public Dossier sortir(Long programmeId, FicheSortie fiche, Utilisateur auteur) {
        ProgrammeReeducation programme = reeducation.programmeVerrouille(programmeId);
        if (programme.clos()) throw erreur(HttpStatus.CONFLICT, "Ce programme est déjà clôturé.");
        if (fiche == null || fiche.motif() == null) throw erreur(HttpStatus.BAD_REQUEST, "Choisissez le motif de sortie.");
        MotifSortie motif = fiche.motif();
        EtatSortie etat = fiche.etat();
        if (etat == null && motif != MotifSortie.DECES) throw erreur(HttpStatus.BAD_REQUEST, "Indiquez l’état du patient à la sortie.");
        LocalDateTime maintenant = LocalDateTime.now(ZONE);
        List<SeanceReeducation> liste = seances.findByProgramme_IdOrderByDebutAscIdAsc(programmeId);
        String conclusion = optionnel(fiche.conclusion(), 1000);
        if (motif.bilanFinalExige) {
            if (bilans.findByProgramme_IdOrderByFaitLeAscIdAsc(programmeId).stream().noneMatch(b -> b.getType() == BilanReeducation.Type.FINAL)) {
                throw erreur(HttpStatus.CONFLICT, "Faites d’abord le bilan final : il montre ce que la rééducation a apporté.");
            }
            long enCours = objectifs.findByProgramme_IdOrderByIdAsc(programmeId).stream()
                    .filter(o -> o.getStatut() == ObjectifReeducation.Statut.EN_COURS).count();
            if (enCours > 0) throw erreur(HttpStatus.CONFLICT, enCours + " objectif(s) pas encore évalué(s) : évaluez-les avant la sortie.");
            long aRenseigner = liste.stream().filter(s -> s.getStatut() == SeanceReeducation.Statut.PLANIFIEE && !s.getDebut().isAfter(maintenant))
                    .count();
            if (aRenseigner > 0) {
                throw erreur(HttpStatus.CONFLICT, aRenseigner + " séance(s) passée(s) à renseigner (faite ou patient absent) avant la sortie.");
            }
            if (conclusion == null) throw erreur(HttpStatus.BAD_REQUEST, "Rédigez la conclusion : elle figure sur le compte rendu envoyé au médecin.");
        }
        Long auteurId = auteur == null ? null : auteur.getId();
        liste.stream().filter(s -> s.getStatut() == SeanceReeducation.Statut.PLANIFIEE).forEach(s -> s.annuler("Sortie : " + motif.libelle, auteurId));
        objectifs.findByProgramme_IdOrderByIdAsc(programmeId).stream().filter(o -> o.getStatut() == ObjectifReeducation.Statut.EN_COURS)
                .forEach(o -> o.abandonner("Sortie : " + motif.libelle, LocalDate.now(ZONE)));
        programme.sortir(motif, etat, conclusion, optionnel(fiche.recommandations(), 1000), optionnel(fiche.programmeDomicile(), 1500),
                optionnel(fiche.orientation(), 300), LocalDate.now(ZONE));
        return reeducation.vuePour(programme);
    }

    // ---------------------------------------------------------------- Pilotage

    /** Résultats du centre sur une période (90 derniers jours par défaut) : ce que la rééducation apporte et comment le centre tourne. */
    public Pilotage pilotage(LocalDate du, LocalDate au) {
        LocalDate fin = au == null ? LocalDate.now(ZONE) : au;
        LocalDate debut = du == null ? fin.minusDays(89) : du;
        if (debut.isAfter(fin)) throw erreur(HttpStatus.BAD_REQUEST, "La période commence après sa fin.");
        if (ChronoUnit.DAYS.between(debut, fin) > 731) throw erreur(HttpStatus.BAD_REQUEST, "Choisissez une période de deux ans au plus.");

        List<ProgrammeReeducation> clos = programmes.closEntre(debut, fin);
        List<ProgrammeReeducation> ouverts = programmes.ouvertsEntre(debut, fin);
        List<Long> ids = clos.stream().map(ProgrammeReeducation::getId).toList();
        Map<Long, List<BilanReeducation>> parBilan = ids.isEmpty() ? Map.of()
                : bilans.findByProgramme_IdIn(ids).stream().collect(Collectors.groupingBy(b -> b.getProgramme().getId()));
        Map<Long, List<ObjectifReeducation>> parObjectif = ids.isEmpty() ? Map.of()
                : objectifs.findByProgramme_IdIn(ids).stream().collect(Collectors.groupingBy(o -> o.getProgramme().getId()));
        Map<Long, List<SeanceReeducation>> parSeance = ids.isEmpty() ? Map.of()
                : seances.desProgrammes(ids).stream().collect(Collectors.groupingBy(s -> s.getProgramme().getId()));

        List<Integer> gainsBarthel = new ArrayList<>(), baissesDouleur = new ArrayList<>(), durees = new ArrayList<>(), nbSeances = new ArrayList<>();
        int objectifsEvalues = 0, objectifsAtteints = 0, avecBilanFinal = 0;
        for (ProgrammeReeducation p : clos) {
            List<BilanReeducation> b = parBilan.getOrDefault(p.getId(), List.of());
            if (b.stream().anyMatch(x -> x.getType() == BilanReeducation.Type.FINAL)) avecBilanFinal++;
            EvolutionReeducation.Evolution evolution = EvolutionReeducation.calculer(b, parObjectif.getOrDefault(p.getId(), List.of()));
            if (evolution.barthelInitial() != null && evolution.barthelActuel() != null && b.size() > 1) {
                gainsBarthel.add(evolution.barthelActuel() - evolution.barthelInitial());
            }
            if (evolution.douleurInitiale() != null && evolution.douleurActuelle() != null && b.size() > 1) {
                baissesDouleur.add(evolution.douleurInitiale() - evolution.douleurActuelle());
            }
            objectifsEvalues += evolution.objectifs().evalues();
            objectifsAtteints += evolution.objectifs().atteints();
            if (p.getDateDebut() != null && p.getDateFin() != null) durees.add((int) ChronoUnit.DAYS.between(p.getDateDebut(), p.getDateFin()));
            nbSeances.add((int) parSeance.getOrDefault(p.getId(), List.of()).stream()
                    .filter(s -> s.getStatut() == SeanceReeducation.Statut.REALISEE).count());
        }
        List<SeanceReeducation> periode = seances.entre(debut.atStartOfDay(), fin.plusDays(1).atStartOfDay());
        long faites = periode.stream().filter(s -> s.getStatut() == SeanceReeducation.Statut.REALISEE).count();
        long absents = periode.stream().filter(s -> s.getStatut() == SeanceReeducation.Statut.ABSENT).count();

        Function<List<Integer>, Double> moyenne = l -> l.isEmpty() ? null
                : Math.round(10.0 * l.stream().mapToInt(Integer::intValue).average().orElse(0)) / 10.0;
        Map<String, Long> motifs = clos.stream().filter(p -> p.getMotifSortie() != null)
                .collect(Collectors.groupingBy(p -> p.getMotifSortie().libelle, TreeMap::new, Collectors.counting()));
        Map<String, Long> etats = new LinkedHashMap<>();
        for (EtatSortie e : EtatSortie.values()) {
            long n = clos.stream().filter(p -> p.getEtatSortie() == e).count();
            if (n > 0) etats.put(e.libelle, n);
        }
        Map<String, Long> specialites = ouverts.stream().collect(Collectors.groupingBy(p -> p.getSpecialite().libelle, TreeMap::new,
                Collectors.counting()));
        long amelioresOuGueris = clos.stream().filter(p -> p.getEtatSortie() == EtatSortie.GUERI || p.getEtatSortie() == EtatSortie.AMELIORE).count();
        long avecEtat = clos.stream().filter(p -> p.getEtatSortie() != null).count();

        List<PrescriptionReeducation> enAttente = prescriptions.parStatut(PrescriptionReeducation.Statut.EN_ATTENTE);
        List<Long> delais = prescriptions.traitees(PrescriptionReeducation.Statut.EN_ATTENTE, PageRequest.of(0, 200)).stream()
                .filter(p -> p.getStatut() == PrescriptionReeducation.Statut.ACCUEILLIE && p.getTraiteeLe() != null
                        && !p.getTraiteeLe().atZone(ZONE).toLocalDate().isBefore(debut))
                .map(p -> Duration.between(p.getCreeLe(), p.getTraiteeLe()).toHours()).toList();

        return new Pilotage(debut, fin, ouverts.size(), clos.size(),
                avecEtat == 0 ? null : (int) Math.round(100.0 * amelioresOuGueris / avecEtat),
                objectifsEvalues == 0 ? null : (int) Math.round(100.0 * objectifsAtteints / objectifsEvalues), objectifsEvalues,
                moyenne.apply(gainsBarthel), gainsBarthel.size(), moyenne.apply(baissesDouleur), baissesDouleur.size(),
                moyenne.apply(durees), moyenne.apply(nbSeances),
                clos.isEmpty() ? null : (int) Math.round(100.0 * avecBilanFinal / clos.size()),
                faites + absents == 0 ? null : (int) Math.round(100.0 * faites / (faites + absents)), (int) faites,
                enAttente.size(), delais.isEmpty() ? null : Math.round(10.0 * delais.stream().mapToLong(Long::longValue).average().orElse(0) / 24.0) / 10.0,
                motifs, etats, specialites);
    }

    // ---------------------------------------------------------------- Outils

    private ProgrammeReeducation ouvert(Long programmeId) {
        ProgrammeReeducation programme = reeducation.programmeVerrouille(programmeId);
        if (programme.clos()) throw erreur(HttpStatus.CONFLICT, "Ce programme est clôturé.");
        return programme;
    }

    private ObjectifReeducation objectif(Long id) {
        return objectifs.findById(id).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Objectif introuvable."));
    }

    private static boolean vide(String texte) { return texte == null || texte.isBlank(); }

    private static String nomPatient(Patient p) {
        String nom = (Objects.toString(p.getPrenom(), "") + " " + Objects.toString(p.getNom(), "")).trim();
        return nom.isEmpty() ? "Patient n° " + p.getId() : nom;
    }

    private static org.springframework.web.server.ResponseStatusException prescriptionIntrouvable() {
        return erreur(HttpStatus.NOT_FOUND, "Prescription introuvable.");
    }

    // ---------------------------------------------------------------- Échanges

    public record FichePrescription(Long patientId, Long consultationId, Specialite specialite, String diagnosticCode, String indication,
                                    String zone, ProgrammeReeducation.Cote cote, BigDecimal seances, BigDecimal seancesParSemaine,
                                    List<Technique> techniques, String objectifs, String precautions, PrescriptionReeducation.Priorite priorite) {}

    public record VuePrescription(Long id, VuePatient patient, Long consultationId, String prescripteur, Specialite specialite,
                                  String specialiteLibelle, String diagnosticCode, String diagnosticLibelle, String indication, String zone,
                                  ProgrammeReeducation.Cote cote, Integer seances, Integer seancesParSemaine, List<Technique> techniques,
                                  String objectifs, String precautions, PrescriptionReeducation.Priorite priorite,
                                  PrescriptionReeducation.Statut statut, Long programmeId, String motifRefus, java.time.Instant creeLe,
                                  java.time.Instant traiteeLe, long heuresAttente) {}

    public record FilePrescriptions(List<VuePrescription> enAttente, List<VuePrescription> traitees) {}

    public record FicheObjectif(String libelle, String codeCif, BigDecimal qualificatifInitial, BigDecimal qualificatifCible,
                                ObjectifReeducation.Horizon horizon, LocalDate echeance) {}

    public record FicheEvaluation(BigDecimal gas, BigDecimal qualificatifAtteint, String commentaire, Boolean abandon, Boolean rouvrir) {}

    public record FicheSortie(MotifSortie motif, EtatSortie etat, String conclusion, String recommandations, String programmeDomicile,
                              String orientation) {}

    public record Pilotage(LocalDate du, LocalDate au, int programmesOuverts, int programmesClos, Integer tauxAmeliores,
                           Integer tauxObjectifsAtteints, int objectifsEvalues, Double gainBarthelMoyen, int patientsBarthel,
                           Double baisseDouleurMoyenne, int patientsDouleur, Double dureeMoyenneJours, Double seancesMoyennes,
                           Integer tauxBilanFinal, Integer tauxPresence, int seancesFaites, int prescriptionsEnAttente,
                           Double delaiAccueilJours, Map<String, Long> motifsSortie, Map<String, Long> etatsSortie,
                           Map<String, Long> specialites) {}
}
